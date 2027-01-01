/*
 * Copyright 2014-2026 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license.
 */
package org.jetbrains.dokka.gradle

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.string.shouldContain
import org.gradle.testkit.runner.TaskOutcome.SUCCESS
import org.gradle.testkit.runner.TaskOutcome.UP_TO_DATE
import org.jetbrains.dokka.gradle.internal.DokkaConstants.DOKKA_VERSION
import org.jetbrains.dokka.gradle.utils.*
import kotlin.io.path.deleteIfExists

class SuppressedFilesInputTrackingTest : FunSpec({

    context("when suppressedFiles contains a file tree") {
        val project = gradleKtsProjectTest("suppressed-files-input-tracking") {
            gradleProperties {
                gradle.configurationCache = true
            }

            buildGradleKts = """
                |plugins {
                |    kotlin("jvm") version embeddedKotlinVersion
                |    id("org.jetbrains.dokka") version "$DOKKA_VERSION"
                |}
                |
                |dokka {
                |    dokkaSourceSets.configureEach {
                |        suppressedFiles.from(fileTree(projectDir) { include("**/*Generated*.kt") })
                |    }
                |}
                |""".trimMargin()

            createKotlinFile(
                "src/main/kotlin/Foo.kt",
                """
                |/** Foo */
                |class Foo
                |""".trimMargin()
            )
        }

        // the project directory is reused between test runs, so remove files added by previous runs
        project.file("src/main/kotlin/FooGenerated.kt").deleteIfExists()
        project.file("src/main/kotlin/Bar.kt").deleteIfExists()

        fun runDokka(expectedOutcome: org.gradle.testkit.runner.TaskOutcome) {
            project.runner
                .addArguments(":dokkaGeneratePublicationHtml")
                .build {
                    shouldHaveTaskWithOutcome(":dokkaGeneratePublicationHtml", expectedOutcome)
                }
        }

        test("expect files added to the file tree after the configuration cache is stored are suppressed") {
            runDokka(SUCCESS)

            project.createKotlinFile(
                "src/main/kotlin/FooGenerated.kt",
                """
                |/** FooGenerated */
                |class FooGenerated
                |""".trimMargin()
            )

            project.runner
                .addArguments(":dokkaGeneratePublicationHtml")
                .build {
                    output shouldContain "Configuration cache entry reused"
                    shouldHaveTaskWithOutcome(":dokkaGeneratePublicationHtml", UP_TO_DATE)
                }
        }

        test("expect files added outside the file tree are tracked") {
            runDokka(UP_TO_DATE)

            project.createKotlinFile(
                "src/main/kotlin/Bar.kt",
                """
                |/** Bar */
                |class Bar
                |""".trimMargin()
            )

            runDokka(SUCCESS)
        }
    }
})
