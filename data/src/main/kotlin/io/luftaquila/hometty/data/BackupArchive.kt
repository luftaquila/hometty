package io.luftaquila.hometty.data

import io.luftaquila.hometty.core.Backup
import io.luftaquila.hometty.core.Collections
import io.luftaquila.hometty.core.Settings
import io.luftaquila.hometty.core.readBytesLimited
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlinx.serialization.encodeToString

/** The backup ZIP: backup.json and the imported font, if any. */
object BackupArchive {
    const val JSON = "backup.json"
    const val FONT = "custom-font.ttf"
    const val MAX_FONT = 8L * 1024 * 1024

    fun write(output: OutputStream, backup: Backup, font: ByteArray?) =
        ZipOutputStream(output).use { zip ->
            zip.putNextEntry(ZipEntry(JSON))
            zip.write(json.encodeToString(backup).toByteArray())
            zip.closeEntry()
            if (font != null) {
                zip.putNextEntry(ZipEntry(FONT))
                zip.write(font)
                zip.closeEntry()
            }
        }

    /** The backup in [input], checked before anything is restored. */
    fun read(input: InputStream): Storage.ImportPreview {
        var backup: Backup? = null
        var font: ByteArray? = null
        var total = 0
        val names = mutableSetOf<String>()
        ZipInputStream(input).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                require(
                    entry.name in setOf(JSON, FONT) && names.add(entry.name)
                ) {
                    "Unexpected archive entry"
                }
                val bytes = zip.readBytesLimited(MAX_FONT.toInt())
                total += bytes.size
                require(total <= 12 * 1024 * 1024) { "Archive too large" }
                when (entry.name) {
                    JSON -> backup = json.decodeFromString(bytes.decodeToString())
                    FONT -> font = bytes
                }
            }
        }
        val value = requireNotNull(backup) { "Missing backup.json" }
        require(value.version == 1 && value.settings.version == 1) { "Unsupported backup version" }
        value.settings.values.forEach { (key, v) ->
            requireNotNull(Settings.byKey[key]) { "Unknown setting: $key" }.validate(v)
        }
        require(value.entries.size <= 10000) { "Too many entries" }
        require(value.entries.map { it.id }.distinct().size == value.entries.size)
        require(value.entries.map { it.kind to it.name }.distinct().size == value.entries.size)
        value.entries.forEach { Collections.validate(it.kind, it.name, it.fields) }
        font?.let { bytes ->
            require(
                bytes.size >= 12 &&
                    (bytes.take(4) == listOf<Byte>(0, 1, 0, 0) ||
                        bytes.copyOfRange(0, 4).decodeToString() in setOf("OTTO", "ttcf", "true"))
            ) {
                "Invalid font"
            }
        }
        return Storage.ImportPreview(value, font)
    }
}
