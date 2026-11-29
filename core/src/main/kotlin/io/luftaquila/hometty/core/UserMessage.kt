package io.luftaquila.hometty.core

/** A locale-independent error; its key and arguments resolve when shown. */
class UserMessage(val key: String, vararg val arguments: Any) : IllegalArgumentException(key)

/** A home folder the shell can enter: blank (internal storage) or a searchable directory. */
fun usableHomeFolder(path: String): Boolean =
    path.isBlank() || java.io.File(path).let { it.isDirectory && it.canExecute() }

fun requireMessage(condition: Boolean, key: String, vararg arguments: Any) {
    if (!condition) throw UserMessage(key, *arguments)
}

/** Reads at most [limit] bytes; a longer stream fails instead of filling memory. */
fun java.io.InputStream.readBytesLimited(limit: Int): ByteArray {
    val output = java.io.ByteArrayOutputStream()
    val buffer = ByteArray(8192)
    while (true) {
        val n = read(buffer)
        if (n < 0) break
        require(output.size() + n <= limit) { "More than $limit bytes" }
        output.write(buffer, 0, n)
    }
    return output.toByteArray()
}
