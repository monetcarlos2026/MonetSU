package com.monetcarlos.monetsu.manager.tools

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.util.Properties
import java.util.zip.ZipFile
import java.nio.file.Files

internal class AdbModuleStore(private val context: Context) {
    data class Module(
        val id: String,
        val name: String,
        val author: String,
        val description: String,
        val version: String,
        val entries: List<ModuleEntry>,
    )

    private val directory = File(context.filesDir, "adb-module-zips").apply { mkdirs() }
    private val validId = Regex("[A-Za-z0-9][A-Za-z0-9._-]{0,63}")

    suspend fun list(): List<Module> = withContext(Dispatchers.IO) {
        directory.listFiles { file -> file.extension == "zip" }
            .orEmpty().mapNotNull { file -> runCatching { ZipFile(file).use(::metadata) }.getOrNull() }
            .sortedBy { it.name.lowercase() }
    }

    suspend fun install(uri: Uri): Module = withContext(Dispatchers.IO) {
        val staged = File.createTempFile("module-", ".tmp", directory)
        try {
            checkNotNull(context.contentResolver.openInputStream(uri)).use { input ->
                staged.outputStream().use { output ->
                    val buffer = ByteArray(8192)
                    var total = 0
                    while (true) {
                        val size = input.read(buffer)
                        if (size < 0) break
                        total += size
                        check(total <= MAX_ARCHIVE_BYTES)
                        output.write(buffer, 0, size)
                    }
                }
            }
            val module = ZipFile(staged).use { archive ->
                metadata(archive).also { entry ->
                    entry.entries.forEach { script -> archive.readText(script.path, MAX_SCRIPT_BYTES) }
                }
            }
            val destination = file(module.id)
            check(!destination.exists() && staged.renameTo(destination))
            module
        } finally {
            staged.delete()
        }
    }

    suspend fun script(module: Module, entry: ModuleEntry): String = withContext(Dispatchers.IO) {
        require(entry in module.entries)
        ZipFile(file(module.id)).use { archive -> archive.readText(entry.path, MAX_SCRIPT_BYTES) }
    }

    suspend fun codeFiles(module: Module): List<String> = withContext(Dispatchers.IO) {
        ZipFile(file(module.id)).use { archive ->
            archive.entries().asSequence()
                .filter { !it.isDirectory && it.name.substringAfterLast('.', "").lowercase() in CODE_EXTENSIONS }
                .map { it.name }
                .sortedWith(compareBy<String> { it != "module.prop" }.thenBy { it })
                .toList()
        }
    }

    suspend fun source(module: Module, path: String): String = withContext(Dispatchers.IO) {
        ZipFile(file(module.id)).use { archive -> archive.readText(path, MAX_PREVIEW_BYTES) }
    }

    suspend fun uninstall(module: Module): Boolean = withContext(Dispatchers.IO) { file(module.id).delete() }

    fun archives(): List<File> = directory.listFiles { file -> file.isFile && file.extension == "zip" }
        .orEmpty().sortedBy { it.name }

    fun stageArchive(from: InputStream, name: String): Pair<File, File> {
        val staged = File.createTempFile("restore-", ".tmp", directory)
        try {
            staged.outputStream().use { from.copyBoundedTo(it, MAX_ARCHIVE_BYTES.toLong()) }
            val module = ZipFile(staged).use { zip ->
                metadata(zip).also { it.entries.forEach { entry -> zip.readText(entry.path, MAX_SCRIPT_BYTES) } }
            }
            val destination = file(module.id)
            require(destination.name == name)
            return staged to destination
        } catch (error: Exception) {
            staged.delete()
            throw error
        }
    }

    fun restoreArchive(staged: File, destination: File): Boolean = try {
        Files.move(staged.toPath(), destination.toPath())
        true
    } catch (_: java.nio.file.FileAlreadyExistsException) {
        false
    }

    private fun file(id: String): File {
        require(validId.matches(id))
        return File(directory, "$id.zip")
    }

    private fun metadata(archive: ZipFile): Module {
        require(archive.size() <= 1024)
        val paths = HashSet<String>()
        for (entry in archive.entries()) {
            val path = entry.name.removeSuffix("/")
            require(path.split('/').none { it.isBlank() || it == "." || it == ".." })
            require('\\' !in path && ':' !in path && paths.add(path))
        }
        val props = Properties().apply { load(archive.readText("module.prop", 16 * 1024).reader()) }
        val id = props.getProperty("id", "").trim()
        val name = props.getProperty("name", "").trim().take(120)
        require(validId.matches(id) && name.isNotEmpty())
        val scripts = ModuleEntry.entries.filter { archive.getEntry(it.path)?.isDirectory == false }
        val version = props.getProperty("version", "").trim().take(48)
        val versionCode = props.getProperty("versionCode", "").trim().take(15)
        return Module(
            id = id,
            name = name,
            author = props.getProperty("author", "").trim().take(120),
            description = props.getProperty("description", "").trim().take(512),
            version = when {
                version.isEmpty() -> versionCode
                versionCode.isEmpty() || version == versionCode -> version
                else -> "$version ($versionCode)"
            },
            entries = scripts,
        )
    }

    private fun ZipFile.readText(path: String, limit: Int): String {
        val entry = checkNotNull(getEntry(path))
        require(!entry.isDirectory && entry.size in 0..limit.toLong())
        return getInputStream(entry).use { it.readTextUpTo(limit) }
    }

    private fun InputStream.readTextUpTo(limit: Int): String {
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(4096)
        while (true) {
            val count = read(buffer)
            if (count < 0) return output.toString(Charsets.UTF_8.name())
            require(output.size() + count <= limit)
            output.write(buffer, 0, count)
        }
    }
}

private const val MAX_ARCHIVE_BYTES = 32 * 1024 * 1024
private const val MAX_SCRIPT_BYTES = 48 * 1024
private const val MAX_PREVIEW_BYTES = 128 * 1024
private val CODE_EXTENSIONS = setOf("prop", "sh", "js", "mjs", "css", "html", "htm", "json", "xml", "yaml", "yml", "toml", "ini")
