package com.codeteam.writer

/** Text rules of the `.bru` and `bruno.json` formats. */

private val LINE_BREAKS = Regex("\\s*[\\r\\n\\u2028\\u2029]+\\s*")

// A `.bru` block ends at a `}` in column 0 and `'''` opens a multiline value,
// so text read from source code must stay on one line and carry neither.
internal fun bruLine(text: String): String = text.replace(LINE_BREAKS, " ").replace("'''", "'").trim()

internal fun bruKey(name: String): String {
    val key = bruLine(name)
    return if (key.any { it.isWhitespace() || it in ":\"{}" }) "\"${key.replace("\"", "\\\"")}\"" else key
}

internal fun jsonEscape(text: String): String = buildString {
    text.forEach { c ->
        when (c) {
            '"' -> append("\\\"")
            '\\' -> append("\\\\")
            '\n' -> append("\\n")
            '\r' -> append("\\r")
            '\t' -> append("\\t")
            else -> if (c < ' ') append("\\u%04x".format(c.code)) else append(c)
        }
    }
}

/** Literal query values are encoded; `{{variables}}` are left for Bruno to resolve. */
internal fun urlValue(text: String): String {
    val value = bruLine(text)
    if ("{{" in value) return value
    return value.replace("%", "%25").replace(" ", "%20").replace("&", "%26").replace("#", "%23")
}

/** A collection name (or part of it) must not be able to leave the output directory. */
internal fun isSafeNamePart(part: String): Boolean =
    '/' !in part && '\\' !in part && part.trim() != "." && part.trim() != ".."

private val CREDENTIAL_KEYS = listOf("token", "username", "password", "apiKey")
private val VARS_BLOCK = Regex("(?m)^vars \\{\\n((?:.*\\n)*?)\\}")
private val SECRET_BLOCK = Regex("(?m)^vars:secret \\[([^\\]]*)\\]")

/**
 * Content of an environment file. An existing file keeps everything the user put there:
 * only `baseUrl` is refreshed and missing credentials are declared as secrets, whose
 * values Bruno stores outside the file. [variables] the URLs need are added empty.
 */
internal fun environmentContent(
    existing: String?,
    baseUrl: String,
    credentials: List<String>,
    variables: List<String> = emptyList()
): String {
    val baseUrlLine = "  baseUrl: ${bruLine(baseUrl)}"
    var text = existing?.replace("\r\n", "\n") ?: "vars {\n$baseUrlLine\n}\n"
    val block = VARS_BLOCK.find(text)
    if (block == null) text = "vars {\n$baseUrlLine\n}\n$text"
    val vars = VARS_BLOCK.find(text)!!

    val lines = vars.groupValues[1].lines().filter { it.isNotEmpty() }.toMutableList()
    // Older versions wrote empty credentials in plain `vars`; an empty one holds nothing to lose.
    val emptied = CREDENTIAL_KEYS.filter { key ->
        lines.removeAll { Regex("\\s*~?$key:\\s*").matches(it) }
    }
    val baseIndex = lines.indexOfFirst { it.trimStart().startsWith("baseUrl:") }
    if (baseIndex >= 0) lines[baseIndex] = baseUrlLine else lines.add(0, baseUrlLine)
    val present = lines.map { it.substringBefore(':').trim().removePrefix("~") }.toSet()
    lines.addAll(variables.filterNot { it in present }.map { "  $it: " })
    text = text.replaceRange(vars.range, "vars {\n" + lines.joinToString("") { "$it\n" } + "}")

    val secretBlock = SECRET_BLOCK.find(text)
    val secrets = secretBlock?.groupValues?.get(1)?.split(',', '\n')?.map { it.trim() }
        ?.filter { it.isNotEmpty() }.orEmpty()
    val declared = secrets.map { it.removePrefix("~") } +
        lines.map { it.substringBefore(':').trim().removePrefix("~") }
    val missing = (emptied + credentials).distinct().filterNot { it in declared }
    if (missing.isNotEmpty()) {
        val replacement = "vars:secret [\n" + (secrets + missing).joinToString(",\n") { "  $it" } + "\n]"
        text = if (secretBlock != null) {
            text.replaceRange(secretBlock.range, replacement)
        } else {
            text.trimEnd('\n') + "\n$replacement\n"
        }
    }
    return if (existing?.contains("\r\n") == true) text.replace("\n", "\r\n") else text
}
