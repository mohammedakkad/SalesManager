package com.trader.salesmanager.desktop

import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.channels.OverlappingFileLockException
import java.util.UUID
import kotlin.concurrent.thread

/**
 * One running application per data directory: two would share the settings file and the database. A second launch asks
 * the first one, over the loopback address, to show its window.
 */
class SingleInstance private constructor(private val lockFile: RandomAccessFile, private val server: ServerSocket) : AutoCloseable {
    override fun close() {
        server.close()
        lockFile.close() // releases the lock
    }

    companion object {
        /** Null when another application is running; it was then asked to come to the front. */
        fun acquire(directory: File, waitMillis: Long = 0, onSecondLaunch: () -> Unit): SingleInstance? {
            directory.mkdirs()
            val address = File(directory, "instance.address")
            val lockFile = RandomAccessFile(File(directory, "instance.lock"), "rw")
            val deadline = System.nanoTime() + waitMillis * 1_000_000
            while (!locked(lockFile)) {
                if (System.nanoTime() >= deadline) {
                    lockFile.close()
                    askToShow(address)
                    return null
                }
                Thread.sleep(100)
            }
            val token = UUID.randomUUID().toString()
            val server = ServerSocket(0, 5, InetAddress.getLoopbackAddress())
            address.writeText("${server.localPort} $token")
            thread(isDaemon = true, name = "single-instance") {
                while (!server.isClosed) {
                    try {
                        server.accept().use { caller ->
                            caller.soTimeout = 1_000
                            val sent = caller.getInputStream().readNBytes(token.length).decodeToString()
                            if (sent == token) onSecondLaunch()
                        }
                    } catch (_: IOException) {
                    }
                }
            }
            return SingleInstance(lockFile, server)
        }

        private fun locked(file: RandomAccessFile) = try {
            file.channel.tryLock() != null
        } catch (_: OverlappingFileLockException) {
            false // the same process, in tests
        }

        private fun askToShow(address: File) {
            try {
                val (port, token) = address.readText().split(' ')
                Socket().use {
                    it.connect(InetSocketAddress(InetAddress.getLoopbackAddress(), port.toInt()), 1_000)
                    it.getOutputStream().write(token.encodeToByteArray())
                }
            } catch (_: Exception) {
                // The first one is just starting or stopping; it needs no help to show its window.
            }
        }
    }
}
