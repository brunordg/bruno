package scanner

import com.codeteam.model.BodyKind
import com.codeteam.model.RequestParameter
import com.codeteam.scanner.ControllerScanner
import com.fasterxml.jackson.annotation.JsonProperty
import io.swagger.v3.oas.annotations.Operation
import com.intellij.openapi.application.PathManager
import com.intellij.openapi.projectRoots.impl.JavaAwareProjectJdkTableImpl
import com.intellij.openapi.roots.ModuleRootModificationUtil
import com.intellij.testFramework.PsiTestUtil
import com.intellij.testFramework.fixtures.BasePlatformTestCase
import jakarta.validation.constraints.NotNull
import org.springframework.web.bind.annotation.RestController
import org.springframework.web.multipart.MultipartFile

class ControllerScannerTest : BasePlatformTestCase() {

    @Suppress("DEPRECATION")
    override fun setUp() {
        super.setUp()
        // Scoped to just the java.base module (not a full SDK): the platform's
        // internal JDK also exposes jdk.javadoc's bundled doclet resources, whose
        // JS indexing crashes in this sandboxed test environment.
        val jdkHome = JavaAwareProjectJdkTableImpl.getInstanceEx().internalJdk.homePath
        ModuleRootModificationUtil.addModuleLibrary(
            module,
            "java.base",
            listOf("jrt://$jdkHome!/java.base"),
            emptyList()
        )
        PsiTestUtil.addLibrary(module, PathManager.getJarPathForClass(RestController::class.java)!!)
        PsiTestUtil.addLibrary(module, PathManager.getJarPathForClass(NotNull::class.java)!!)
        PsiTestUtil.addLibrary(module, PathManager.getJarPathForClass(MultipartFile::class.java)!!)
        PsiTestUtil.addLibrary(module, PathManager.getJarPathForClass(JsonProperty::class.java)!!)
        PsiTestUtil.addLibrary(module, PathManager.getJarPathForClass(Operation::class.java)!!)
    }

    fun `test scans a rest controller for params, path variables, headers, cookies and a validated body`() {
        myFixture.addFileToProject(
            "WidgetController.java",
            """
            import org.springframework.web.bind.annotation.*;

            @RestController
            @RequestMapping("/api/widgets")
            public class WidgetController {

                @GetMapping("/{id}")
                public Object get(
                    @PathVariable Long id,
                    @RequestParam(required = false, defaultValue = "10") int limit,
                    @RequestHeader("X-Trace-Id") String traceId,
                    @CookieValue(value = "session", required = false) String session
                ) {
                    return null;
                }

                @PostMapping
                public Object create(@RequestBody CreateWidgetRequest body) {
                    return null;
                }
            }
            """.trimIndent()
        )
        myFixture.addFileToProject(
            "CreateWidgetRequest.java",
            """
            import jakarta.validation.constraints.*;

            public class CreateWidgetRequest {
                @NotBlank
                public String name;
                @Email
                public String contactEmail;
                @Min(1)
                @Max(100)
                public int quantity;
                public Status status;
            }
            """.trimIndent()
        )
        myFixture.addFileToProject(
            "Status.java",
            """
            public enum Status { ACTIVE, INACTIVE }
            """.trimIndent()
        )

        val endpoints = ControllerScanner().scan(project)

        assertEquals(2, endpoints.size)

        // Each scanned endpoint carries its declaring controller's simple name,
        // which the writer uses for the by-controller folder strategy.
        assertTrue(endpoints.all { it.controllerName == "WidgetController" })
        // The qualified name lets the selection dialog navigate to the handler.
        assertTrue(endpoints.all { it.controllerQualifiedName == "WidgetController" })

        val getEndpoint = endpoints.first { it.httpMethod == "GET" }
        assertEquals("/api/widgets/{id}", getEndpoint.path)

        assertEquals(1, getEndpoint.pathVariables.size)
        assertEquals("id", getEndpoint.pathVariables[0].name)
        assertTrue(getEndpoint.pathVariables[0].required)

        assertEquals(1, getEndpoint.queryParams.size)
        assertEquals("limit", getEndpoint.queryParams[0].name)
        assertFalse(getEndpoint.queryParams[0].required)
        assertEquals("10", getEndpoint.queryParams[0].defaultValue)

        assertEquals(1, getEndpoint.headerParams.size)
        assertEquals("X-Trace-Id", getEndpoint.headerParams[0].name)

        assertEquals(1, getEndpoint.cookieParams.size)
        assertEquals("session", getEndpoint.cookieParams[0].name)
        assertFalse(getEndpoint.cookieParams[0].required)

        val postEndpoint = endpoints.first { it.httpMethod == "POST" }
        assertEquals("/api/widgets", postEndpoint.path)
        assertEquals(4, postEndpoint.requestBodyFields.size)

        val contactEmailField = postEndpoint.requestBodyFields.first { it.name == "contactEmail" }
        assertTrue(contactEmailField.constraints.email)

        val quantityField = postEndpoint.requestBodyFields.first { it.name == "quantity" }
        assertEquals(1L, quantityField.constraints.min)
        assertEquals(100L, quantityField.constraints.max)

        val nameField = postEndpoint.requestBodyFields.first { it.name == "name" }
        assertTrue(nameField.constraints.required)

        val statusField = postEndpoint.requestBodyFields.first { it.name == "status" }
        assertTrue(statusField.isEnum)
        assertEquals(listOf("ACTIVE", "INACTIVE"), statusField.enumConstants)
    }

    fun `test extracts past, future and positive constraints from body fields`() {
        myFixture.addFileToProject(
            "EventController.java",
            """
            import org.springframework.web.bind.annotation.*;

            @RestController
            public class EventController {
                @PostMapping("/events")
                public Object create(@RequestBody CreateEventRequest request) {
                    return null;
                }
            }
            """.trimIndent()
        )
        myFixture.addFileToProject(
            "CreateEventRequest.java",
            """
            import jakarta.validation.constraints.*;
            import java.time.LocalDate;

            public class CreateEventRequest {
                @Past
                public LocalDate birthDate;
                @PastOrPresent
                public LocalDate signedOn;
                @Future
                public LocalDate startsOn;
                @FutureOrPresent
                public LocalDate endsOn;
                @Positive
                public int seats;
                public LocalDate plain;
            }
            """.trimIndent()
        )

        val fields = ControllerScanner().scan(project).single().requestBodyFields.associateBy { it.name }

        assertTrue(fields.getValue("birthDate").constraints.past)
        assertTrue(fields.getValue("signedOn").constraints.past)
        assertTrue(fields.getValue("startsOn").constraints.future)
        assertTrue(fields.getValue("endsOn").constraints.future)
        assertTrue(fields.getValue("seats").constraints.positive)
        assertEquals("LocalDate", fields.getValue("plain").type)
        with(fields.getValue("plain").constraints) {
            assertFalse(past)
            assertFalse(future)
            assertFalse(positive)
        }
    }

    fun `test extracts nested object fields and lists of objects and scalars from a request body`() {
        myFixture.addFileToProject(
            "OrderController.java",
            """
            import org.springframework.web.bind.annotation.*;

            @RestController
            @RequestMapping("/api/orders")
            public class OrderController {
                @PostMapping
                public Object create(@RequestBody CreateOrderRequest body) {
                    return null;
                }
            }
            """.trimIndent()
        )
        myFixture.addFileToProject(
            "CreateOrderRequest.java",
            """
            import java.util.List;

            public class CreateOrderRequest {
                public Address shippingAddress;
                public List<OrderItem> items;
                public List<String> tags;
            }
            """.trimIndent()
        )
        myFixture.addFileToProject(
            "Address.java",
            """
            public class Address {
                public String street;
                public String city;
            }
            """.trimIndent()
        )
        myFixture.addFileToProject(
            "OrderItem.java",
            """
            public class OrderItem {
                public String sku;
                public int qty;
            }
            """.trimIndent()
        )

        val endpoints = ControllerScanner().scan(project)
        val postEndpoint = endpoints.first { it.httpMethod == "POST" }

        val addressField = postEndpoint.requestBodyFields.first { it.name == "shippingAddress" }
        assertFalse(addressField.isCollection)
        assertEquals(setOf("street", "city"), addressField.nestedFields.map { it.name }.toSet())

        val itemsField = postEndpoint.requestBodyFields.first { it.name == "items" }
        assertTrue(itemsField.isCollection)
        assertEquals(setOf("sku", "qty"), itemsField.nestedFields.map { it.name }.toSet())

        val tagsField = postEndpoint.requestBodyFields.first { it.name == "tags" }
        assertTrue(tagsField.isCollection)
        assertTrue(tagsField.nestedFields.isEmpty())
    }

    fun `test stops recursing into a self-referencing request body field instead of overflowing`() {
        myFixture.addFileToProject(
            "NodeController.java",
            """
            import org.springframework.web.bind.annotation.*;

            @RestController
            @RequestMapping("/api/nodes")
            public class NodeController {
                @PostMapping
                public Object create(@RequestBody Node body) {
                    return null;
                }
            }
            """.trimIndent()
        )
        myFixture.addFileToProject(
            "Node.java",
            """
            public class Node {
                public String label;
                public Node parent;
            }
            """.trimIndent()
        )

        val endpoints = ControllerScanner().scan(project)
        val postEndpoint = endpoints.first { it.httpMethod == "POST" }

        val parentField = postEndpoint.requestBodyFields.first { it.name == "parent" }
        assertFalse(parentField.nestedFields.isEmpty())

        val grandparentField = parentField.nestedFields.first { it.name == "parent" }
        assertTrue(grandparentField.nestedFields.isEmpty())
    }

    fun `test respects jackson property renames and ignores on fields`() {
        myFixture.addFileToProject(
            "AccountController.java",
            """
            import org.springframework.web.bind.annotation.*;

            @RestController
            @RequestMapping("/api/accounts")
            public class AccountController {
                @PostMapping
                public Object create(@RequestBody CreateAccountRequest body) {
                    return null;
                }
            }
            """.trimIndent()
        )
        myFixture.addFileToProject(
            "CreateAccountRequest.java",
            """
            import com.fasterxml.jackson.annotation.JsonProperty;
            import com.fasterxml.jackson.annotation.JsonIgnore;

            public class CreateAccountRequest {
                @JsonProperty("user_name")
                public String userName;
                @JsonIgnore
                public String internalFlag;
                @JsonProperty(access = JsonProperty.Access.READ_ONLY)
                public String id;
                public String email;
            }
            """.trimIndent()
        )

        val endpoints = ControllerScanner().scan(project)
        val postEndpoint = endpoints.first { it.httpMethod == "POST" }
        val names = postEndpoint.requestBodyFields.map { it.name }.toSet()

        assertEquals(setOf("user_name", "email"), names)
        assertTrue(names.none { it == "userName" })
        assertTrue(names.none { it == "internalFlag" })
        assertTrue(names.none { it == "id" })
    }

    fun `test resolves jackson property name from getter and record component`() {
        myFixture.addFileToProject(
            "ProfileController.java",
            """
            import org.springframework.web.bind.annotation.*;

            @RestController
            @RequestMapping("/api/profiles")
            public class ProfileController {
                @PostMapping("/getter")
                public Object withGetter(@RequestBody GetterRequest body) {
                    return null;
                }
                @PostMapping("/record")
                public Object withRecord(@RequestBody RecordRequest body) {
                    return null;
                }
            }
            """.trimIndent()
        )
        myFixture.addFileToProject(
            "GetterRequest.java",
            """
            import com.fasterxml.jackson.annotation.JsonProperty;

            public class GetterRequest {
                private String displayName;

                @JsonProperty("display_name")
                public String getDisplayName() { return displayName; }
                public void setDisplayName(String v) { this.displayName = v; }
            }
            """.trimIndent()
        )
        myFixture.addFileToProject(
            "RecordRequest.java",
            """
            import com.fasterxml.jackson.annotation.JsonProperty;

            public record RecordRequest(
                @JsonProperty("zip_code") String zipCode,
                String city
            ) {}
            """.trimIndent()
        )

        val endpoints = ControllerScanner().scan(project)

        val getterEndpoint = endpoints.first { it.path == "/api/profiles/getter" }
        assertEquals(setOf("display_name"), getterEndpoint.requestBodyFields.map { it.name }.toSet())

        val recordEndpoint = endpoints.first { it.path == "/api/profiles/record" }
        assertEquals(setOf("zip_code", "city"), recordEndpoint.requestBodyFields.map { it.name }.toSet())
    }

    fun `test jackson resolution applies to nested object fields`() {
        myFixture.addFileToProject(
            "ShipmentController.java",
            """
            import org.springframework.web.bind.annotation.*;

            @RestController
            @RequestMapping("/api/shipments")
            public class ShipmentController {
                @PostMapping
                public Object create(@RequestBody ShipmentRequest body) {
                    return null;
                }
            }
            """.trimIndent()
        )
        myFixture.addFileToProject(
            "ShipmentRequest.java",
            """
            public class ShipmentRequest {
                public ShipmentAddress address;
            }
            """.trimIndent()
        )
        myFixture.addFileToProject(
            "ShipmentAddress.java",
            """
            import com.fasterxml.jackson.annotation.JsonProperty;
            import com.fasterxml.jackson.annotation.JsonIgnore;

            public class ShipmentAddress {
                @JsonProperty("zip_code")
                public String zipCode;
                @JsonIgnore
                public String secret;
            }
            """.trimIndent()
        )

        val endpoints = ControllerScanner().scan(project)
        val postEndpoint = endpoints.first { it.httpMethod == "POST" }
        val addressField = postEndpoint.requestBodyFields.first { it.name == "address" }

        assertEquals(setOf("zip_code"), addressField.nestedFields.map { it.name }.toSet())
    }

    private fun tagOf(classTag: String?, methodTag: String?): String? {
        val classAnnotation = classTag?.let { "@Tag(name = \"$it\")" }.orEmpty()
        val methodAnnotation = methodTag?.let { "@Tag(name = \"$it\")" }.orEmpty()
        myFixture.addFileToProject(
            "TaggedController.java",
            """
            import org.springframework.web.bind.annotation.*;
            import io.swagger.v3.oas.annotations.tags.Tag;

            $classAnnotation
            @RestController
            @RequestMapping("/api/tagged")
            public class TaggedController {
                $methodAnnotation
                @GetMapping
                public Object list() { return null; }
            }
            """.trimIndent()
        )
        return ControllerScanner().scan(project).first().tag
    }

    fun `test tag comes from handler annotation`() = assertEquals("Pedidos", tagOf(null, "Pedidos"))

    fun `test tag comes from class annotation when handler has none`() = assertEquals("Clientes", tagOf("Clientes", null))

    fun `test handler tag wins over class tag`() = assertEquals("B", tagOf("A", "B"))

    fun `test tag is null without annotation`() = assertNull(tagOf(null, null))

    fun `test blank handler tag is ignored`() = assertNull(tagOf(null, ""))

    fun `test blank handler tag falls back to class tag`() = assertEquals("A", tagOf("A", "  "))

    fun `test extracts springdoc operation, schema and parameter annotations`() {
        myFixture.addFileToProject(
            "CatalogController.java",
            """
            import org.springframework.web.bind.annotation.*;
            import io.swagger.v3.oas.annotations.Operation;
            import io.swagger.v3.oas.annotations.Parameter;

            @RestController
            @RequestMapping("/api/catalog")
            public class CatalogController {
                @Operation(summary = "Create a catalog item", description = "Adds a new item")
                @PostMapping
                public Object create(
                    @RequestParam @Parameter(description = "Tenant to scope to") String tenant,
                    @RequestBody CatalogItem body
                ) {
                    return null;
                }
            }
            """.trimIndent()
        )
        myFixture.addFileToProject(
            "CatalogItem.java",
            """
            import io.swagger.v3.oas.annotations.media.Schema;

            public class CatalogItem {
                @Schema(example = "42", description = "Item age in days")
                public int age;
                public String label;
            }
            """.trimIndent()
        )

        val endpoints = ControllerScanner().scan(project)
        val postEndpoint = endpoints.first { it.httpMethod == "POST" }

        assertEquals("Create a catalog item", postEndpoint.summary)
        assertEquals("Adds a new item", postEndpoint.description)

        val tenant = postEndpoint.queryParams.first { it.name == "tenant" }
        assertEquals("Tenant to scope to", tenant.description)

        val ageField = postEndpoint.requestBodyFields.first { it.name == "age" }
        assertEquals("42", ageField.example)
        assertEquals("Item age in days", ageField.description)
    }

    fun `test detects multipart request parts and file uploads`() {
        myFixture.addFileToProject(
            "UploadController.java",
            """
            import org.springframework.web.bind.annotation.*;
            import org.springframework.web.multipart.MultipartFile;

            @RestController
            @RequestMapping("/api/uploads")
            public class UploadController {
                @PostMapping
                public Object upload(
                    @RequestPart("file") MultipartFile file,
                    @RequestPart(value = "caption", required = false) String caption
                ) {
                    return null;
                }
            }
            """.trimIndent()
        )

        val endpoints = ControllerScanner().scan(project)
        val postEndpoint = endpoints.first { it.httpMethod == "POST" }

        assertEquals(BodyKind.MULTIPART, postEndpoint.bodyKind)
        assertEquals(2, postEndpoint.multipartParts.size)

        val filePart = postEndpoint.multipartParts.first { it.name == "file" }
        assertTrue(filePart.isFile)
        assertTrue(filePart.required)

        val captionPart = postEndpoint.multipartParts.first { it.name == "caption" }
        assertFalse(captionPart.isFile)
        assertFalse(captionPart.required)
    }

    fun `test reads the success status declared by ResponseStatus`() {
        myFixture.addFileToProject(
            "StatusController.java",
            """
            import org.springframework.http.HttpStatus;
            import org.springframework.web.bind.annotation.*;
            import static org.springframework.http.HttpStatus.ACCEPTED;

            @RestController
            public class StatusController {
                @DeleteMapping("/enum")
                @ResponseStatus(HttpStatus.NO_CONTENT)
                public void qualified() {}

                @PostMapping("/static-import")
                @ResponseStatus(code = ACCEPTED)
                public void staticImport() {}

                @GetMapping("/absent")
                public void absent() {}

                @GetMapping("/invalid")
                @ResponseStatus(HttpStatus.BOGUS)
                public void invalid() {}

                @GetMapping("/reason-only")
                @ResponseStatus(reason = "x")
                public void reasonOnly() {}
            }
            """.trimIndent()
        )

        val statuses = ControllerScanner().scan(project).associate { it.path to it.successStatus }

        assertEquals(
            mapOf("/enum" to 204, "/static-import" to 202, "/absent" to null, "/invalid" to null, "/reason-only" to null),
            statuses
        )
    }

    fun `test expands a Pageable parameter into page, size and sort`() {
        val queryParams = scanQueryParams("Pageable pageable")

        assertEquals(listOf("page" to "0", "size" to "20", "sort" to ""), queryParams.map { it.name to it.defaultValue })
        assertEquals(listOf(true, true, false), queryParams.map { it.required })
    }

    fun `test expands a PageRequest parameter too`() {
        assertEquals(listOf("page", "size", "sort"), scanQueryParams("PageRequest page").map { it.name })
    }

    fun `test keeps explicit request params next to the paging ones`() {
        val queryParams = scanQueryParams("@RequestParam String name, Pageable pageable")

        assertEquals(listOf("name", "page", "size", "sort"), queryParams.map { it.name })
    }

    fun `test an explicit request param wins over the paging one with the same name`() {
        val queryParams = scanQueryParams("@RequestParam(defaultValue = \"3\") int page, Pageable pageable")

        assertEquals(listOf("page" to "3", "size" to "20", "sort" to ""), queryParams.map { it.name to it.defaultValue })
    }

    fun `test PageableDefault size replaces the example size`() {
        assertEquals("50", pageSize("@PageableDefault(size = 50) Pageable pageable"))
        assertEquals("1", pageSize("@PageableDefault(size = 1) Pageable pageable"))
    }

    fun `test PageableDefault with an unusable size keeps 20`() {
        assertEquals("20", pageSize("@PageableDefault(size = 0) Pageable pageable"))
        assertEquals("20", pageSize("@PageableDefault(size = -1) Pageable pageable"))
        assertEquals("20", pageSize("@PageableDefault(size = Unknown.SIZE) Pageable pageable"))
        assertEquals("20", pageSize("@PageableDefault(sort = \"name\") Pageable pageable"))
    }

    fun `test adds no paging params without a Pageable`() {
        assertEquals(emptyList<String>(), scanQueryParams("").map { it.name })
    }

    private fun pageSize(parameters: String): String? =
        scanQueryParams(parameters).first { it.name == "size" }.defaultValue

    private var listControllers = 0

    // Each call scans its own controller, so one test can try several signatures.
    // Spring Data is not on the plugin's classpath, so the fixture declares stubs for it.
    private fun scanQueryParams(parameters: String): List<RequestParameter> {
        if (listControllers == 0) addSpringDataStubs()
        val number = ++listControllers
        myFixture.addFileToProject(
            "ListController$number.java",
            """
            import org.springframework.data.domain.PageRequest;
            import org.springframework.data.domain.Pageable;
            import org.springframework.data.web.PageableDefault;
            import org.springframework.web.bind.annotation.*;

            @RestController
            public class ListController$number {
                @GetMapping("/items$number")
                public Object list($parameters) {
                    return null;
                }
            }
            """.trimIndent()
        )

        return ControllerScanner().scan(project).single { it.path == "/items$number" }.queryParams
    }

    private fun addSpringDataStubs() {
        myFixture.addFileToProject(
            "Pageable.java",
            "package org.springframework.data.domain; public interface Pageable {}"
        )
        myFixture.addFileToProject(
            "PageRequest.java",
            "package org.springframework.data.domain; public class PageRequest implements Pageable {}"
        )
        myFixture.addFileToProject(
            "PageableDefault.java",
            "package org.springframework.data.web; public @interface PageableDefault { int size() default 10; String[] sort() default {}; }"
        )
    }
}
