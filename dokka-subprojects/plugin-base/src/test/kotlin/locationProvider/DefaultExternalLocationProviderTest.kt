/*
 * Copyright 2014-2024 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license.
 */

package locationProvider

import org.jetbrains.dokka.base.resolvers.external.DefaultExternalLocationProvider
import org.jetbrains.dokka.base.resolvers.shared.ExternalDocumentation
import org.jetbrains.dokka.base.resolvers.shared.PackageList
import org.jetbrains.dokka.base.resolvers.shared.RecognizedLinkFormat
import org.jetbrains.dokka.base.testApi.testRunner.BaseAbstractTest
import org.jetbrains.dokka.links.Callable
import org.jetbrains.dokka.links.DRI
import org.jetbrains.dokka.links.TypeConstructor
import org.jetbrains.dokka.plugability.DokkaContext
import java.net.URL
import kotlin.test.Test
import kotlin.test.assertEquals

class DefaultExternalLocationProviderTest : BaseAbstractTest() {
    private val testDataDir =
        getTestDataDir("locationProvider").toAbsolutePath().toString().removePrefix("/").let { "/$it" }
    private val kotlinLang = "https://kotlinlang.org/api/core"
    private val packageListURL = URL("file://$testDataDir/stdlib-package-list")
    private val configuration = dokkaConfiguration {
        sourceSets {
            sourceSet {
                sourceRoots = listOf("src/")
                classpath += jvmStdlibPath!!
            }
        }
    }

    private fun getTestLocationProvider(context: DokkaContext? = null): DefaultExternalLocationProvider {
        val dokkaContext = context ?: DokkaContext.create(configuration, logger, emptyList())
        val packageList = PackageList.loadWithoutCache(packageListURL, 8, true)!!
        val externalDocumentation =
            ExternalDocumentation(URL(kotlinLang), packageList)
        return DefaultExternalLocationProvider(externalDocumentation, ".html", dokkaContext)
    }

    @Test
    fun `ordinary link`() {
        val locationProvider = getTestLocationProvider()
        val dri = DRI("kotlin.reflect", "KVisibility")

        assertEquals("$kotlinLang/kotlin.reflect/-k-visibility/index.html", locationProvider.resolve(dri))
    }

    @Test
    fun `relocation in package list`() {
        val locationProvider = getTestLocationProvider()
        val dri = DRI(
            "",
            "",
            Callable(
                "longArray",
                null,
                listOf(
                    TypeConstructor("kotlin.Int", emptyList()),
                    TypeConstructor("kotlin.Any", emptyList())
                )
            )
        )

        assertEquals("$kotlinLang/kotlin-stdlib/[JS root]/long-array.html", locationProvider.resolve(dri))
    }

    // KT-89467
    @Test
    fun `package level function link`() {
        val locationProvider = getTestLocationProvider()
        val dri = DRI(
            "kotlin.coroutines",
            null,
            Callable("suspendCoroutine", null, emptyList())
        )

        assertEquals("$kotlinLang/kotlin.coroutines/suspend-coroutine.html", locationProvider.resolve(dri))
    }

    @Test
    fun `package level property link`() {
        val locationProvider = getTestLocationProvider()
        val dri = DRI(
            "kotlin.coroutines",
            null,
            Callable(
                name = "coroutineContext",
                params = emptyList(),
                isProperty = true
            )
        )

        assertEquals("$kotlinLang/kotlin.coroutines/coroutine-context.html", locationProvider.resolve(dri))
    }

    @Test
    fun `should return null for class not in list`() {
        val locationProvider = getTestLocationProvider()
        val dri = DRI(
            "foo",
            "Bar"
        )

        assertEquals(null, locationProvider.resolve(dri))
    }

    @Test
    fun `package name with capital letters`() {
        val packageList = PackageList(
            linkFormat = RecognizedLinkFormat.DokkaHtml,
            modules = mapOf(PackageList.SINGLE_MODULE_NAME to setOf("org.example.myProject")),
            locations = emptyMap(),
            url = URL("https://example.com/package-list")
        )
        val locationProvider = DefaultExternalLocationProvider(
            ExternalDocumentation(URL("https://example.com"), packageList),
            ".html",
            DokkaContext.create(configuration, logger, emptyList())
        )

        assertEquals(
            "https://example.com/org.example.myProject/-my-class/index.html",
            locationProvider.resolve(DRI("org.example.myProject", "MyClass"))
        )
        val member = DRI("org.example.myProject", "MyClass.Nested", Callable("doWork", null, emptyList()))
        assertEquals(
            "https://example.com/org.example.myProject/-my-class/-nested/do-work.html",
            locationProvider.resolve(member)
        )
    }
}
