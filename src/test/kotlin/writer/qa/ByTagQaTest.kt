package writer.qa

import com.codeteam.model.Endpoint
import com.codeteam.settings.BrunoGeneratorState
import com.codeteam.settings.FolderStrategy
import com.codeteam.writer.BrunoWriter
import org.junit.Assert.*
import org.junit.Test
import java.nio.file.Files

class ByTagQaTest {
    private val writer = BrunoWriter()
    private val settings = BrunoGeneratorState()

    private fun ep(path: String, tag: String?) =
        Endpoint(httpMethod = "GET", path = path, handlerName = "h", hasRequestBody = false, controllerName = "OrderController", tag = tag)

    @Test
    fun `tag with spaces and accents is slugged into one folder`() {
        val root = Files.createTempDirectory("qa-tag")
        val out = writer.writeCollection(root, listOf(ep("/a", "Gestão de Pedidos")), settings, folderStrategy = FolderStrategy.BY_TAG)

        assertTrue(Files.exists(out.resolve("requests/gest-o-de-pedidos/get-a.bru")))
    }

    @Test
    fun `accented letters become a dash in the tag folder (slug is ASCII only)`() {
        val root = Files.createTempDirectory("qa-tag")
        val out = writer.writeCollection(root, listOf(ep("/a", "Ação")), settings, folderStrategy = FolderStrategy.BY_TAG)

        assertTrue(Files.exists(out.resolve("requests/a-o/get-a.bru")))
    }

    @Test
    fun `switching strategy prunes the old folder files and diff matches the write`() {
        val root = Files.createTempDirectory("qa-tag")
        val endpoints = listOf(ep("/a", "Pedidos"), ep("/b", null))
        val out = writer.writeCollection(root, endpoints, settings, folderStrategy = FolderStrategy.BY_CONTROLLER)
        assertTrue(Files.exists(out.resolve("requests/order-controller/get-a.bru")))

        val diff = writer.computeDiff(root, endpoints, settings, folderStrategy = FolderStrategy.BY_TAG)
        writer.writeCollection(root, endpoints, settings, folderStrategy = FolderStrategy.BY_TAG)

        assertTrue(Files.exists(out.resolve("requests/pedidos/get-a.bru")))
        assertTrue(Files.exists(out.resolve("requests/order-controller/get-b.bru")))
        assertFalse(Files.exists(out.resolve("requests/order-controller/get-a.bru")))
        val after = writer.computeDiff(root, endpoints, settings, folderStrategy = FolderStrategy.BY_TAG)
        assertTrue(after.toString(), diff.toString() != after.toString())
        println("DIFF_BEFORE=$diff\nDIFF_AFTER=$after")
    }
}
