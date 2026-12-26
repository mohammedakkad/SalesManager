package com.trader.core.data.device

import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DesktopDeviceIdentityTest {
    private val root = createTempDirectory("device").toFile()
    private val guid = "1b2c3d4e-0f1a-4b2c-8d3e-4f5a6b7c8d9e"

    @AfterTest fun cleanUp() { root.deleteRecursively() }

    @Test fun theIdOfWindowsIsReadFromTheAnswerOfTheRegistry() {
        assertEquals(guid, machineGuidIn("\r\nHKEY_LOCAL_MACHINE\\SOFTWARE\\Microsoft\\Cryptography\r\n    MachineGuid    REG_SZ    $guid\r\n\r\n"))
        assertNull(machineGuidIn("ERROR: The system was unable to find the specified registry key or value."))
        assertNull(machineGuidIn("    MachineGuid    REG_SZ    "))
    }

    @Test fun theSameComputerKeepsItsNameAfterItsDataIsDeleted() {
        val first = desktopDeviceIdentity(File(root, "one")) { guid }
        assertEquals(first.key, desktopDeviceIdentity(File(root, "two")) { guid }.key)
        assertTrue(Regex("[0-9a-f]{64}").matches(first.key), "the rules of the server accept only this form")
        assertFalse(guid in first.toString())
    }

    @Test fun withoutAnIdOfTheSystemOneIsRemembered() {
        val here = File(root, "data")
        assertEquals(desktopDeviceIdentity(here) { null }.key, desktopDeviceIdentity(here) { null }.key)
        assertNotEquals(desktopDeviceIdentity(here) { null }.key, desktopDeviceIdentity(File(root, "other")) { null }.key)
    }
}
