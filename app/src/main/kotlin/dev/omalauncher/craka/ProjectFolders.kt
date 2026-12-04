package dev.omalauncher.craka

import java.io.File
import java.nio.file.Files

internal const val PROJECT_PATH = "/root/Projects"
internal const val PROJECT_FOLDER = "Projects"

internal fun validProjectName(name: String): Boolean =
    name.isNotBlank() && name.length <= 120 && !name.startsWith('.') &&
        name.none { it.isISOControl() || it == '/' || it == '\\' }

internal fun projectRoot(home: File, create: Boolean = false): File {
    val root = File(home, PROJECT_FOLDER)
    check(!Files.isSymbolicLink(root.toPath()))
    if (create) check(root.isDirectory || root.mkdir())
    return root
}

internal fun projectDirectories(home: File): List<File> =
    projectRoot(home).listFiles().orEmpty().filter {
        validProjectName(it.name) && it.isDirectory && !Files.isSymbolicLink(it.toPath())
    }.sortedBy { it.name.lowercase() }

internal fun projectDirectory(home: File, name: String, create: Boolean = false): File {
    require(validProjectName(name))
    val root = projectRoot(home, create)
    val folder = File(root, name)
    check(!Files.isSymbolicLink(folder.toPath()))
    if (create) check(folder.mkdir()) else check(folder.isDirectory)
    return folder
}
