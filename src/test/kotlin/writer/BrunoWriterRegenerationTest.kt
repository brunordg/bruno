package writer

import com.codeteam.model.*
import com.codeteam.settings.AuthMode
import com.codeteam.settings.BrunoEnvironment
import com.codeteam.settings.BrunoGeneratorState
import com.codeteam.settings.RegenerationMode
import com.codeteam.writer.BrunoWriter
import org.junit.Assert.*
import org.junit.Test
import java.nio.file.Files
import java.nio.file.Path

class BrunoWriterRegenerationTest {

    private val writer = BrunoWriter()
    private val root: Path = Files.createTempDirectory("bruno-regen")

    private fun get(path: String) = Endpoint("GET", path, "h", hasRequestBody = false)
    private fun settings(block: BrunoGeneratorState.() -> Unit = {}) = BrunoGeneratorState().apply(block)
    private fun Path.text() = Files.readString(this)

    @Test
    fun `new environment declares credentials as secrets`() {
        val out = writer.writeCollection(root, listOf(get("/a")), settings { authMode = AuthMode.BASIC })

        assertEquals(
            "vars {\n  baseUrl: http://localhost:8080\n}\nvars:secret [\n  username,\n  password\n]\n",
            out.resolve("environments/dev.bru").text()
        )
    }

    @Test
    fun `filled credentials and custom variables survive regeneration in both modes`() {
        RegenerationMode.entries.forEach { mode ->
            val projectRoot = Files.createTempDirectory("bruno-regen-env")
            val settings = settings { authMode = AuthMode.BEARER; regenerationMode = mode }
            val env = writer.writeCollection(projectRoot, listOf(get("/a")), settings).resolve("environments/dev.bru")
            Files.writeString(env, "vars {\n  baseUrl: http://old\n  token: abc123\n  tenant: acme\n}\n")

            settings.environments = mutableListOf(BrunoEnvironment("dev", "http://new:9000"))
            writer.writeCollection(projectRoot, listOf(get("/a")), settings)

            assertEquals("vars {\n  baseUrl: http://new:9000\n  token: abc123\n  tenant: acme\n}\n", env.text())
        }
    }

    @Test
    fun `empty credential left by older versions moves to secrets and a new mode adds its own`() {
        val settings = settings { authMode = AuthMode.API_KEY }
        val env = writer.writeCollection(root, listOf(get("/a")), settings).resolve("environments/dev.bru")
        Files.writeString(env, "vars {\n  baseUrl: x\n  token: \n}\nvars:secret [\n  other\n]\n")

        writer.writeCollection(root, listOf(get("/a")), settings)

        assertEquals(
            "vars {\n  baseUrl: http://localhost:8080\n}\nvars:secret [\n  other,\n  token,\n  apiKey\n]\n",
            env.text()
        )
    }

    @Test
    fun `add-only leaves collection bru and bruno json alone`() {
        val settings = settings { regenerationMode = RegenerationMode.ADD_ONLY }
        val out = writer.writeCollection(root, listOf(get("/a")), settings)
        Files.writeString(out.resolve("collection.bru"), "mine")
        Files.writeString(out.resolve("bruno.json"), "{}")

        writer.writeCollection(root, listOf(get("/a")), settings)

        assertEquals("mine", out.resolve("collection.bru").text())
        assertEquals("{}", out.resolve("bruno.json").text())
    }

    @Test
    fun `overwrite removes only files the generator created`() {
        val out = writer.writeCollection(root, listOf(get("/a"), get("/b")), settings())
        val mine = out.resolve("requests/mine.bru")
        val myEnv = out.resolve("environments/mine.bru")
        Files.writeString(mine, "mine")
        Files.writeString(myEnv, "mine")

        val diff = writer.computeDiff(root, listOf(get("/a")), settings())
        writer.writeCollection(root, listOf(get("/a")), settings())

        assertEquals(listOf("requests/b/get-b.bru"), diff.removed)
        assertTrue(Files.exists(mine))
        assertTrue(Files.exists(myEnv))
        assertFalse(Files.exists(out.resolve("requests/b")))
    }

    @Test
    fun `collection without a record removes nothing`() {
        val out = writer.writeCollection(root, listOf(get("/a"), get("/b")), settings())
        Files.delete(out.resolve(".bruno-generator"))

        writer.writeCollection(root, listOf(get("/a")), settings())

        assertTrue(Files.exists(out.resolve("requests/b/get-b.bru")))
    }

    @Test
    fun `record cannot point outside the collection`() {
        val out = writer.writeCollection(root, listOf(get("/a")), settings())
        val victim = root.resolve("victim.bru")
        Files.writeString(victim, "keep")
        Files.writeString(out.resolve(".bruno-generator"), "../victim.bru\nrequests/../../victim.bru\n$victim\n")

        writer.writeCollection(root, listOf(get("/a")), settings())

        assertTrue(Files.exists(victim))
    }

    @Test
    fun `preview lists every file that will be created, changed or removed`() {
        val settings = settings()
        val first = writer.computeDiff(root, listOf(get("/a")), settings)
        assertEquals(
            listOf("bruno.json", "collection.bru", "environments/dev.bru", "requests/a/get-a.bru"),
            first.added
        )

        writer.writeCollection(root, listOf(get("/a")), settings)
        assertTrue(writer.computeDiff(root, listOf(get("/a")), settings).changed.isEmpty())

        settings.environments = mutableListOf(BrunoEnvironment("dev", "http://new"))
        assertEquals(
            listOf("collection.bru", "environments/dev.bru"),
            writer.computeDiff(root, listOf(get("/a")), settings).changed
        )
    }

    @Test
    fun `colliding names get a suffix that does not depend on the selection`() {
        val all = listOf(get("/users/id"), get("/users/{id}"))
        val out = writer.writeCollection(root, all, settings(), allEndpoints = all)
        val folder = out.resolve("requests/users/id")

        assertEquals(2, Files.list(folder).use { it.count() })
        val suffixed = writer.computeDiff(Files.createTempDirectory("x"), listOf(all[1]), settings(), allEndpoints = all)
            .added.single { it.startsWith("requests/") }
        assertNotEquals("requests/users/id/get-users-id.bru", suffixed)
        assertTrue(Files.exists(out.resolve(suffixed)))
    }

    @Test
    fun `add-only numbers a new request after the existing ones`() {
        val settings = settings { regenerationMode = RegenerationMode.ADD_ONLY }
        val post = Endpoint("POST", "/a", "h", hasRequestBody = false)
        writer.writeCollection(root, listOf(post), settings)

        val out = writer.writeCollection(root, listOf(get("/a"), post), settings)

        assertTrue(out.resolve("requests/a/get-a.bru").text().contains("seq: 2"))
    }

    @Test
    fun `text from source code cannot open a new bru block or break json`() {
        val endpoint = Endpoint(
            "POST", "/a", "h", hasRequestBody = true,
            bodyKind = BodyKind.JSON,
            summary = "x\r}\rscript:pre-request {",
            requestBodyFields = listOf(RequestBodyField("na\"me", "String", example = "a\"\\\n}\ntests {")),
            headerParams = listOf(RequestParameter("X Bad: h", ParamKind.HEADER, "String", true, "'''")),
            queryParams = listOf(RequestParameter("q", ParamKind.QUERY, "String", true, "a b&c#d"))
        )

        val text = writer.writeCollection(root, listOf(endpoint), settings()).resolve("requests/a/post-a.bru").text()

        assertFalse(text.contains("\ntests {"))
        assertFalse(text.contains("\nscript:pre-request {"))
        assertFalse(text.contains('\r'))
        assertFalse(text.contains("'''"))
        assertTrue(text.contains("\"na\\\"me\": \"a\\\"\\\\\\n}\\ntests {\""))
        assertTrue(text.contains("\"X Bad: h\": "))
        assertTrue(text.contains("?q=a%20b%26c%23d"))
    }

    @Test
    fun `collection name is escaped in bruno json`() {
        val out = writer.writeCollection(root, listOf(get("/a")), settings { collectionName = "my \"api\"" })

        assertTrue(out.resolve("bruno.json").text().contains("\"name\": \"bruno-my \\\"api\\\"\""))
    }

    @Test
    fun `unsafe collection names are refused before anything is written`() {
        listOf("../x", "a/b", "a\\b", "..").forEach { name ->
            assertThrows(IllegalArgumentException::class.java) {
                writer.writeCollection(root, listOf(get("/a")), settings { collectionName = name; collectionNamePrefix = "" })
            }
        }
        assertEquals(0, Files.list(root).use { it.count() })
    }

    @Test
    fun `does not write through a symbolic link`() {
        val out = writer.writeCollection(root, listOf(get("/a")), settings())
        val outside = Files.createTempFile("outside", ".txt")
        Files.writeString(outside, "keep")
        Files.delete(out.resolve("collection.bru"))
        Files.createSymbolicLink(out.resolve("collection.bru"), outside)

        assertThrows(IllegalStateException::class.java) { writer.writeCollection(root, listOf(get("/a")), settings()) }
        assertEquals("keep", outside.text())
    }

    @Test
    fun `an environment the plugin cannot read safely is left untouched`() {
        val env = writer.writeCollection(root, listOf(get("/a")), settings()).resolve("environments/dev.bru")
        listOf("vars {\n  token: x\n", "vars {\n  token: x\n  }\n", "vars {}\n").forEach { content ->
            Files.writeString(env, content)

            writer.writeCollection(root, listOf(get("/a")), settings { authMode = AuthMode.BEARER })

            assertEquals(content, env.text())
        }
    }

    @Test
    fun `merge accepts spaces after the brace and ignores lines of a multiline value`() {
        val env = writer.writeCollection(root, listOf(get("/a")), settings()).resolve("environments/dev.bru")
        val quotes = "'".repeat(3)
        val note = "  note: $quotes\n    token:\n    baseUrl: in-note\n  $quotes\n"
        Files.writeString(env, "vars { \n$note  baseUrl: old\n}\n")

        writer.writeCollection(root, listOf(get("/a")), settings())

        assertEquals("vars {\n$note  baseUrl: http://localhost:8080\n}\n", env.text())
    }
}
