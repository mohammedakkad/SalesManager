package com.trader.core.data.device

import com.trader.core.data.local.db.desktopDataDirectory
import com.trader.core.domain.free.DeviceIdentity
import java.io.File
import java.util.UUID
import java.util.concurrent.TimeUnit

/** Named after the id that Windows gives an installation, which no application's data holds. */
fun desktopDeviceIdentity(directory: File = desktopDataDirectory(), systemId: () -> String? = ::systemId) = DeviceIdentity(
    key = deviceKey(systemId() ?: rememberedId(directory)),
    platform = System.getProperty("os.name").orEmpty(),
    model = "كمبيوتر",
    appVersion = System.getProperty("jpackage.app-version").orEmpty(),
)

private fun systemId(): String? = runCatching {
    if (System.getProperty("os.name").startsWith("Windows")) {
        val query = ProcessBuilder("reg", "query", "HKLM\\SOFTWARE\\Microsoft\\Cryptography", "/v", "MachineGuid", "/reg:64").redirectErrorStream(true).start()
        val answer = query.inputStream.bufferedReader().readText()
        query.waitFor(5, TimeUnit.SECONDS)
        machineGuidIn(answer)
    } else File("/etc/machine-id").readText().trim().ifBlank { null }
}.getOrNull()

/** The value in the answer of `reg query`, "    MachineGuid    REG_SZ    1b2c…". */
internal fun machineGuidIn(answer: String): String? =
    answer.lineSequence().firstOrNull { "MachineGuid" in it }?.trim()?.substringAfterLast(' ')?.takeIf { it.length >= 32 }

private fun rememberedId(directory: File): String {
    val file = File(directory, "device-id")
    if (!file.exists()) { directory.mkdirs(); file.writeText(UUID.randomUUID().toString()) }
    return file.readText()
}
