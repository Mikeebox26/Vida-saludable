package com.vidasaludable.desktop

import java.io.File
import java.time.LocalDateTime

/** Registro simple en C:\ProgramData\VidaSaludable\registro.txt (para revisar si algo falla). */
object Log {
    private val file by lazy { File(Config.dir, "registro.txt") }

    @Synchronized fun w(msg: String) {
        try {
            if (file.length() > 1_000_000) file.writeText("")
            file.appendText("${LocalDateTime.now().withNano(0)}  $msg\n")
        } catch (_: Exception) {
        }
    }
}
