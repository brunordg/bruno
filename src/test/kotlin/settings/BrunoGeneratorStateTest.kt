package settings

import com.codeteam.settings.AuthMode
import com.codeteam.settings.BrunoEnvironment
import com.codeteam.settings.BrunoGeneratorState
import com.codeteam.settings.FolderStrategy
import com.codeteam.settings.RegenerationMode
import com.codeteam.settings.resolvedDefaultBaseUrl
import com.intellij.util.xmlb.XmlSerializer
import org.jdom.Element
import org.jdom.input.SAXBuilder
import org.junit.Assert.assertEquals
import org.junit.Test

class BrunoGeneratorStateTest {

    @Test
    fun `resolvedDefaultBaseUrl picks the environment matching defaultEnvironmentName`() {
        val state = BrunoGeneratorState().apply {
            environments = mutableListOf(
                BrunoEnvironment("dev", "http://localhost:8080"),
                BrunoEnvironment("prod", "https://api.example.com")
            )
            defaultEnvironmentName = "prod"
        }
        assertEquals("https://api.example.com", state.resolvedDefaultBaseUrl())
    }

    @Test
    fun `resolvedDefaultBaseUrl falls back to the first environment when the default name is missing`() {
        val state = BrunoGeneratorState().apply {
            environments = mutableListOf(BrunoEnvironment("dev", "http://localhost:8080"))
            defaultEnvironmentName = "does-not-exist"
        }
        assertEquals("http://localhost:8080", state.resolvedDefaultBaseUrl())
    }

    @Test
    fun `resolvedDefaultBaseUrl falls back to a hardcoded default when no environments are configured`() {
        val state = BrunoGeneratorState().apply { environments = mutableListOf() }
        assertEquals("http://localhost:8080", state.resolvedDefaultBaseUrl())
    }

    @Test
    fun `default state has a single dev environment and no output directory`() {
        val state = BrunoGeneratorState()
        assertEquals(1, state.environments.size)
        assertEquals("dev", state.environments.single().name)
        assertEquals("http://localhost:8080", state.environments.single().baseUrl)
        assertEquals("dev", state.defaultEnvironmentName)
        assertEquals("", state.outputDirectory)
    }

    @Test
    fun `default regeneration mode is overwrite`() {
        assertEquals(RegenerationMode.OVERWRITE, BrunoGeneratorState().regenerationMode)
    }

    @Test
    fun `default auth mode is none`() {
        assertEquals(AuthMode.NONE, BrunoGeneratorState().authMode)
    }

    @Test
    fun `default folder strategy is by url path`() {
        assertEquals(FolderStrategy.BY_URL_PATH, BrunoGeneratorState().folderStrategy)
    }

    @Test
    fun `every folder strategy survives an xml round trip`() {
        for (strategy in FolderStrategy.entries) {
            val xml = XmlSerializer.serialize(BrunoGeneratorState().apply { folderStrategy = strategy })

            val loaded = XmlSerializer.deserialize(xml, BrunoGeneratorState::class.java)

            assertEquals(strategy, loaded.folderStrategy)
        }
    }

    @Test
    fun `strategies written by older versions still load by name`() {
        for (name in listOf("FLAT", "BY_CONTROLLER", "BY_URL_PATH")) {
            val xml: Element = SAXBuilder().build(
                """<BrunoGeneratorState><option name="folderStrategy" value="$name" /></BrunoGeneratorState>""".reader()
            ).rootElement

            val loaded = XmlSerializer.deserialize(xml, BrunoGeneratorState::class.java)

            assertEquals(FolderStrategy.valueOf(name), loaded.folderStrategy)
        }
    }

    @Test
    fun `assertions are off by default and stay off for xml written by older versions`() {
        assertEquals(false, BrunoGeneratorState().generateAssertions)
        val xml = SAXBuilder().build("<BrunoGeneratorState />".reader()).rootElement

        assertEquals(false, XmlSerializer.deserialize(xml, BrunoGeneratorState::class.java).generateAssertions)
    }

    @Test
    fun `enabled assertions survive an xml round trip`() {
        val xml = XmlSerializer.serialize(BrunoGeneratorState().apply { generateAssertions = true })

        assertEquals(true, XmlSerializer.deserialize(xml, BrunoGeneratorState::class.java).generateAssertions)
    }
}
