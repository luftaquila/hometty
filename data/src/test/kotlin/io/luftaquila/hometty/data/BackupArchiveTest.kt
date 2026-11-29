package io.luftaquila.hometty.data

import io.luftaquila.hometty.core.Backup
import io.luftaquila.hometty.core.Entry
import io.luftaquila.hometty.core.Fields
import io.luftaquila.hometty.core.Kinds
import io.luftaquila.hometty.core.SettingsSnapshot
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class BackupArchiveTest {
    private val alias = Entry("1", Kinds.ALIAS, "cr", mapOf(Fields.COMMAND to "chrome"), 1)
    private val font = byteArrayOf(0, 1, 0, 0) + ByteArray(12)

    private fun archive(backup: Backup, font: ByteArray? = null) =
        ByteArrayOutputStream().also { BackupArchive.write(it, backup, font) }.toByteArray()

    private fun read(bytes: ByteArray) = BackupArchive.read(ByteArrayInputStream(bytes))

    private fun rejects(backup: Backup, font: ByteArray? = null) {
        assertThrows(IllegalArgumentException::class.java) { read(archive(backup, font)) }
    }

    @Test
    fun aWrittenBackupReadsBack() {
        val backup = Backup(settings = SettingsSnapshot(values = mapOf("home.username" to "me")), entries = listOf(alias))
        val preview = read(archive(backup, font))
        assertEquals(backup, preview.backup)
        assertArrayEquals(font, preview.font)
    }

    @Test
    fun invalidRecordsAreRefused() {
        rejects(Backup(settings = SettingsSnapshot(), entries = listOf(alias, alias.copy(name = "other"))))
        rejects(Backup(settings = SettingsSnapshot(), entries = listOf(alias, alias.copy(id = "2"))))
        rejects(Backup(settings = SettingsSnapshot(), entries = listOf(alias.copy(kind = "unknown"))))
        rejects(Backup(settings = SettingsSnapshot(), entries = listOf(alias.copy(fields = mapOf(Fields.COMMAND to "x".repeat(300_000))))))
        rejects(Backup(settings = SettingsSnapshot(values = mapOf("appearance.fontSize" to "99")), entries = emptyList()))
    }

    @Test
    fun aFontThatIsNotOneIsRefused() {
        rejects(Backup(settings = SettingsSnapshot(), entries = emptyList()), "not a font at all".toByteArray())
    }

    @Test
    fun onlyTheBackupAndTheFontMayBeInTheArchive() {
        val stray =
            ByteArrayOutputStream()
                .also { out ->
                    ZipOutputStream(out).use {
                        it.putNextEntry(ZipEntry("../evil"))
                        it.write(1)
                        it.closeEntry()
                    }
                }
                .toByteArray()
        assertThrows(IllegalArgumentException::class.java) { read(stray) }
        assertThrows(IllegalArgumentException::class.java) { read(archive(Backup(settings = SettingsSnapshot(), entries = emptyList())).copyOf(10)) }
    }
}
