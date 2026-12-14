/*
 * Copyright 2014-2026 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license.
 */
package org.jetbrains.dokka.gradle.workers

import io.kotest.core.spec.style.FunSpec
import io.kotest.inspectors.shouldForAll
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.collections.shouldNotBeEmpty
import io.kotest.matchers.maps.shouldNotContainKey
import org.gradle.kotlin.dsl.apply
import org.gradle.kotlin.dsl.getByType
import org.gradle.kotlin.dsl.withType
import org.gradle.testfixtures.ProjectBuilder
import org.jetbrains.dokka.gradle.DokkaExtension
import org.jetbrains.dokka.gradle.DokkaPlugin
import org.jetbrains.dokka.gradle.tasks.DokkaGenerateTask
import org.jetbrains.dokka.gradle.utils.enableV2Plugin

class WorkerIsolationPropertiesTest : FunSpec({

    context("ProcessIsolation task inputs") {
        val project = ProjectBuilder.builder().build()
            .enableV2Plugin()
        project.pluginManager.apply(type = DokkaPlugin::class)

        val dokka = project.extensions.getByType<DokkaExtension>()
        dokka.dokkaGeneratorIsolation.set(
            dokka.ProcessIsolation {
                minHeapSize.set("64m")
                maxHeapSize.set("1g")
                debug.set(true)
                enableAssertions.set(true)
            }
        )

        val dokkaGenerateTasks = project.tasks.withType<DokkaGenerateTask>().toList()

        test("expect DokkaGenerateTasks are registered") {
            dokkaGenerateTasks.shouldNotBeEmpty()
        }

        test("validate task inputs") {
            dokkaGenerateTasks.shouldForAll { task ->
                task.inputs.properties.keys
                    .filter { it.startsWith("workerIsolation.") }
                    .shouldContainExactlyInAnyOrder(
                        "workerIsolation.debug",
                        "workerIsolation.enableAssertions",
                        "workerIsolation.jvmArgs",
                        "workerIsolation.defaultCharacterEncoding",
                        "workerIsolation.systemProperties",
                    )
            }
        }

        test("expect heap sizes are not task inputs, because they do not affect the output") {
            dokkaGenerateTasks.shouldForAll { task ->
                task.inputs.properties shouldNotContainKey "workerIsolation.minHeapSize"
                task.inputs.properties shouldNotContainKey "workerIsolation.maxHeapSize"
            }
        }
    }
})
