package com.trader.salesmanager.desktop

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.google.gson.JsonParser
import com.trader.core.data.background.DesktopNotifier
import java.net.HttpURLConnection
import java.net.URI
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

/** A published Windows version and the page to download it from. */
data class DesktopRelease(val version: String, val page: String)

/**
 * Looks for a newer Windows version among the project's GitHub releases. The Android versions are released there too,
 * so only tags `desktop-v1.2.3` count. The user downloads and installs it: nothing is installed by the application.
 */
class DesktopUpdates(
    val current: String = System.getProperty("jpackage.app-version") ?: DEVELOPMENT,
    private val fetch: () -> String = ::fetchReleases
) {
    /** The newest version, once found to be newer than this one. */
    var available by mutableStateOf<DesktopRelease?>(null)
        private set
    var isChecking by mutableStateOf(false)
        private set

    /** False when the answer could not be read, such as without a network. */
    suspend fun check(): Boolean {
        if (isChecking) return true
        isChecking = true
        return try {
            available = newestRelease(withContext(Dispatchers.IO) { fetch() })?.takeIf { isNewer(it.version, current) }
            true
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            false
        } finally {
            isChecking = false
        }
    }

    /** Checks at the start and once a day, and tells about each version once. */
    suspend fun run(store: DataStore<Preferences>, notifier: DesktopNotifier) {
        if (current == DEVELOPMENT) return
        while (true) {
            check()
            val found = available?.version
            if (found != null && store.data.first()[TOLD] != found) {
                notifier.notify("يوجد تحديث", "الإصدار $found متاح. افتح الإعدادات لتنزيله.")
                store.edit { it[TOLD] = found }
            }
            delay(24 * 60 * 60 * 1_000L)
        }
    }

    companion object {
        /** A build that was not installed. */
        const val DEVELOPMENT = "0.0.0"
        private val TOLD = stringPreferencesKey("desktop_update_told")
        private const val PAGES = "https://github.com/mohammedakkad/SalesManager/releases/"

        internal fun newestRelease(json: String): DesktopRelease? = JsonParser.parseString(json).asJsonArray
            .map { it.asJsonObject }
            .filter { !it["draft"].asBoolean && !it["prerelease"].asBoolean }
            .map { DesktopRelease(it["tag_name"].asString.removePrefix("desktop-v"), it["html_url"].asString) to it["tag_name"].asString }
            .filter { (release, tag) -> tag.startsWith("desktop-v") && numbers(release.version) != null && release.page.startsWith(PAGES) }
            .map { it.first }
            .maxWithOrNull { a, b -> compare(a.version, b.version) }

        internal fun isNewer(version: String, than: String) = compare(version, than) > 0

        private fun compare(a: String, b: String): Int {
            val pairs = (numbers(a) ?: return -1) zip (numbers(b) ?: return 1)
            return pairs.map { (x, y) -> x.compareTo(y) }.firstOrNull { it != 0 } ?: 0
        }

        private fun numbers(version: String): List<Int>? = version.split('.').map { it.toIntOrNull() ?: return null }.takeIf { it.size == 3 }
    }
}

private fun fetchReleases(): String {
    val address = "https://api.github.com/repos/mohammedakkad/SalesManager/releases?per_page=100"
    val connection = URI(address).toURL().openConnection() as HttpURLConnection
    try {
        connection.connectTimeout = 15_000
        connection.readTimeout = 15_000
        connection.setRequestProperty("Accept", "application/vnd.github+json")
        return connection.inputStream.use { it.readBytes().decodeToString() }
    } finally {
        connection.disconnect()
    }
}
