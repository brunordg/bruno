package com.codeteam.ui

import com.codeteam.MyMessageBundle
import com.codeteam.model.Endpoint
import com.codeteam.settings.AuthMode
import com.codeteam.settings.FolderStrategy
import com.codeteam.settings.RegenerationMode
import com.codeteam.writer.CollectionDiff

internal val NO_CONTROLLER_GROUP: String get() = MyMessageBundle.message("tree.noController")

/**
 * Groups endpoints by their declaring controller. Controllers sharing a simple
 * name across packages get the package appended so the groups stay distinct.
 */
internal fun groupEndpointsByController(endpoints: List<Endpoint>): Map<String, List<Endpoint>> {
    val byQualified = endpoints.groupBy { it.controllerQualifiedName.ifBlank { it.controllerName } }
    val simpleNameCounts = byQualified.keys.groupingBy { simpleName(it) }.eachCount()
    val result = sortedMapOf<String, List<Endpoint>>(String.CASE_INSENSITIVE_ORDER)
    byQualified.forEach { (qualified, group) ->
        val simple = group.first().controllerName.ifBlank { simpleName(qualified) }
        val label = when {
            simple.isBlank() -> NO_CONTROLLER_GROUP
            (simpleNameCounts[simpleName(qualified)] ?: 0) > 1 && qualified.contains('.') ->
                "$simple (${qualified.substringBeforeLast('.')})"
            else -> simple
        }
        result[label] = result[label].orEmpty() + group.sortedWith(compareBy({ it.path }, { it.httpMethod }))
    }
    return result
}

private fun simpleName(qualified: String): String = qualified.substringAfterLast('.')

internal fun matchesFilter(endpoint: Endpoint, query: String): Boolean {
    val needle = query.trim()
    if (needle.isEmpty()) return true
    return listOf(endpoint.httpMethod, endpoint.path, endpoint.handlerName, endpoint.controllerName)
        .any { it.contains(needle, ignoreCase = true) }
}

internal fun confirmLabel(selectedCount: Int): String = MyMessageBundle.message("dialog.confirm", selectedCount)

/** `+2  ~1  -1`, the changed part only when something changes. */
internal fun diffSummary(diff: CollectionDiff): String = listOfNotNull(
    "+${diff.added.size}",
    "~${diff.changed.size}".takeIf { diff.changed.isNotEmpty() },
    "-${diff.removed.size}",
    "=${diff.unchanged.size}"
).joinToString("  ")

enum class DiffChange { ADDED, CHANGED, REMOVED }

/** A folder (change == null) or a changed file (leaf) in the diff preview tree. */
internal data class DiffNode(
    val name: String,
    val change: DiffChange? = null,
    val children: MutableList<DiffNode> = mutableListOf()
)

/** Builds a folder tree of the added, changed and removed files; unchanged files only count in the summary. */
internal fun buildDiffTree(diff: CollectionDiff): DiffNode {
    val root = DiffNode("")
    fun insert(path: String, change: DiffChange) {
        val parts = path.replace('\\', '/').split('/').filter { it.isNotEmpty() }
        var node = root
        parts.dropLast(1).forEach { folder ->
            node = node.children.firstOrNull { it.change == null && it.name == folder }
                ?: DiffNode(folder).also { node.children.add(it) }
        }
        node.children.add(DiffNode(parts.last(), change))
    }
    diff.added.sorted().forEach { insert(it, DiffChange.ADDED) }
    diff.changed.sorted().forEach { insert(it, DiffChange.CHANGED) }
    diff.removed.sorted().forEach { insert(it, DiffChange.REMOVED) }
    fun sort(node: DiffNode) {
        node.children.sortWith(compareBy({ it.change != null }, { it.name }))
        node.children.forEach(::sort)
    }
    sort(root)
    return root
}

internal val FolderStrategy.label: String
    get() = when (this) {
        FolderStrategy.BY_URL_PATH -> MyMessageBundle.message("strategy.byUrlPath")
        FolderStrategy.BY_CONTROLLER -> MyMessageBundle.message("strategy.byController")
        FolderStrategy.FLAT -> MyMessageBundle.message("strategy.flat")
        FolderStrategy.BY_TAG -> MyMessageBundle.message("strategy.byTag")
    }

internal val RegenerationMode.label: String
    get() = when (this) {
        RegenerationMode.OVERWRITE -> MyMessageBundle.message("mode.overwrite")
        RegenerationMode.ADD_ONLY -> MyMessageBundle.message("mode.addOnly")
    }

internal val AuthMode.label: String
    get() = when (this) {
        AuthMode.NONE -> MyMessageBundle.message("auth.none")
        AuthMode.BEARER -> MyMessageBundle.message("auth.bearer")
        AuthMode.BASIC -> MyMessageBundle.message("auth.basic")
        AuthMode.API_KEY -> MyMessageBundle.message("auth.apiKey")
    }

internal val FolderStrategy.description: String
    get() = when (this) {
        FolderStrategy.BY_URL_PATH -> MyMessageBundle.message("strategy.byUrlPath.description")
        FolderStrategy.BY_CONTROLLER -> MyMessageBundle.message("strategy.byController.description")
        FolderStrategy.FLAT -> MyMessageBundle.message("strategy.flat.description")
        FolderStrategy.BY_TAG -> MyMessageBundle.message("strategy.byTag.description")
    }

internal val RegenerationMode.description: String
    get() = when (this) {
        RegenerationMode.OVERWRITE -> MyMessageBundle.message("mode.overwrite.description")
        RegenerationMode.ADD_ONLY -> MyMessageBundle.message("mode.addOnly.description")
    }
