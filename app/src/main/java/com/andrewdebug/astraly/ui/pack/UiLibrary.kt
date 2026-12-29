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

    private fun backup(id:String) = File(directory,file(id).name+".previous")
    fun hasPrevious(id:String) = backup(id).isFile
    fun previous(id:String) = backup(id).inputStream().use(UiFormat::read).also {
        require(it.manifest.id==id)
    }

    private fun publish(destination:File,pack:UiPack) {
        val bytes=UiFormat.encode(pack)
        require(UiFormat.read(bytes.inputStream()).manifest.id==pack.manifest.id)
        val temp=File.createTempFile("install-", ".part",directory)
        try {
            temp.outputStream().use { it.write(bytes); it.fd.sync() }
            Files.move(temp.toPath(),destination.toPath(),StandardCopyOption.ATOMIC_MOVE,
                StandardCopyOption.REPLACE_EXISTING)
        } finally {
            temp.delete()
        }
    }

    fun install(pack: UiPack, replace: Boolean) = synchronized(lock) {
        val id=pack.manifest.id
        val destination=file(id)
        require(destination.exists()==replace)
        require(replace || ids().size<32) { "Limite de 32 interfaces importadas" }
        check(directory.isDirectory || directory.mkdirs())
        // Preserve only the last readable revision. A corrupt installation
        // must not overwrite the recovery copy when it is repaired.
        if(replace) {
            val old=try { load(id) } catch(_:Exception) { null }
            if(old!=null) publish(backup(id),old)
        }
        publish(destination,pack)
    }

    fun remove(id: String) = synchronized(lock) {
        Files.deleteIfExists(backup(id).toPath())
        check(file(id).delete())
    }

    private companion object { val lock=Any() }
}
