/*
 * Copyright 2014-2024 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license.
 */

@file:Suppress("DEPRECATION")

package org.jetbrains.dokka.gradle

import org.gradle.kotlin.dsl.create
import org.gradle.testfixtures.ProjectBuilder
import org.jetbrains.dokka.DokkaException
import org.jetbrains.dokka.gradle.utils.enableV1Plugin
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class DokkaMultiModuleFileLayoutTest {

    @Test
    fun `no copy`() {
        val project = ProjectBuilder.builder().build()
            .enableV1Plugin()
        project.plugins.apply("org.jetbrains.dokka")

        val child = project.tasks.create<@Suppress("DEPRECATION_ERROR") DokkaTask>("child")
        val parent = project.tasks.create<@Suppress("DEPRECATION_ERROR") DokkaMultiModuleTask>("parent")
        child.outputDirectory.set(File("some/path"))

        assertEquals(
            File("some/path"),
            @Suppress("DEPRECATION_ERROR") DokkaMultiModuleFileLayout.NoCopy.targetChildOutputDirectory(parent, child).get().asFile.relativeTo(project.projectDir),
            "Expected original file path returned"
        )
    }

    @Test
    fun `compact in parent`() {
        val rootProject = ProjectBuilder.builder().build()
            .enableV1Plugin()

        val parentProject = ProjectBuilder.builder().withName("parent").withParent(rootProject).build()
            .enableV1Plugin()
        parentProject.plugins.apply("org.jetbrains.dokka")

        val intermediateProject = ProjectBuilder.builder().withName("intermediate").withParent(parentProject).build()
            .enableV1Plugin()
        val childProject = ProjectBuilder.builder().withName("child").withParent(intermediateProject).build()
            .enableV1Plugin()
        childProject.plugins.apply("org.jetbrains.dokka")

        val parentTask = parentProject.tasks.create<@Suppress("DEPRECATION_ERROR") DokkaMultiModuleTask>("parentTask")
        val childTask = childProject.tasks.create<@Suppress("DEPRECATION_ERROR") DokkaTask>("childTask")

        val targetOutputDirectory = @Suppress("DEPRECATION_ERROR") DokkaMultiModuleFileLayout.CompactInParent.targetChildOutputDirectory(parentTask, childTask)
        assertEquals(
            parentTask.outputDirectory.get().asFile.resolve("intermediate/child"),
            targetOutputDirectory.get().asFile,
            "Expected nested file structure representing project structure"
        )
    }

    @Test
    fun copyChildOutputDirectory() {
        /* Prepare */
        val project = ProjectBuilder.builder().build()
            .enableV1Plugin()
        project.plugins.apply("org.jetbrains.dokka")

        val childTask = project.tasks.create<@Suppress("DEPRECATION_ERROR") DokkaTask>("child")
        val parentTask = project.tasks.create<@Suppress("DEPRECATION_ERROR") DokkaMultiModuleTask>("parent")

        val sourceOutputDirectory = childTask.outputDirectory.get().asFile
        sourceOutputDirectory.mkdirs()
        sourceOutputDirectory.resolve("some.file").writeText("some text")
        val subFolder = sourceOutputDirectory.resolve("subFolder")
        subFolder.mkdirs()
        subFolder.resolve("other.file").writeText("other text")

        parentTask.fileLayout.set(@Suppress("DEPRECATION_ERROR") DokkaMultiModuleFileLayout { parent, _ ->
            parent.project.provider { parent.project.layout.projectDirectory.dir("target/output") }
        })
        parentTask.copyChildOutputDirectory(childTask)

        /* Assertions */
        val targetOutputDirectory = project.file("target/output")
        assertTrue(
            targetOutputDirectory.exists() && targetOutputDirectory.isDirectory,
            "Expected target output directory ${targetOutputDirectory.path} to exist"
        )

        val targetSomeFile = targetOutputDirectory.resolve("some.file")
        assertTrue(
            targetSomeFile.exists() && targetSomeFile.isFile,
            "Expected sample file to exist in target output directory"
        )

        assertEquals(
            "some text", targetSomeFile.readText(),
            "Expected content to be written into sample file"
        )

        val targetSubFolder = targetOutputDirectory.resolve("subFolder")
        assertTrue(
            targetSubFolder.exists() && targetSubFolder.isDirectory,
            "Expected sub folder being present in target output directory"
        )

        val targetOtherFile = targetSubFolder.resolve("other.file")
        assertTrue(
            targetOtherFile.exists() && targetOtherFile.isFile,
            "Expected nested 'other.file' being copied into target"
        )

        assertEquals(
            "other text", targetOtherFile.readText(),
            "Expected content to be written into 'other.file'"
        )
    }

    @Test
    fun `copyChildOutputDirectory target output directory within itself throws DokkaException`() {
        val project = ProjectBuilder.builder().build()
            .enableV1Plugin()
        project.plugins.apply("org.jetbrains.dokka")

        val childTask = project.tasks.create<@Suppress("DEPRECATION_ERROR") DokkaTask>("child")
        val parentTask = project.tasks.create<@Suppress("DEPRECATION_ERROR") DokkaMultiModuleTask>("parent")
        parentTask.fileLayout.set(@Suppress("DEPRECATION_ERROR") DokkaMultiModuleFileLayout { _, child ->
            child.outputDirectory.dir("subfolder")
        })
        assertFailsWith<DokkaException> { parentTask.copyChildOutputDirectory(childTask) }
    }

    @Test
    fun `copyChildOutputDirectory NoCopy`() {
        val project = ProjectBuilder.builder().build()
            .enableV1Plugin()
        project.plugins.apply("org.jetbrains.dokka")

        val childTask = project.tasks.create<@Suppress("DEPRECATION_ERROR") DokkaTask>("child")
        val parentTask = project.tasks.create<@Suppress("DEPRECATION_ERROR") DokkaMultiModuleTask>("parent")
        parentTask.fileLayout.set(@Suppress("DEPRECATION_ERROR") DokkaMultiModuleFileLayout.NoCopy)
        parentTask.copyChildOutputDirectory(childTask)
    }
}
