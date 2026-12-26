package com.monetcarlos.monetsu.manager.diagnostics

import android.content.Context
import java.io.File

/** Only explicit MonetSU diagnostic recordings, in app-private storage. */
internal class ConsoleRecordings(context: Context) {
    private val directory = File(context.filesDir, "console-recordings")
    companion object {
        const val MAX_CHARS = 80_000
        const val MAX_RECORDS = 8
        const val MAX_DURATION_MS = 300_000L
        const val MAX_ENTRIES = 1000
    }
    fun list(): List<File> = directory.listFiles().orEmpty()
        .filter { it.isFile && it.name.matches(Regex("MonetSU-[0-9]+-[0-9]+\\.txt")) }
        .sortedByDescending { it.lastModified() }
    @Synchronized
    fun save(report: String): File {
        check(directory.isDirectory || directory.mkdirs())
        val temp = File.createTempFile("record-", ".tmp", directory)
        try {
            temp.writeText(report.take(MAX_CHARS))
            val target = File(directory, "MonetSU-${System.currentTimeMillis()}-${System.nanoTime().ushr(1)}.txt")
            check(temp.renameTo(target))
            list().drop(MAX_RECORDS).forEach { it.delete() }
            return target
        } finally {
            temp.delete()
        }
    }
    fun read(file: File): String {
        require(file in list() && file.length() <= MAX_CHARS * 4L)
        return file.readText().take(MAX_CHARS)
    }
    @Synchronized
    fun remove(file: File): Boolean = file in list() && file.delete()
}
