package app.rynpace.github.shared.store

interface RynpaceFileStorage {
    fun read(): String?
    fun write(content: String)
    fun clear()
}

class InMemoryFileStorage(initial: String? = null) : RynpaceFileStorage {
    private var data: String? = initial
    override fun read(): String? = data
    override fun write(content: String) {
        data = content
    }
    override fun clear() {
        data = null
    }
}

expect fun createDefaultFileStorage(): RynpaceFileStorage
