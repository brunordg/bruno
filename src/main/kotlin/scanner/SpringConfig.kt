package com.codeteam.scanner

import com.intellij.openapi.diagnostic.logger
import com.intellij.openapi.module.Module
import com.intellij.openapi.project.Project
import com.intellij.openapi.roots.ProjectFileIndex
import com.intellij.openapi.vfs.VfsUtilCore
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.psi.search.FilenameIndex
import com.intellij.psi.search.GlobalSearchScope
import org.yaml.snakeyaml.LoaderOptions
import org.yaml.snakeyaml.Yaml
import org.yaml.snakeyaml.constructor.SafeConstructor
import java.util.Properties

/** The `application.*` settings that change the URL a controller answers on. */
internal class SpringConfig(private val values: Map<String, String>) {

    /** Value of a property, with Spring's relaxed binding (`context-path` = `contextPath`). */
    fun get(key: String): String? = values[canonical(key)]?.let { resolve(it, mutableSetOf()) }?.takeIf { it.isNotBlank() }

    /**
     * Replaces `${key}` and `${key:default}`. A placeholder with no value becomes the
     * Bruno variable `{{key}}` and its name is added to [unresolved].
     */
    fun resolve(text: String, unresolved: MutableSet<String>, seen: Set<String> = emptySet()): String {
        val start = text.indexOf("\${")
        if (start < 0) return text
        var depth = 0
        var end = -1
        for (i in start + 1 until text.length) {
            if (text[i] == '{') depth++
            if (text[i] == '}' && --depth == 0) {
                end = i
                break
            }
        }
        if (end < 0) return text

        val expression = text.substring(start + 2, end)
        val key = expression.substringBefore(':')
        val fallback = if (':' in expression) expression.substringAfter(':') else null
        val value = values[canonical(key)]?.takeIf { key !in seen } ?: fallback
        val replacement = if (value != null) {
            resolve(value, unresolved, seen + key)
        } else {
            val name = key.replace(Regex("[^A-Za-z0-9_.-]"), "-")
            unresolved.add(name)
            "{{$name}}"
        }
        return text.substring(0, start) + replacement + resolve(text.substring(end + 1), unresolved, seen)
    }

    /** `server.servlet.context-path` + `spring.mvc.servlet.path`, or the WebFlux base path. */
    fun basePath(unresolved: MutableSet<String>): String {
        fun segment(key: String) = values[canonical(key)]?.let { resolve(it, unresolved).trim().trim('/') }.orEmpty()
        val parts = segment("spring.webflux.base-path").takeIf { it.isNotEmpty() }?.let(::listOf)
            ?: listOf(segment("server.servlet.context-path"), segment("spring.mvc.servlet.path"))
        return parts.filter { it.isNotEmpty() }.joinToString("") { "/$it" }
    }

    /** `http(s)://localhost:port` when the project changes the port or enables SSL. */
    fun localBaseUrl(): String? {
        val port = get("server.port")?.toIntOrNull()?.takeIf { it in 1..65535 }
        val ssl = get("server.ssl.enabled")?.toBoolean() ?: (get("server.ssl.key-store") != null)
        if (port == null && !ssl) return null
        return "${if (ssl) "https" else "http"}://localhost:${port ?: 8080}"
    }

    companion object {
        private val EXTENSIONS = listOf("yml", "yaml", "properties")

        private fun canonical(key: String) = key.trim().replace("-", "").replace("_", "").lowercase()

        /** Loads the production configuration of [module], or of the whole project when it has none. */
        fun load(project: Project, module: Module?): SpringConfig {
            val scopes = listOfNotNull(
                module?.let { GlobalSearchScope.moduleScope(it) },
                GlobalSearchScope.projectScope(project)
            )
            for (scope in scopes) {
                val base = read(project, scope, listOf("bootstrap", "application"))
                if (base.isEmpty()) continue
                val profiles = SpringConfig(base).get("spring.profiles.active")
                    ?.split(',')?.map { it.trim() }.orEmpty()
                return SpringConfig(base + read(project, scope, profiles.map { "application-$it" }))
            }
            return SpringConfig(emptyMap())
        }

        private fun read(project: Project, scope: GlobalSearchScope, names: List<String>): Map<String, String> {
            val index = ProjectFileIndex.getInstance(project)
            val result = mutableMapOf<String, String>()
            names.forEach { name ->
                // Later entries win: deeper files (config/) over shallow ones, .properties over YAML.
                EXTENSIONS.flatMap { FilenameIndex.getVirtualFilesByName("$name.$it", scope) }
                    .filterNot { index.isInTestSourceContent(it) }
                    .sortedWith(compareBy({ it.path.count { c -> c == '/' } }, { EXTENSIONS.indexOf(it.extension) }, { it.path }))
                    .forEach { result.putAll(parse(it)) }
            }
            return result
        }

        private fun parse(file: VirtualFile): Map<String, String> = try {
            val text = VfsUtilCore.loadText(file)
            val result = mutableMapOf<String, String>()
            if (file.extension == "properties") {
                val properties = Properties().apply { load(text.reader()) }
                properties.stringPropertyNames().forEach { result[canonical(it)] = properties.getProperty(it) }
            } else {
                Yaml(SafeConstructor(LoaderOptions())).loadAll(text).forEach { document ->
                    val flat = mutableMapOf<String, String>()
                    flatten("", document, flat)
                    // Documents bound to a profile are not the default configuration.
                    if (flat.keys.none { it == canonical("spring.config.activate.on-profile") }) result.putAll(flat)
                }
            }
            result
        } catch (e: Exception) {
            // A half-edited file must not stop the generation; its placeholders stay as variables.
            logger<SpringConfig>().warn("Could not read ${file.path}", e)
            emptyMap()
        }

        private fun flatten(prefix: String, node: Any?, into: MutableMap<String, String>) {
            when (node) {
                is Map<*, *> -> node.forEach { (key, value) ->
                    flatten(if (prefix.isEmpty()) "$key" else "$prefix.$key", value, into)
                }
                null, is List<*> -> {}
                else -> into[canonical(prefix)] = node.toString()
            }
        }
    }
}
