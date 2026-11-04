/*
 * Copyright 2014-2026 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license.
 */
package org.jetbrains.dokka.gradle.engine.parameters.builders

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.engine.spec.tempdir
import io.kotest.matchers.string.shouldContain
import org.gradle.api.Project
import org.gradle.api.file.ArchiveOperations
import org.gradle.kotlin.dsl.newInstance
import org.gradle.testfixtures.ProjectBuilder
import org.jetbrains.dokka.gradle.engine.parameters.DokkaGeneratorParametersSpec
import org.jetbrains.dokka.gradle.internal.dokkaPluginParametersContainer
import javax.inject.Inject

class DokkaParametersBuilderTest : FunSpec({

    context("when building module descriptors") {
        val project = ProjectBuilder.builder().build()

        val builder = DokkaParametersBuilder(project.archives)

        val spec = project.objects.newInstance<DokkaGeneratorParametersSpec>(
            project.objects.dokkaPluginParametersContainer()
        ).apply {
            moduleName.set("test")
            failOnWarning.set(false)
            offlineMode.set(true)
            suppressObviousFunctions.set(true)
            suppressInheritedMembers.set(false)
            finalizeCoroutines.set(false)
        }

        test("expect error when module directory has no module-descriptor.json") {
            val moduleDir = tempdir()

            val caughtException = shouldThrow<IllegalStateException> {
                builder.build(
                    spec = spec,
                    delayTemplateSubstitution = false,
                    outputDirectory = tempdir(),
                    moduleDescriptorDirs = listOf(moduleDir),
                )
            }

            caughtException.message shouldContain "missing module-descriptor.json in consolidated Dokka module $moduleDir"
        }
    }
})

private val Project.archives: ArchiveOperations
    get() = objects.newInstance<Services>().archives

private abstract class Services @Inject constructor(
    val archives: ArchiveOperations,
)
