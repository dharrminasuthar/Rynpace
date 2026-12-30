package app.rynpace.github.shared.store

import java.io.File

private class JvmLocalFileStorage(private val file: File) : RynpaceFileStorage {
    override fun read(): String? = runCatching {
        if (file.isFile) file.readText(Charsets.UTF_8) else null
    }.getOrNull()

    override fun write(content: String) {
        try {
            file.parentFile?.mkdirs()
            file.writeText(content, Charsets.UTF_8)
        } catch (_: Throwable) {
            // Best-effort local persistence.
        }
    }

    override fun clear() {
        try {
            if (file.exists()) file.delete()
        } catch (_: Throwable) {
            // Best-effort local cleanup.
        }
    }
}

actual fun createDefaultFileStorage(): RynpaceFileStorage {
    val home = System.getProperty("user.home").orEmpty().ifBlank { "." }
    return JvmLocalFileStorage(File(home, ".rynpace/rynpace_diary_v1.json"))
}
