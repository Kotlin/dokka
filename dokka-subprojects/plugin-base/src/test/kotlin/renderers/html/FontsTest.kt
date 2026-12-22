/*
 * Copyright 2014-2024 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license.
 */

package renderers.html

import org.jetbrains.dokka.DokkaConfiguration
import org.jetbrains.dokka.PluginConfigurationImpl
import org.jetbrains.dokka.base.DokkaBase
import org.jetbrains.dokka.base.testApi.testRunner.BaseAbstractTest
import utils.TestOutputWriterPlugin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class FontsTest : BaseAbstractTest() {
    private val stylesheetPath = "ui-kit/ui-kit.min.css"
    private val fonts = setOf(
        "ui-kit/fonts/inter-latin-400-normal.woff2",
        "ui-kit/fonts/inter-latin-600-normal.woff2",
        "ui-kit/fonts/jetbrains-mono-latin-400-normal.woff2",
        "ui-kit/fonts/jetbrains-mono-latin-600-normal.woff2",
    )

    @Test
    fun `should include every font used by the stylesheet by default`() {
        val output = render(pluginConfiguration = "{}")
        val stylesheet = checkNotNull(javaClass.getResource("/dokka/$stylesheetPath")).readText()

        assertEquals(fonts, output.fontFiles())
        assertEquals(fonts, fontsUsedBy(stylesheet))
    }

    @Test
    fun `should not include or use fonts if includeFonts is false`() {
        val output = render(pluginConfiguration = """{ "includeFonts": false }""")
        val stylesheet = output.getValue(stylesheetPath)

        assertEquals(emptySet(), output.fontFiles())
        assertEquals(emptySet(), fontsUsedBy(stylesheet))
        assertTrue("--font-family-default:" in stylesheet, "The rest of the stylesheet should be kept")
    }

    private fun Map<String, String>.fontFiles(): Set<String> =
        keys.filterTo(mutableSetOf()) { it.startsWith("ui-kit/fonts/") }

    private fun fontsUsedBy(stylesheet: String): Set<String> =
        Regex("""fonts/[\w-]+\.\w+""").findAll(stylesheet).mapTo(mutableSetOf()) { "ui-kit/${it.value}" }

    private fun render(pluginConfiguration: String): Map<String, String> {
        val writerPlugin = TestOutputWriterPlugin()
        testInline(
            """
            |/src/Test.kt
            |fun test() {}
            """,
            dokkaConfiguration {
                sourceSets { sourceSet { sourceRoots = listOf("src") } }
                pluginsConfigurations.add(
                    PluginConfigurationImpl(
                        DokkaBase::class.java.canonicalName,
                        DokkaConfiguration.SerializationFormat.JSON,
                        pluginConfiguration
                    )
                )
            },
            pluginOverrides = listOf(writerPlugin)
        ) {}
        return writerPlugin.writer.contents
    }
}
