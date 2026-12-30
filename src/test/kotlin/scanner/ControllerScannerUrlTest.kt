package scanner

import com.codeteam.model.BodyKind
import com.codeteam.model.Endpoint
import com.codeteam.scanner.ControllerScanner
import com.codeteam.settings.BrunoGeneratorState
import com.codeteam.writer.BrunoWriter
import com.intellij.openapi.application.PathManager
import com.intellij.openapi.projectRoots.impl.JavaAwareProjectJdkTableImpl
import com.intellij.openapi.roots.ModuleRootModificationUtil
import com.intellij.testFramework.PsiTestUtil
import com.intellij.testFramework.fixtures.BasePlatformTestCase
import jakarta.validation.constraints.NotNull
import org.springframework.web.bind.annotation.RestController
import org.springframework.web.multipart.MultipartFile
import java.nio.file.Files

class ControllerScannerUrlTest : BasePlatformTestCase() {

    @Suppress("DEPRECATION")
    override fun setUp() {
        super.setUp()
        // Same fixture setup as ControllerScannerTest (see the comment there).
        val jdkHome = JavaAwareProjectJdkTableImpl.getInstanceEx().internalJdk.homePath
        ModuleRootModificationUtil.addModuleLibrary(module, "java.base", listOf("jrt://$jdkHome!/java.base"), emptyList())
        listOf(RestController::class.java, NotNull::class.java, MultipartFile::class.java)
            .forEach { PsiTestUtil.addLibrary(module, PathManager.getJarPathForClass(it)!!) }
    }

    private fun file(name: String, text: String) = myFixture.addFileToProject(name, text.trimIndent())

    private fun controller(members: String, classMapping: String = "") = file(
        "C.java",
        """
        import org.springframework.web.bind.annotation.*;
        import org.springframework.web.multipart.MultipartFile;
        import java.util.*;

        @RestController
        $classMapping
        public class C {
            $members
        }
        """
    )

    private fun scan(): List<Endpoint> = ControllerScanner().scan(project)

    private fun request(endpoint: Endpoint, settings: BrunoGeneratorState = BrunoGeneratorState()): String {
        val root = Files.createTempDirectory("bruno-url")
        val out = BrunoWriter().writeCollection(root, listOf(endpoint), settings)
        return Files.walk(out.resolve("requests")).use { files ->
            Files.readString(files.filter { it.toString().endsWith(".bru") }.findFirst().get())
        }
    }

    private fun url(endpoint: Endpoint) = Regex("url: (.*)").find(request(endpoint))!!.groupValues[1]

    fun `test placeholders resolve from properties and yaml, with defaults and nesting`() {
        file("application.properties", "api.prefix=/api/${'$'}{api.version}\n")
        file("application.yml", "api:\n  version: v2\n  users-path: users\n")
        controller(
            """@GetMapping("/${'$'}{api.users-path}/${'$'}{missing:all}") public void a() {}""",
            """@RequestMapping("${'$'}{api.prefix}")"""
        )

        assertEquals("{{baseUrl}}/api/v2/users/all", url(scan().single()))
    }

    fun `test unresolved placeholder becomes a variable declared in every environment`() {
        controller("""@GetMapping("/${'$'}{tenant.path}/x") public void a() {}""")

        val endpoint = scan().single()
        val out = BrunoWriter().writeCollection(Files.createTempDirectory("v"), listOf(endpoint), BrunoGeneratorState())

        assertEquals("{{baseUrl}}/{{tenant.path}}/x", url(endpoint))
        assertTrue(Files.readString(out.resolve("environments/dev.bru")).contains("tenant.path:"))
    }

    fun `test context path and servlet path prefix the url but not the file name`() {
        file("application.yml", "server:\n  servlet:\n    context-path: /shop/\nspring:\n  mvc:\n    servlet:\n      path: /rest\n")
        controller("""@GetMapping("/a") public void a() {}""")

        val endpoint = scan().single()

        assertEquals("/a", endpoint.path)
        assertEquals("{{baseUrl}}/shop/rest/a", url(endpoint))
    }

    fun `test context path already in the base url is not repeated`() {
        file("application.properties", "server.servlet.context-path=/shop")
        controller("""@GetMapping("/a") public void a() {}""")
        val settings = BrunoGeneratorState().apply { environments[0].baseUrl = "http://localhost:8080/shop" }

        assertTrue(request(scan().single(), settings).contains("url: {{baseUrl}}/a\n"))
    }

    fun `test server port and ssl replace only the untouched default base url`() {
        file("application.properties", "server.port=${'$'}{PORT:8443}\nserver.ssl.enabled=true")
        controller("""@GetMapping("/a") public void a() {}""")
        val endpoint = scan().single()
        val root = Files.createTempDirectory("p")

        val env = BrunoWriter().writeCollection(root, listOf(endpoint), BrunoGeneratorState()).resolve("environments/dev.bru")
        assertTrue(Files.readString(env).contains("baseUrl: https://localhost:8443"))

        val custom = BrunoGeneratorState().apply { environments[0].baseUrl = "http://api.example.com" }
        BrunoWriter().writeCollection(root, listOf(endpoint), custom)
        assertTrue(Files.readString(env).contains("baseUrl: http://api.example.com"))
    }

    fun `test active profile overrides the base configuration`() {
        file("application.properties", "spring.profiles.active=local\napi.base=/a")
        file("application-local.properties", "api.base=/b")
        file("application-prod.properties", "api.base=/c")
        controller("""@GetMapping("${'$'}{api.base}") public void a() {}""")

        assertEquals("{{baseUrl}}/b", url(scan().single()))
    }

    fun `test constants and concatenation resolve to their value`() {
        file("Paths.java", """public interface Paths { String ROOT = "/api"; String ID = "id"; }""")
        controller(
            """@GetMapping(Paths.ROOT + "/x/{id}") public void a(@PathVariable(Paths.ID) Long key) {}"""
        )

        val endpoint = scan().single()

        assertEquals("/api/x/{id}", endpoint.path)
        assertTrue(request(endpoint).contains("params:path {\n  id: "))
    }

    fun `test regex, catch-all, partial segment and undeclared variables make a usable url`() {
        controller(
            """
            @GetMapping("/{tenant}/{code:\\d{4}}/f-{name}.csv/{*rest}")
            public void a(@PathVariable(required = false) String code, @PathVariable(defaultValue = "x") String name) {}
            """
        )

        val text = request(scan().single())

        assertTrue(text, Regex("url: \\{\\{baseUrl}}/:tenant/:code/f-[^{}]*(\\{\\{[^}]+}})?\\.csv/:rest\n").containsMatchIn(text))
        assertTrue(text, text.contains("  tenant: ") && text.contains("  code: ") && text.contains("  rest: "))
        assertFalse(text, text.contains("~code"))
    }

    fun `test trailing slash of a mapping is kept`() {
        controller("""@GetMapping("/") public void a() {}""", """@RequestMapping("/users")""")

        assertEquals("{{baseUrl}}/users/", url(scan().single()))
    }

    fun `test enum parameters and unknown types never leave undefined variables`() {
        file("S.java", "public enum S { OPEN, DONE }")
        controller("""@GetMapping("/a") public void a(@RequestParam S status, @RequestParam java.net.URI from) {}""")

        val line = url(scan().single())

        assertTrue(line, line.contains("status=OPEN"))
        assertFalse(line, line.contains("{{from}}"))
    }

    fun `test params attribute and map request param`() {
        controller(
            """@GetMapping(value = "/a", params = "type=full") public void a(@RequestParam Map<String, String> all) {}"""
        )

        assertEquals("{{baseUrl}}/a?type=full", url(scan().single()))
    }

    fun `test mappings declared on an interface and a base class are read with real types`() {
        file("Dto.java", "public class Dto { public String name; }")
        file(
            "Api.java",
            """
            import org.springframework.web.bind.annotation.*;

            @RequestMapping("/things")
            public interface Api {
                @GetMapping("/{id}") Object find(@PathVariable("id") Long id);
            }
            """
        )
        file(
            "Base.java",
            """
            import org.springframework.web.bind.annotation.*;

            public abstract class Base<T> {
                @PostMapping public T create(@RequestBody T body) { return body; }
            }
            """
        )
        file(
            "C.java",
            """
            import org.springframework.web.bind.annotation.*;

            @RestController
            public class C extends Base<Dto> implements Api {
                public Object find(Long id) { return null; }
            }
            """
        )

        val endpoints = scan()

        assertEquals(listOf("POST /things", "GET /things/{id}"), endpoints.map { "${it.httpMethod} ${it.path}" })
        assertEquals(listOf("name"), endpoints[0].requestBodyFields.map { it.name })
        assertEquals(listOf("id"), endpoints[1].pathVariables.map { it.name })
    }

    fun `test a multipart file request param is only a part`() {
        controller("""@PostMapping("/u") public void a(@RequestParam("doc") MultipartFile file) {}""")

        val endpoint = scan().single()

        assertEquals(listOf("doc"), endpoint.multipartParts.map { it.name })
        assertTrue(endpoint.queryParams.isEmpty())
    }

    fun `test list, scalar and map bodies keep their shape`() {
        file("Dto.java", "public class Dto { public String name; public transient String cache; }")
        controller(
            """
            @PostMapping("/list") public void a(@RequestBody List<Dto> items) {}
            @PostMapping("/numbers") public void b(@RequestBody long[] ids) {}
            @PostMapping("/text") public void c(@RequestBody String note) {}
            @PostMapping("/map") public void d(@RequestBody Map<String, Integer> m) {}
            @PostMapping("/none") public void e() {}
            """
        )

        val byPath = scan().associateBy { it.path }
        fun body(path: String) = request(byPath.getValue(path)).substringAfter("body:json {\n").substringBefore("\n}\n")

        assertEquals("  [\n    {\n      \"name\": \"{{\$randomFullName}}\"\n    }\n  ]", body("/list"))
        assertEquals("  [\n    {{\$randomInt}}\n  ]", body("/numbers"))
        assertEquals("  \"{{\$randomLoremWord}}\"", body("/text"))
        assertEquals("  {}", body("/map"))
        assertEquals(BodyKind.NONE, byPath.getValue("/none").bodyKind)
    }

    fun `test get body uses dynamic values and constraints accept suffixed and constant limits`() {
        file("L.java", "public class L { public static final long MAX = 20L; }")
        file(
            "Dto.java",
            """
            import jakarta.validation.constraints.*;

            public class Dto {
                @Min(10L) @Max(L.MAX) public long quantity;
                @Past public java.time.LocalDateTime seenAt;
            }
            """
        )
        controller("""@GetMapping("/a") public void a(@RequestBody Dto dto) {}""")

        val text = request(scan().single())

        assertTrue(text, text.contains("\"quantity\": 15"))
        assertTrue(text, text.contains("\"seenAt\": \"{{randomPastDateTime}}\""))
    }
}
