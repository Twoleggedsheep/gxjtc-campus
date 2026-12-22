package com.campus.schedule.core

import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption.*

/** 同目录替换。损坏文件保留供恢复，不用坏文件覆盖上次有效副本。 */
object SafeJson {
    private fun previous(file: File) = File(file.path + ".previous")
    private fun replace(file: File, bytes: ByteArray) {
        file.parentFile?.mkdirs()
        val tmp = File(file.path + ".pending")
        FileOutputStream(tmp).use { it.write(bytes); it.fd.sync() }
        Files.move(tmp.toPath(), file.toPath(), ATOMIC_MOVE, REPLACE_EXISTING)
    }

    @Synchronized fun <T> read(file: File, decode: (String) -> T): T? {
        for (source in listOf(file, previous(file))) {
            if (!source.exists()) continue
            try { return decode(source.readText()) } catch (_: Exception) { continue }
        }
        return null
    }

    @Synchronized fun write(file: File, text: String, validate: (String) -> Unit) {
        validate(text)
        if (file.exists()) {
            val old = file.readBytes()
            if (runCatching { validate(String(old, Charsets.UTF_8)) }.isSuccess) {
                replace(previous(file), old)
            } else {
                replace(File(file.path + ".damaged-" + System.currentTimeMillis()), old)
            }
        }
        replace(file, text.toByteArray())
    }

    @Synchronized fun clearHistory(file: File) {
        Files.deleteIfExists(previous(file).toPath())
    }
}
