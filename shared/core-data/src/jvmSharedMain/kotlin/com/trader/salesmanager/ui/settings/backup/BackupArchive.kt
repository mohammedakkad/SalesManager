package com.trader.salesmanager.ui.settings.backup

import androidx.annotation.Keep
import com.google.gson.Gson
import com.google.gson.JsonIOException
import com.google.gson.JsonSyntaxException
import java.io.BufferedInputStream
import java.io.InputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipException
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** The `.smbk` file format: a ZIP holding `backup.json`, encrypted by [BackupCrypto]. Same bytes on every platform. */
object BackupArchive {

    fun seal(payload: BackupPayload, password: CharArray): ByteArray = BackupCrypto.encryptZip(
        zipBytes = compressJsonToZip(GsonHolder.toJson(payload)),
        password = password,
        schemaVersion = payload.schemaVersion,
        exportedAt = payload.exportedAt
    )

    /** A small file can unpack to any size. Beyond a quarter of the memory it would close the application instead of opening. */
    internal var mostBytes = Runtime.getRuntime().maxMemory() / 4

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
    fun open(bytes: ByteArray, password: CharArray?, onError: (String, Throwable) -> Unit = { _, _ -> }): BackupPayload {
        if (bytes.isEmpty()) throw BackupException.ReadFailed
        val zipBytes = when {
            BackupCrypto.isEncryptedBackup(bytes) -> {
                if (password == null) throw BackupException.PasswordRequired
                BackupCrypto.decryptToZip(bytes, password)
            }
            looksLikeZip(bytes) -> bytes
            else -> throw BackupException.InvalidFile
        }
        val json = try {
            extractJsonFromZip(zipBytes)
        } catch (e: ZipException) {
            onError("Zip extraction failed", e)
            throw BackupException.Corrupted
        } ?: throw BackupException.Corrupted
        return BackupMigrator.migrateToCurrent(parseJson(json, onError))
    }

    private fun parseJson(json: String, onError: (String, Throwable) -> Unit): BackupPayload {
        return try {
            GsonHolder.fromJson(json)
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
    }

    private fun compressJsonToZip(json: String): ByteArray {
        val output = java.io.ByteArrayOutputStream()
        ZipOutputStream(output).use { zip ->
            zip.putNextEntry(ZipEntry(BACKUP_JSON_ENTRY))
            zip.write(json.toByteArray(Charsets.UTF_8))
            zip.closeEntry()
        }
        return output.toByteArray()
    }

    private fun looksLikeZip(bytes: ByteArray): Boolean =
        bytes.size >= 2 && bytes[0] == 0x50.toByte() && bytes[1] == 0x4B.toByte()

    private fun extractJsonFromZip(bytes: ByteArray): String? {
        ZipInputStream(BufferedInputStream(bytes.inputStream())).use { zip ->
            var entry = zip.nextEntry
            var fallback: String? = null
            while (entry != null) {
                if (!entry.isDirectory && entry.name.endsWith(".json")) {
                    val content = read(zip).toString(Charsets.UTF_8)
                    if (entry.name == BACKUP_JSON_ENTRY || entry.name.endsWith("/$BACKUP_JSON_ENTRY")) {
                        return content
                    }
                    if (fallback == null) fallback = content
                }
                entry = zip.nextEntry
            }
            return fallback
        }
    }
}

@Keep
private object GsonHolder {
    private val gson = Gson()

    fun toJson(payload: BackupPayload): String = gson.toJson(payload)

    fun fromJson(json: String): BackupPayload =
        gson.fromJson(json, BackupPayload::class.java) ?: throw BackupException.Corrupted
}
