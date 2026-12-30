/*
 * Copyright 2014-2026 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license.
 */
package org.jetbrains.dokka.gradle

import io.kotest.core.spec.style.FunSpec
import org.jetbrains.dokka.gradle.internal.DokkaConstants.DOKKA_VERSION
import org.jetbrains.dokka.gradle.utils.*

class JavaAdapterTaskDependenciesTest : FunSpec({

    context("when a Java project depends on another Java project") {
        val project = gradleKtsProjectTest("java-adapter-task-dependencies") {
            settingsGradleKts += """
                |include(":app", ":lib")
                |""".trimMargin()

            dir("lib") {
                buildGradleKts = """
                    |plugins {
                    |    `java-library`
                    |}
                    |
                    |tasks.configureEach {
                    |    onlyIf("only check the task graph, don't run any task actions") { false }
                    |}
                    |""".trimMargin()

                createFile(
                    "src/main/java/lib/Lib.java",
                    """
                    |package lib;
                    |
                    |public class Lib {}
                    |""".trimMargin()
                )
            }

            dir("app") {
                buildGradleKts = """
                    |plugins {
                    |    java
                    |    id("org.jetbrains.dokka") version "$DOKKA_VERSION"
                    |}
                    |
                    |dependencies {
                    |    implementation(project(":lib"))
                    |}
                    |
                    |tasks.configureEach {
                    |    onlyIf("only check the task graph, don't run any task actions") { false }
                    |}
                    |""".trimMargin()

                createFile(
                    "src/main/java/app/App.java",
                    """
                    |package app;
                    |
                    |/** App */
                    |public class App extends lib.Lib {}
                    |""".trimMargin()
                )
            }
        }

        test("expect Dokka builds the dependencies, but doesn't compile the documented sources") {
            project.runner
                .addArguments(
                    ":app:dokkaGeneratePublicationHtml",
                )
                .build {
                    shouldHaveRunTask(":lib:compileJava")
                    shouldNotHaveRunTask(":app:compileJava")
                }
        }
    }
})
