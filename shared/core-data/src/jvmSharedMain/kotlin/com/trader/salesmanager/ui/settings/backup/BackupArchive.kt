package com.trader.salesmanager.ui.settings.backup

import androidx.annotation.Keep
import com.google.gson.Gson
import com.google.gson.JsonIOException
import com.google.gson.JsonSyntaxException
import java.io.InputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipException
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** The `.smbk` file format: a ZIP holding `backup.json`, encrypted by [BackupCrypto]. Same bytes on every platform. */
object BackupArchive {

    fun seal(payload: BackupPayload, password: CharArray): ByteArray = inMemory {
        BackupCrypto.encryptZip(
            zipBytes = compressToZip(payload),
            password = password,
            schemaVersion = payload.schemaVersion,
            exportedAt = payload.exportedAt
        )
    }

    /** A small file can unpack to any size. Beyond a quarter of the memory it would close the application instead of opening. */
    internal var mostBytes = Runtime.getRuntime().maxMemory() / 4

    /**
     * The rows of a shop are read and written one after the other, so their text may be many times larger than the file and
     * nearly fill the memory. What does not fit ends in [BackupException.TooLarge], here or in [inMemory].
     */
    private val mostUnpacked get() = mostBytes * 4

    private inline fun <T> inMemory(work: () -> T): T =
        try { work() } catch (_: OutOfMemoryError) { throw BackupException.TooLarge }

    /** The bytes of the file that was picked, which may be any file. */
    fun read(file: InputStream): ByteArray {
        val bytes = java.io.ByteArrayOutputStream()
        val part = ByteArray(64 * 1024)
        while (true) {
            val count = file.read(part)
            if (count < 0) return bytes.toByteArray()
            if (bytes.size() + count > mostBytes) throw BackupException.TooLarge
            bytes.write(part, 0, count)
        }
    }

    /** Accepts an encrypted backup or a plain legacy ZIP and returns it migrated to the current format. */
    fun open(bytes: ByteArray, password: CharArray?, onError: (String, Throwable) -> Unit = { _, _ -> }): BackupPayload = inMemory {
        if (bytes.isEmpty()) throw BackupException.ReadFailed
        val zipBytes = when {
            BackupCrypto.isEncryptedBackup(bytes) -> {
                if (password == null) throw BackupException.PasswordRequired
                BackupCrypto.decryptToZip(bytes, password)
            }
            looksLikeZip(bytes) -> bytes
            else -> throw BackupException.InvalidFile
        }
        val payload = try {
            readZip(zipBytes)
        } catch (e: ZipException) {
            onError("Zip extraction failed", e)
            throw BackupException.Corrupted
        } catch (e: JsonSyntaxException) {
            onError("JSON syntax error during backup parse", e)
            throw BackupException.Corrupted
        } catch (e: JsonIOException) {
            onError("JSON IO error during backup parse", e)
            throw BackupException.Corrupted
        } catch (e: IllegalStateException) {
            onError("JSON structure mismatch during backup parse", e)
            throw BackupException.Corrupted
        }
        BackupMigrator.migrateToCurrent(payload)
    }

    private fun compressToZip(payload: BackupPayload): ByteArray {
        val output = java.io.ByteArrayOutputStream()
        ZipOutputStream(output).use { zip ->
            zip.putNextEntry(ZipEntry(BACKUP_JSON_ENTRY))
            val text = zip.bufferedWriter(Charsets.UTF_8)
            GsonHolder.write(payload, text)
            text.flush()
            zip.closeEntry()
        }
        return output.toByteArray()
    }

    private fun looksLikeZip(bytes: ByteArray): Boolean =
        bytes.size >= 2 && bytes[0] == 0x50.toByte() && bytes[1] == 0x4B.toByte()

    /** `backup.json` in any folder, or else the first JSON file. */
    private fun readZip(bytes: ByteArray): BackupPayload {
        fun isBackup(name: String) = name == BACKUP_JSON_ENTRY || name.endsWith("/$BACKUP_JSON_ENTRY")
        val names = mutableListOf<String>()
        entries(bytes) { entry, _ -> names += entry.name; !isBackup(entry.name) }
        val wanted = names.firstOrNull(::isBackup) ?: names.firstOrNull() ?: throw BackupException.Corrupted
        var payload: BackupPayload? = null
        entries(bytes) { entry, content ->
            if (entry.name == wanted) payload = GsonHolder.read(content.reader(Charsets.UTF_8))
            payload == null
        }
        return payload ?: throw BackupException.Corrupted
    }

    /** Calls [use] for every JSON file until it returns false. Whatever is skipped counts as well: it has to be unpacked too. */
    private fun entries(bytes: ByteArray, use: (ZipEntry, InputStream) -> Boolean) {
        ZipInputStream(bytes.inputStream().buffered()).use { zip ->
            val counted = object : java.io.FilterInputStream(zip) {
                private var left = mostUnpacked
                private fun count(read: Int) = read.also { left -= maxOf(0, it); if (left < 0) throw BackupException.TooLarge }
                override fun read(): Int = super.read().also { if (it >= 0) count(1) }
                override fun read(target: ByteArray, offset: Int, length: Int) = count(super.read(target, offset, length))
                override fun close() = Unit
            }
            val rest = ByteArray(64 * 1024)
            while (true) {
                val entry = zip.nextEntry ?: return
                if (!entry.isDirectory && entry.name.endsWith(".json") && !use(entry, counted)) return
                while (counted.read(rest) >= 0) Unit
            }
        }
    }
}

@Keep
private object GsonHolder {
    private val gson = Gson()

    fun write(payload: BackupPayload, to: java.io.Writer) = gson.toJson(payload, to)

    fun read(from: java.io.Reader): BackupPayload =
        gson.fromJson(from, BackupPayload::class.java) ?: throw BackupException.Corrupted
}
