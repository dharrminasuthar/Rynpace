package app.rynpace.github.shared.store

import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.NSDocumentDirectory
import platform.Foundation.NSFileManager
import platform.Foundation.NSString
import platform.Foundation.NSUTF8StringEncoding
import platform.Foundation.NSUserDomainMask
import platform.Foundation.stringWithContentsOfFile
import platform.Foundation.writeToFile

@OptIn(ExperimentalForeignApi::class)
private class IosDocumentFileStorage(private val fileName: String) : RynpaceFileStorage {
    private fun filePath(): String? {
        val urls = NSFileManager.defaultManager.URLsForDirectory(
            directory = NSDocumentDirectory,
            inDomains = NSUserDomainMask,
        )
        val dirUrl = urls.firstOrNull() as? platform.Foundation.NSURL ?: return null
        return dirUrl.URLByAppendingPathComponent(fileName)?.path
    }

    override fun read(): String? {
        val path = filePath() ?: return null
        if (!NSFileManager.defaultManager.fileExistsAtPath(path)) return null
        return NSString.stringWithContentsOfFile(
            path = path,
            encoding = NSUTF8StringEncoding,
            error = null,
        )
    }

    override fun write(content: String) {
        val path = filePath() ?: return
        @Suppress("CAST_NEVER_SUCCEEDS")
        (content as NSString).writeToFile(
            path = path,
            atomically = true,
            encoding = NSUTF8StringEncoding,
            error = null,
        )
    }

    override fun clear() {
        val path = filePath() ?: return
        if (NSFileManager.defaultManager.fileExistsAtPath(path)) {
            NSFileManager.defaultManager.removeItemAtPath(path, error = null)
        }
    }
}

actual fun createDefaultFileStorage(): RynpaceFileStorage =
    IosDocumentFileStorage("rynpace_diary_v1.json")
