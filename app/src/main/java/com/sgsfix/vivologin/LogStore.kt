package com.sgsfix.vivologin

import android.content.Context
import java.io.File

object LogStore {
    private const val LOG_FILE_NAME = "vivo_sgs_fix.log"
    private const val MAX_BYTES = 512 * 1024L
    private const val KEEP_BYTES = 256 * 1024

    private fun getFile(context: Context): File = File(context.filesDir, LOG_FILE_NAME)

    @Synchronized
    fun append(context: Context, text: String) {
        if (text.isBlank()) return
        val file = getFile(context)
        runCatching {
            if (file.exists() && file.length() > MAX_BYTES) {
                val allBytes = file.readBytes()
                val start = (allBytes.size - KEEP_BYTES).coerceAtLeast(0)
                file.writeBytes(allBytes.copyOfRange(start, allBytes.size))
            }
            file.appendText(if (text.endsWith("\n")) text else "$text\n")
        }
    }

    @Synchronized
    fun readAll(context: Context): String {
        val file = getFile(context)
        if (!file.exists()) return ""
        return runCatching { file.readText() }.getOrDefault("")
    }

    @Synchronized
    fun clear(context: Context) {
        val file = getFile(context)
        runCatching {
            if (file.exists()) file.writeText("")
        }
    }
}
