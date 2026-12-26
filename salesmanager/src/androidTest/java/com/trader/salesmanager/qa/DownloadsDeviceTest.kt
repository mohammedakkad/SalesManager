package com.trader.salesmanager.qa

import android.Manifest.permission.READ_EXTERNAL_STORAGE
import android.Manifest.permission.WRITE_EXTERNAL_STORAGE
import android.content.ContentUris
import android.content.Context
import android.os.Build
import android.os.Environment
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.provider.MediaStore.Downloads
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.trader.salesmanager.util.export.ExportManager
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Android itself takes the file, in its own way on each version. */
@RunWith(AndroidJUnit4::class)
class DownloadsDeviceTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    @Test fun anExportedFileReachesTheDownloads() {
        val name = "qa-${System.currentTimeMillis()}.xlsx"
        val file = File(context.cacheDir, name).apply { writeText("صفوف") }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            // As if the user allowed it: Android's question for writing gives reading with it, and the storage opens for both only.
            for (permission in listOf(READ_EXTERNAL_STORAGE, WRITE_EXTERNAL_STORAGE)) {
                assertEquals("", shell("pm grant ${context.packageName} $permission"))
            }
            val saved = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), name)
            try {
                // Android opens the storage to an application that is already running a moment after the permission. A user
                // sees the question close meanwhile; if it took longer, the first file would fail.
                val start = SystemClock.elapsedRealtime()
                while (!ExportManager.saveToDownloads(context, file, name)) {
                    if (SystemClock.elapsedRealtime() - start > 10_000) {
                        val answer = context.checkSelfPermission(WRITE_EXTERNAL_STORAGE)
                        throw AssertionError("Not saved. Permission $answer, storage ${Environment.getExternalStorageState()}", runCatching { file.copyTo(saved, true) }.exceptionOrNull())
                    }
                    Thread.sleep(20)
                }
                val waited = SystemClock.elapsedRealtime() - start
                assertTrue("The storage opened only after $waited ms", waited < 1_000)
                assertEquals("صفوف", saved.readText())
            } finally {
                saved.delete()
            }
        } else {
            assertTrue(ExportManager.saveToDownloads(context, file, name))
            val resolver = context.contentResolver
            val id = resolver.query(Downloads.EXTERNAL_CONTENT_URI, arrayOf(Downloads._ID), "${Downloads.DISPLAY_NAME} = ?", arrayOf(name), null)!!
                .use { assertTrue(it.moveToFirst()); it.getLong(0) }
            val saved = ContentUris.withAppendedId(Downloads.EXTERNAL_CONTENT_URI, id)
            try {
                assertEquals("صفوف", resolver.openInputStream(saved)!!.use { it.readBytes().decodeToString() })
            } finally {
                resolver.delete(saved, null, null)
            }
        }
    }

    private fun shell(command: String): String {
        val output = InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(command)
        return ParcelFileDescriptor.AutoCloseInputStream(output).use { it.readBytes().decodeToString() } // ends when the command does
    }
}
