package io.luftaquila.hometty.core

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream

/** A home folder the shell can enter: blank (internal storage) or a searchable directory. */
fun usableHomeFolder(path: String): Boolean =
    path.isBlank() || File(path).let { it.isDirectory && it.canExecute() }

/** Reads at most [limit] bytes; a longer stream fails instead of filling memory. */
fun InputStream.readBytesLimited(limit: Int): ByteArray {
    val output = ByteArrayOutputStream()
    val buffer = ByteArray(8192)
    while (true) {
        val n = read(buffer)
        if (n < 0) break
        require(output.size() + n <= limit) { "More than $limit bytes" }
        output.write(buffer, 0, n)
    }
    return output.toByteArray()
}
