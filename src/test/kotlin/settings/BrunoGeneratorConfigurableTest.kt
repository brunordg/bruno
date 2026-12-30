package settings

import com.codeteam.settings.BrunoEnvironment
import com.codeteam.settings.BrunoGeneratorConfigurable
import com.codeteam.settings.BrunoGeneratorSettings
import com.codeteam.settings.RegenerationMode
import com.intellij.testFramework.fixtures.BasePlatformTestCase

class BrunoGeneratorConfigurableTest : BasePlatformTestCase() {

    private lateinit var configurable: BrunoGeneratorConfigurable

    override fun setUp() {
        super.setUp()
        // The light project is shared between tests, and so is its settings state.
        BrunoGeneratorSettings.getInstance(project)
            .loadState(com.codeteam.settings.BrunoGeneratorState())
        configurable = BrunoGeneratorConfigurable(project)
        configurable.createComponent()
    }

    override fun tearDown() {
        try {
            configurable.disposeUIResources()
        } finally {
            super.tearDown()
        }
    }

    fun `test default environment choices follow unsaved table edits`() {
        assertEquals(listOf("dev"), configurable.defaultEnvironmentChoices())

        configurable.environmentsModel()!!.addRow(BrunoEnvironment("staging", "https://staging.example.com"))

        assertEquals(listOf("dev", "staging"), configurable.defaultEnvironmentChoices())
        assertTrue(configurable.isModified)
    }

    fun `test collection name preview updates while typing`() {
        configurable.setCollectionNameParts("my-", "shop-api", "-dev")

        assertEquals("my-shop-api-dev", configurable.namePreview())
    }

    fun `test regeneration radio persists on apply and resets`() {
        val state = BrunoGeneratorSettings.getInstance(project).state
        assertFalse(configurable.isModified)

        configurable.selectRegenerationMode(RegenerationMode.ADD_ONLY)
        assertTrue(configurable.isModified)
        configurable.apply()

        assertEquals(RegenerationMode.ADD_ONLY, state.regenerationMode)
        assertFalse(configurable.isModified)

        state.regenerationMode = RegenerationMode.OVERWRITE
        configurable.reset()
        assertFalse(configurable.isModified)
    }

    fun `test assertions checkbox persists on apply and resets`() {
        val state = BrunoGeneratorSettings.getInstance(project).state

        configurable.setGenerateAssertions(true)
        assertTrue(configurable.isModified)
        configurable.apply()

        assertTrue(state.generateAssertions)
        assertFalse(configurable.isModified)

        state.generateAssertions = false
        configurable.reset()
        assertFalse(configurable.isModified)
    }

    private fun applyFails(): String = try {
        configurable.apply()
        fail("apply should have been refused")
        ""
    } catch (e: com.intellij.openapi.options.ConfigurationException) {
        e.localizedMessage
    }

    fun `test apply refuses incomplete, malformed and clashing environments`() {
        val before = BrunoGeneratorSettings.getInstance(project).state.environments.toList()
        listOf(
            BrunoEnvironment("qa", "") to "name and a base URL",
            BrunoEnvironment("", "http://x") to "name and a base URL",
            BrunoEnvironment("qa", "localhost:8080") to "http",
            BrunoEnvironment("DEV", "http://x") to "unique"
        ).forEach { (environment, expected) ->
            configurable.reset()
            configurable.environmentsModel()!!.addRow(environment)

            val message = applyFails()

            assertTrue(message, message.contains(expected))
        }
        assertEquals(before, BrunoGeneratorSettings.getInstance(project).state.environments)
    }

    fun `test apply accepts a base url made of variables and trims names`() {
        configurable.environmentsModel()!!.addRow(BrunoEnvironment(" qa ", " {{host}}/api "))

        configurable.apply()

        val qa = BrunoGeneratorSettings.getInstance(project).state.environments.last()
        assertEquals(BrunoEnvironment("qa", "{{host}}/api"), qa)
    }

    fun `test apply refuses a collection name that leaves the output directory`() {
        listOf(Triple("../", "api", ""), Triple("", "a/b", ""), Triple("", "api", "\\..")).forEach { (prefix, name, suffix) ->
            configurable.setCollectionNameParts(prefix, name, suffix)

            val message = applyFails()

            assertTrue(message, message.contains("cannot contain"))
        }
    }
}
