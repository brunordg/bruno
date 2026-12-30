package com.codeteam.scanner

import com.intellij.openapi.externalSystem.autolink.ExternalSystemUnlinkedProjectAware
import com.intellij.openapi.project.Project
import com.intellij.openapi.vfs.VirtualFile

/** A Maven or Gradle project on disk that the IDE has not imported. */
internal class UnimportedProject(val directory: VirtualFile, val system: ExternalSystemUnlinkedProjectAware)

private const val MAX_DEPTH = 3
private val SKIPPED = setOf("build", "target", "out", "node_modules")

/**
 * Without the import there is no Spring on the classpath and no source root, so the scan
 * finds nothing. The IDE only looks for build files in the opened folder itself; this also
 * looks below it, for projects such as `mscadastro/app`.
 */
internal fun findUnimportedProjects(
    project: Project,
    root: VirtualFile,
    systems: List<ExternalSystemUnlinkedProjectAware> =
        ExternalSystemUnlinkedProjectAware.EP_NAME.extensionList
): List<UnimportedProject> {
    fun search(directory: VirtualFile, depth: Int): List<UnimportedProject> {
        val children = directory.children
        val system = systems.firstOrNull { system ->
            children.any { !it.isDirectory && system.isBuildFile(project, it) }
        }
        // The folders below a build file are its modules: the root brings them along.
        if (system != null) {
            return if (system.isLinkedProject(project, directory.path)) emptyList()
            else listOf(UnimportedProject(directory, system))
        }
        if (depth == MAX_DEPTH) return emptyList()
        return children.filter { it.isDirectory && it.name !in SKIPPED && !it.name.startsWith(".") }
            .sortedBy { it.name }
            .flatMap { search(it, depth + 1) }
    }
    return search(root, 0)
}
