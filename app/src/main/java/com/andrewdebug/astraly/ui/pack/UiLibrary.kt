package com.andrewdebug.astraly.ui.pack

import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption

// Only a validated identifier determines the destination. The original filename
// and ZIP paths never enter the application's filesystem namespace.
internal class UiLibrary(private val directory: File) {
    private fun file(id: String): File {
        require(UiFormat.validId(id))
        return File(directory,"$id.astralyui")
    }

    fun ids(): List<String> = directory.listFiles().orEmpty()
        .filter { it.isFile && it.extension=="astralyui" }
        .map { it.nameWithoutExtension }.filter(UiFormat::validId).sorted()

    fun load(id: String): UiPack = file(id).inputStream().use(UiFormat::read).also {
        require(it.manifest.id==id)
    }

    fun install(pack: UiPack, replace: Boolean) = synchronized(lock) {
        val id=pack.manifest.id
        val destination=file(id)
        require(destination.exists()==replace)
        require(replace || ids().size<32) { "Limite de 32 interfaces importadas" }
        val bytes=UiFormat.encode(pack)
        UiFormat.read(bytes.inputStream())
        check(directory.isDirectory || directory.mkdirs())
        val temp=File.createTempFile("install-", ".part",directory)
        try {
            temp.outputStream().use { it.write(bytes); it.fd.sync() }
            Files.move(temp.toPath(),destination.toPath(),StandardCopyOption.ATOMIC_MOVE,
                StandardCopyOption.REPLACE_EXISTING)
            Unit
        } finally {
            temp.delete()
        }
    }

    fun remove(id: String) = synchronized(lock) { check(file(id).delete()) }

    private companion object { val lock=Any() }
}
