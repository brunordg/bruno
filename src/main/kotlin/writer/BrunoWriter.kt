package com.codeteam.writer

import com.codeteam.model.BodyKind
import com.codeteam.model.Endpoint
import com.codeteam.model.ParamKind
import com.codeteam.model.RequestBodyField
import com.codeteam.model.RequestParameter
import com.codeteam.settings.AuthMode
import com.codeteam.settings.BrunoGeneratorState
import com.codeteam.settings.FolderStrategy
import com.codeteam.settings.RegenerationMode
import com.codeteam.settings.resolvedDefaultBaseUrl
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.nio.file.attribute.PosixFilePermissions
import kotlin.io.path.createDirectories
import kotlin.io.path.readText
import kotlin.io.path.writeText

data class CollectionDiff(
    val added: List<String>,
    val removed: List<String>,
    val unchanged: List<String>,
    val changed: List<String> = emptyList()
)

/** Lists what the generator created, so Overwrite never deletes a file it did not write. */
private const val RECORD_FILE = ".bruno-generator"

class BrunoWriter {

    /** What a generation would do; the preview and the write both come from it. Paths use `/`. */
    private class Plan(
        val root: Path,
        val writes: Map<String, String>,
        val untouched: Set<String>,
        val removals: List<String>,
        val record: List<String>
    )

    fun computeDiff(
        projectRoot: Path,
        endpoints: List<Endpoint>,
        settings: BrunoGeneratorState,
        outputRoot: Path = projectRoot,
        folderStrategy: FolderStrategy = settings.folderStrategy,
        allEndpoints: List<Endpoint> = endpoints
    ): CollectionDiff {
        val plan = plan(projectRoot, endpoints, settings, outputRoot, folderStrategy, allEndpoints)
        val (existing, added) = plan.writes.keys.partition { Files.exists(plan.root.resolve(it)) }
        val (same, changed) = existing.partition { plan.root.resolve(it).readText() == plan.writes[it] }
        return CollectionDiff(
            added = added.sorted(),
            removed = plan.removals.sorted(),
            unchanged = (same + plan.untouched).sorted(),
            changed = changed.sorted()
        )
    }

    fun writeCollection(
        projectRoot: Path,
        endpoints: List<Endpoint>,
        settings: BrunoGeneratorState,
        outputRoot: Path = projectRoot,
        folderStrategy: FolderStrategy = settings.folderStrategy,
        allEndpoints: List<Endpoint> = endpoints
    ): Path {
        val plan = plan(projectRoot, endpoints, settings, outputRoot, folderStrategy, allEndpoints)
        // Checked before the first write, so a link never leaves a half-generated collection.
        (plan.writes.keys + plan.removals + RECORD_FILE).forEach { requireNoSymlink(plan.root, it) }

        plan.root.resolve("requests").createDirectories()
        plan.root.resolve("environments").createDirectories()
        plan.writes.forEach { (path, content) ->
            val file = plan.root.resolve(path)
            file.parent.createDirectories()
            replace(file, content)
        }
        plan.removals.forEach { delete(plan.root, it) }
        plan.root.resolve(RECORD_FILE).writeText(plan.record.sorted().joinToString("") { "$it\n" })
        return plan.root
    }

    fun collectionRoot(projectRoot: Path, settings: BrunoGeneratorState, outputRoot: Path): Path =
        outputRoot.resolve(resolveCollectionName(projectRoot, settings))

    private fun plan(
        projectRoot: Path,
        endpoints: List<Endpoint>,
        settings: BrunoGeneratorState,
        outputRoot: Path,
        folderStrategy: FolderStrategy,
        allEndpoints: List<Endpoint>
    ): Plan {
        val collectionName = resolveCollectionName(projectRoot, settings)
        require(collectionName.isNotBlank() && isSafeNamePart(collectionName)) {
            "Invalid collection name \"$collectionName\": it cannot contain / or \\, nor be . or .."
        }
        val root = collectionRoot(projectRoot, settings, outputRoot)
        val addOnly = settings.regenerationMode == RegenerationMode.ADD_ONLY
        val writes = LinkedHashMap<String, String>()
        val untouched = mutableSetOf<String>()

        // Add-only keeps existing (possibly hand-edited) files.
        fun put(path: String, content: () -> String) {
            if (addOnly && Files.exists(root.resolve(path))) untouched.add(path) else writes[path] = content()
        }
        put("bruno.json") { brunoJson(collectionName) }
        val detected = endpoints.mapNotNull { it.localBaseUrl }.distinct().singleOrNull()
        // Only the plugin's own default is replaced by what the project says.
        fun baseUrlOf(configured: String) =
            if (configured == DEFAULT_BASE_URL && detected != null) detected else configured
        val defaultBaseUrl = baseUrlOf(settings.resolvedDefaultBaseUrl())
        put("collection.bru") { collectionFileContent(settings, defaultBaseUrl) }

        // Environments are merged in both modes: they hold the values the user typed.
        val environments = settings.environments.associateBy { "environments/${slug(it.name)}.bru" }
        environments.forEach { (path, environment) ->
            val file = root.resolve(path)
            val existing = if (Files.exists(file)) file.readText() else null
            writes[path] = environmentContent(
                existing, baseUrlOf(environment.baseUrl), credentialKeys(settings.authMode),
                endpoints.flatMap { it.variables }.distinct()
            )
        }

        val paths = requestPaths(endpoints, allEndpoints, folderStrategy)
        val lastSeq = mutableMapOf<String, Int>()
        endpoints.sortedWith(ENDPOINT_ORDER).forEachIndexed { index, endpoint ->
            val path = paths.getValue(endpoint.key())
            put(path) {
                val folder = path.substringBeforeLast('/')
                val seq = if (addOnly) {
                    (lastSeq.getOrPut(folder) { highestSeq(root.resolve(folder)) } + 1)
                        .also { lastSeq[folder] = it }
                } else {
                    index + 1
                }
                requestContent(endpoint, seq, settings, defaultBaseUrl)
            }
        }

        val previous = recordedFiles(root)
        val expected = environments.keys + paths.filterKeys { key -> endpoints.any { it.key() == key } }.values
        return Plan(
            root = root,
            writes = writes,
            untouched = untouched + if (addOnly) existingBruFiles(root) - writes.keys else emptySet(),
            removals = if (addOnly) emptyList() else previous - expected.toSet(),
            record = if (addOnly) {
                (previous + writes.keys.filter { it.endsWith(".bru") && '/' in it && !Files.exists(root.resolve(it)) })
                    .distinct()
            } else {
                expected.distinct()
            }
        )
    }

    // The record lives in the project, so it is untrusted: only plain .bru paths inside
    // requests/ or environments/ are ever considered for deletion.
    private fun recordedFiles(root: Path): List<String> {
        val record = root.resolve(RECORD_FILE)
        if (!Files.isRegularFile(record, LinkOption.NOFOLLOW_LINKS)) return emptyList()
        return record.readText().lines().filter { line ->
            (line.startsWith("requests/") || line.startsWith("environments/")) &&
                line.endsWith(".bru") && '\\' !in line && ".." !in line.split('/') &&
                Files.isRegularFile(root.resolve(line), LinkOption.NOFOLLOW_LINKS)
        }
    }

    private fun existingBruFiles(root: Path): Set<String> = listOf("requests", "environments")
        .map { root.resolve(it) }
        .filter { Files.isDirectory(it) }
        .flatMap { dir ->
            Files.walk(dir).use { stream ->
                stream.filter { Files.isRegularFile(it) && it.fileName.toString().endsWith(".bru") }.toList()
            }
        }
        .map { root.relativize(it).joinToString("/") }
        .toSet()

    private fun highestSeq(folder: Path): Int {
        if (!Files.isDirectory(folder)) return 0
        return Files.list(folder).use { files ->
            files.filter { Files.isRegularFile(it) && it.fileName.toString().endsWith(".bru") }.toList()
        }.maxOfOrNull { SEQ_LINE.find(it.readText())?.groupValues?.get(1)?.toIntOrNull() ?: 0 } ?: 0
    }

    private fun requireNoSymlink(root: Path, relative: String) {
        var path = root
        check(!Files.isSymbolicLink(path)) { "Refusing to write through the symbolic link $path" }
        relative.split('/').forEach { part ->
            path = path.resolve(part)
            check(!Files.isSymbolicLink(path)) { "Refusing to write through the symbolic link $path" }
        }
    }

    // An interrupted write must not leave an environment, and its credentials, truncated.
    private fun replace(file: Path, content: String) {
        val temporary = Files.createTempFile(file.parent, ".bruno-", ".tmp")
        try {
            temporary.writeText(content)
            // createTempFile is owner-only; keep the permissions the file had, or the usual ones.
            if ("posix" in file.fileSystem.supportedFileAttributeViews()) {
                val permissions = if (Files.exists(file)) Files.getPosixFilePermissions(file)
                else PosixFilePermissions.fromString("rw-r--r--")
                Files.setPosixFilePermissions(temporary, permissions)
            }
            Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
        } finally {
            Files.deleteIfExists(temporary)
        }
    }

    private fun delete(root: Path, relative: String) {
        val file = root.resolve(relative)
        Files.deleteIfExists(file)
        var folder = file.parent
        while (folder != root.resolve("requests") && folder != root.resolve("environments") &&
            Files.list(folder).use { !it.findAny().isPresent }
        ) {
            Files.delete(folder)
            folder = folder.parent
        }
    }

    private fun resolveCollectionName(projectRoot: Path, settings: BrunoGeneratorState): String {
        val baseName = settings.collectionName.ifBlank {
            projectRoot.fileName?.toString().orEmpty().ifBlank { "collection" }
        }
        return composeCollectionName(baseName, settings.collectionNamePrefix, settings.collectionNameSuffix)
    }

    private fun brunoJson(collectionName: String): String {
        return """
            {
              "version": "1",
              "name": "${jsonEscape(collectionName)}",
              "type": "collection"
            }
        """.trimIndent() + "\n"
    }

    private fun collectionFileContent(settings: BrunoGeneratorState, baseUrl: String): String {
        val vars = """
            vars:pre-request {
              baseUrl: ${bruLine(baseUrl)}
            }
        """.trimIndent() + "\n"
        val auth = authBlock(settings.authMode)
        val withAuth = if (auth.isEmpty()) vars else vars + "\n" + auth
        return withAuth + "\n" + ExampleValues.DATE_SCRIPT
    }

    private fun authBlock(mode: AuthMode): String = when (mode) {
        AuthMode.NONE -> ""
        AuthMode.BEARER -> """
            auth {
              mode: bearer
            }
            auth:bearer {
              token: {{token}}
            }
        """.trimIndent() + "\n"
        AuthMode.BASIC -> """
            auth {
              mode: basic
            }
            auth:basic {
              username: {{username}}
              password: {{password}}
            }
        """.trimIndent() + "\n"
        AuthMode.API_KEY -> """
            auth {
              mode: apikey
            }
            auth:apikey {
              key: X-API-Key
              value: {{apiKey}}
              placement: header
            }
        """.trimIndent() + "\n"
    }

    private fun credentialKeys(mode: AuthMode): List<String> = when (mode) {
        AuthMode.NONE -> emptyList()
        AuthMode.BEARER -> listOf("token")
        AuthMode.BASIC -> listOf("username", "password")
        AuthMode.API_KEY -> listOf("apiKey")
    }

    private fun requestContent(endpoint: Endpoint, seq: Int, settings: BrunoGeneratorState, baseUrl: String): String {
        val authMode = settings.authMode
        val verbLower = endpoint.httpMethod.lowercase()
        val name = bruLine(endpoint.summary ?: "${endpoint.httpMethod} ${endpoint.path}")
        // A base URL that already ends with the context path must not receive it twice.
        val prefix = endpoint.basePath.takeUnless { baseUrl.trimEnd('/').endsWith(it) }.orEmpty()
        val declared = endpoint.pathVariables.associateBy { it.name }
        val urlPath = bruLine(prefix + toBrunoUrlPath(endpoint.path) { name ->
            declared[name]?.let(::paramValue) ?: fakeValue(name, "String")
        }).replace(" ", "%20")
        // Every `:name` of the URL needs a value, declared in the code or not, and can't be optional.
        val pathParams = PATH_PARAM.findAll(urlPath).map { it.groupValues[1] }.distinct().map { name ->
            declared[name]?.copy(required = true) ?: RequestParameter(name, ParamKind.PATH, "String", required = true)
        }.toList()
        val queryString = buildQueryString(endpoint.queryParams)

        val content = buildString {
            appendLine("meta {")
            appendLine("  name: $name")
            appendLine("  type: http")
            appendLine("  seq: $seq")
            appendLine("}")
            appendLine()

            appendLine("$verbLower {")
            appendLine("  url: {{baseUrl}}$urlPath$queryString")
            when (endpoint.bodyKind) {
                BodyKind.JSON -> appendLine("  body: json")
                BodyKind.MULTIPART -> appendLine("  body: multipart-form")
                BodyKind.NONE -> {}
            }
            appendLine("  auth: ${if (authMode == AuthMode.NONE) "none" else "inherit"}")
            appendLine("}")

            if (pathParams.isNotEmpty()) {
                appendLine()
                appendLine("params:path {")
                pathParams.forEach { appendLine("  ${paramLine(it)}") }
                appendLine("}")
            }

            if (endpoint.queryParams.isNotEmpty()) {
                appendLine()
                appendLine("params:query {")
                endpoint.queryParams.forEach { appendLine("  ${paramLine(it)}") }
                appendLine("}")
            }

            appendLine()
            appendLine("headers {")
            appendLine("  Accept: application/json")
            if (endpoint.bodyKind == BodyKind.JSON) {
                appendLine("  Content-Type: application/json")
            }
            endpoint.headerParams.forEach { appendLine("  ${paramLine(it)}") }
            if (endpoint.cookieParams.isNotEmpty()) {
                appendLine("  ${cookieHeaderLine(endpoint.cookieParams)}")
            }
            appendLine("}")

            when (endpoint.bodyKind) {
                BodyKind.JSON -> {
                    appendLine()
                    appendLine("body:json {")
                    appendLine(jsonBody(endpoint))
                    appendLine("}")
                }
                BodyKind.MULTIPART -> {
                    appendLine()
                    appendLine("body:multipart-form {")
                    appendLine(multipartFormBlock(endpoint))
                    appendLine("}")
                }
                BodyKind.NONE -> {}
            }

            if (settings.generateAssertions) {
                val status = endpoint.successStatus ?: if (endpoint.httpMethod == "POST") 201 else 200
                appendLine()
                appendLine("assert {")
                appendLine("  res.status: eq $status")
                appendLine("}")
            }

            val docLines = buildList {
                endpoint.description?.let { add(bruLine(it)) }
                (endpoint.pathVariables + endpoint.queryParams + endpoint.headerParams + endpoint.cookieParams)
                    .forEach { param ->
                        param.description?.let { add(bruLine("param '${param.name}': $it")) }
                    }
                endpoint.requestBodyFields.flattenWithPath().forEach { (path, field) ->
                    field.description?.let { add(bruLine("field '$path': $it")) }
                }
                endpoint.requestBodyFields.flattenWithPath().forEach { (path, field) ->
                    field.constraints.pattern?.let { add(bruLine("field '$path' must match pattern: $it")) }
                }
            }
            if (docLines.isNotEmpty()) {
                appendLine()
                appendLine("docs {")
                docLines.forEach { appendLine("  $it") }
                appendLine("}")
            }
        }
        return content + "\n"
    }

    private fun paramValue(param: RequestParameter): String {
        param.defaultValue?.let { return it }
        param.example?.let { return it }
        val value = fakeValue(param.name, param.type)
        // `{{name}}` is a variable nobody defines; a word keeps the request runnable.
        return if (value == "{{${param.name}}}") "{{\$randomLoremWord}}" else value
    }

    private fun paramLine(param: RequestParameter): String {
        val key = if (param.required) bruKey(param.name) else "~${bruKey(param.name)}"
        return "$key: ${bruLine(paramValue(param))}"
    }

    private fun cookieHeaderLine(cookies: List<RequestParameter>): String {
        val pairs = cookies.joinToString("; ") { "${it.name}=${paramValue(it).replace(";", "%3B")}" }
        return "Cookie: ${bruLine(pairs)}"
    }

    private fun buildQueryString(queryParams: List<RequestParameter>): String {
        val enabled = queryParams.filter { it.required }
        if (enabled.isEmpty()) return ""
        return "?" + enabled.joinToString("&") { "${urlValue(it.name)}=${urlValue(paramValue(it))}" }
    }

    /**
     * Spring pattern to Bruno URL. A whole segment `{id}` becomes the path param `:id`;
     * Bruno only reads params that fill a segment, so `f-{id}.csv` gets the value inline.
     */
    internal fun toBrunoUrlPath(path: String, valueOf: (String) -> String = { it }): String =
        path.replace(PATH_VARIABLE, "{$1}").split('/').joinToString("/") { segment ->
            val whole = WHOLE_SEGMENT.matchEntire(segment)
            when {
                whole != null -> ":${whole.groupValues[1]}"
                segment == "*" || segment == "**" -> "example"
                else -> segment.replace(INLINE_VARIABLE) { valueOf(it.groupValues[1]) }
            }
        }

    private fun jsonBody(endpoint: Endpoint): String {
        endpoint.rootBody?.let { return "  " + renderFieldValue(it, level = 2) }
        val fields = endpoint.requestBodyFields.filter { it.name.isNotBlank() }
        if (fields.isEmpty()) return "  {}"
        return "  " + renderObject(fields, level = 2)
    }

    // level = indent depth (2-space units) of this object's own entries; its braces sit at level-1,
    // with the opening brace emitted without a leading indent since callers place it right after "key": .
    private fun renderObject(fields: List<RequestBodyField>, level: Int): String {
        val closeIndent = "  ".repeat(level - 1)
        val entryIndent = "  ".repeat(level)
        val entries = fields.joinToString(",\n") { field ->
            "$entryIndent\"${jsonEscape(field.name)}\": ${renderFieldValue(field, level + 1)}"
        }
        return "{\n$entries\n$closeIndent}"
    }

    private fun renderFieldValue(field: RequestBodyField, level: Int): String {
        return when {
            field.isCollection -> renderArrayValue(field, level)
            field.nestedFields.isNotEmpty() -> renderObject(field.nestedFields, level)
            simpleType(field.type) in MAP_TYPES -> "{}"
            else -> renderScalarValue(field)
        }
    }

    // level = indent depth of the array's single representative element; the brackets sit at level-1.
    private fun renderArrayValue(field: RequestBodyField, level: Int): String {
        val closeIndent = "  ".repeat(level - 1)
        val elementIndent = "  ".repeat(level)
        val element = if (field.nestedFields.isNotEmpty()) {
            renderObject(field.nestedFields, level + 1)
        } else {
            val single = field.copy(type = field.elementType ?: field.type, isCollection = false)
            renderFieldValue(single, level + 1)
        }
        return "[\n$elementIndent$element\n$closeIndent]"
    }

    private fun renderScalarValue(field: RequestBodyField): String {
        // Precedence: an explicit @Schema(example) wins over constraint-derived and
        // name/type heuristic values.
        val value = field.example ?: dynamicFakeForField(field)
        val type = simpleType(field.type)
        val bare = !field.isEnum && (type in NUMERIC_TYPES || type == "boolean" || type == "bool") &&
            (value.startsWith("{{") || JSON_LITERAL.matches(value))
        return if (bare) value else "\"${jsonEscape(value)}\""
    }

    private fun List<RequestBodyField>.flattenWithPath(prefix: String = ""): List<Pair<String, RequestBodyField>> =
        flatMap { field ->
            val path = if (prefix.isBlank()) field.name else "$prefix.${field.name}"
            listOf(path to field) + field.nestedFields.flattenWithPath(path)
        }

    private fun multipartFormBlock(endpoint: Endpoint): String {
        if (endpoint.multipartParts.isEmpty()) return "  file: @file()"
        return endpoint.multipartParts.joinToString("\n") { part ->
            val key = if (part.required) bruKey(part.name) else "~${bruKey(part.name)}"
            val value = if (part.isFile) "@file()" else bruLine(fakeValue(part.name, part.type))
            "  $key: $value"
        }
    }

    /** `Optional<java.lang.Long>` -> `long`. */
    private fun simpleType(type: String): String = type.removePrefix("Optional<").substringBefore('<')
        .substringBefore('>').substringAfterLast('.').trim().lowercase()

    private fun dynamicFakeForField(field: RequestBodyField): String {
        if (field.isEnum && field.enumConstants.isNotEmpty()) {
            return field.enumConstants.first()
        }
        val constraints = field.constraints
        val type = simpleType(field.type)
        if (constraints.email) {
            return "{{\$randomEmail}}"
        }
        if (type in NUMERIC_TYPES && (constraints.min != null || constraints.max != null)) {
            val literal = boundedNumericLiteral(constraints.min, constraints.max)
            return if (type in DECIMAL_TYPES) "$literal.0" else literal.toString()
        }
        return ExampleValues.valueFor(field.name, field.type, constraints)
    }

    private fun boundedNumericLiteral(min: Long?, max: Long?): Long = when {
        min != null && max != null -> ((min.toBigInteger() + max.toBigInteger()) / 2.toBigInteger()).toLong()
        min != null -> min
        max != null -> max
        else -> 0L
    }

    internal fun fakeValue(name: String, type: String): String = ExampleValues.valueFor(name, type)

    internal fun slug(raw: String): String {
        return raw
            .replace(Regex("([a-z])([A-Z]+)"), "$1-$2")
            .lowercase()
            .replace(Regex("[^a-z0-9-]+"), "-")
            .trim('-')
            .ifBlank { "request" }
    }

    private fun Endpoint.key(): String = "$httpMethod $path"

    // The name comes from method+path. Different endpoints can still slug alike
    // (/a-b and /a/b), so every later one in a fixed order gets a hash suffix. All
    // scanned endpoints take part, so the choice does not depend on the selection.
    private fun requestPaths(
        endpoints: List<Endpoint>,
        allEndpoints: List<Endpoint>,
        strategy: FolderStrategy
    ): Map<String, String> {
        val taken = mutableSetOf<String>()
        return (allEndpoints + endpoints).distinctBy { it.key() }.sortedWith(ENDPOINT_ORDER).associate { endpoint ->
            val folder = requestFolder(Path.of("requests"), endpoint, strategy).joinToString("/")
            val name = slug(endpoint.key())
            var path = "$folder/$name.bru"
            if (path in taken) path = "$folder/$name-${Integer.toHexString(endpoint.key().hashCode())}.bru"
            taken.add(path)
            endpoint.key() to path
        }
    }

    private fun requestFolder(requestsDir: Path, endpoint: Endpoint, strategy: FolderStrategy): Path =
        when (strategy) {
            FolderStrategy.FLAT -> requestsDir
            FolderStrategy.BY_CONTROLLER -> controllerFolder(requestsDir, endpoint)
            FolderStrategy.BY_TAG -> {
                // slug() never returns blank (it yields "request"), so check the raw tag for usable characters.
                val tag = endpoint.tag.orEmpty()
                val tagHasSlugCharacters = tag.lowercase().any { it in 'a'..'z' || it in '0'..'9' }
                if (tagHasSlugCharacters) requestsDir.resolve(slug(tag)) else controllerFolder(requestsDir, endpoint)
            }
            FolderStrategy.BY_URL_PATH -> {
                val segments = endpoint.path.split('/')
                    .filter { it.isNotBlank() }
                    .map { slug(it) }
                segments.fold(requestsDir) { dir, segment -> dir.resolve(segment) }
            }
        }

    private fun controllerFolder(requestsDir: Path, endpoint: Endpoint): Path =
        requestsDir.resolve(slug(endpoint.controllerName).ifBlank { "root" })

    private companion object {
        val ENDPOINT_ORDER = compareBy<Endpoint> { it.path }.thenBy { it.httpMethod }
        val SEQ_LINE = Regex("(?m)^\\s*seq:\\s*(\\d+)")
        val JSON_LITERAL = Regex("-?\\d+(\\.\\d+)?([eE][+-]?\\d+)?|true|false|null")
        val DECIMAL_TYPES = setOf("double", "float", "bigdecimal")
        val NUMERIC_TYPES = DECIMAL_TYPES +
            setOf("int", "integer", "long", "short", "byte", "biginteger", "number", "atomicinteger", "atomiclong")
        val MAP_TYPES = setOf("map", "hashmap", "linkedhashmap", "treemap")
        const val DEFAULT_BASE_URL = "http://localhost:8080"
        // `{id}`, `{*rest}` and `{id:regex}` (the regex may carry braces), never `{{variable}}`.
        val PATH_VARIABLE = Regex("""(?<!\{)\{\*?([^{}/:*]+)(?::(?:[^{}]|\{[^{}]*})*)?}""")
        val WHOLE_SEGMENT = Regex("""\{([^{}]+)}""")
        val INLINE_VARIABLE = Regex("""(?<!\{)\{([^{}]+)}""")
        val PATH_PARAM = Regex("""(?<=/):([^/?]+)""")
    }
}

internal fun composeCollectionName(baseName: String, prefix: String, suffix: String): String =
    "${prefix.trim()}$baseName${suffix.trim()}"
