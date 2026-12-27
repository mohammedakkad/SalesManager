package com.trader.salesmanager.desktop

import java.io.File
import java.time.Instant
import java.util.logging.FileHandler
import java.util.logging.Formatter
import java.util.logging.Level
import java.util.logging.LogRecord
import java.util.logging.Logger

/**
 * The application's log, `logs` in its data directory: five files of 512 KB, the oldest replaced first. Only fixed
 * texts are logged, and of an exception only its types and places: messages can hold names, codes, amounts or tokens.
 */
object AppLog {
    private val logger = Logger.getLogger("SalesManager").apply { useParentHandlers = false }

    fun start(directory: File) {
        val logs = File(directory, "logs").apply { mkdirs() }
        // In a FileHandler pattern "%" is special, and a Windows user name may contain it.
        val pattern = logs.path.replace("%", "%%") + "/salesmanager-%g.log"
        logger.addHandler(FileHandler(pattern, 512 * 1024, 5, true).apply { formatter = SafeFormatter; encoding = "UTF-8" })
        Thread.setDefaultUncaughtExceptionHandler { _, error -> error("Uncaught exception", error) }
    }

    fun stop() = logger.handlers.forEach { logger.removeHandler(it); it.close() }

    fun info(text: String) = logger.info(text)

    fun error(text: String, error: Throwable) = logger.log(Level.SEVERE, text, error)
}

private object SafeFormatter : Formatter() {
    override fun format(record: LogRecord) = buildString {
        append(Instant.ofEpochMilli(record.millis)).append(' ').append(record.level).append(' ').append(record.message).append('\n')
        generateSequence(record.thrown) { it.cause }.take(5).forEach { error ->
            append("  ").append(error.javaClass.name).append('\n')
            error.stackTrace.take(30).forEach { append("    at ").append(it).append('\n') }
        }
    }
}
