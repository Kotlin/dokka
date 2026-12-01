/*
 * Copyright 2014-2026 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license.
 */
package org.jetbrains.dokka.gradle.workers

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.string.shouldStartWith
import org.gradle.kotlin.dsl.newInstance
import org.gradle.testfixtures.ProjectBuilder
import org.jetbrains.dokka.DokkaConfigurationImpl
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.condition.DisabledOnOs
import org.junit.jupiter.api.condition.OS
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import java.nio.file.attribute.PosixFilePermission.OWNER_WRITE
import kotlin.io.path.*
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertFailsWith

class DokkaGeneratorWorkerTest {

    @TempDir
    lateinit var tempDir: Path

    @Test
    fun `when the output directory can't be created, expect a clear failure`() {
        // the parent is a regular file, so the output directory can't be created
        val blocker = tempDir.resolve("blocker").apply { writeText("blocks the output directory") }

        val worker = createWorker(outputDir = blocker.resolve("html"))

        val failure = assertFailsWith<IllegalStateException> { worker.execute() }
        assertContains(failure.message.orEmpty(), "Failed to create Dokka output directory")
    }

    @Test
    @DisabledOnOs(OS.WINDOWS) // Files can only be made undeletable on POSIX file systems
    fun `when the output directory can't be cleaned, expect a clear failure`() {
        val outputDir = tempDir.resolve("html")
        val lockedDir = outputDir.resolve("locked").createDirectories()
        lockedDir.resolve("stale.html").writeText("stale output")

        val probeDir = tempDir.resolve("probe").createDirectories()
        val probeFile = probeDir.resolve("probe.txt").apply { writeText("probe") }

        try {
            lockedDir.setOwnerWritable(false)
            probeDir.setOwnerWritable(false)
            // Removing write permission doesn't prevent deletion for every user (for example, root).
            assumeTrue(
                runCatching { probeFile.deleteIfExists() }.isFailure,
                "files in a non-writable directory can be deleted, so the test can't run",
            )

            val worker = createWorker(outputDir = outputDir)

            val failure = shouldThrow<IllegalStateException> { worker.execute() }
            failure.message shouldStartWith "Failed to clean Dokka output directory"
        } finally {
            // restore permissions, so the temporary directory can be deleted
            lockedDir.setOwnerWritable(true)
            probeDir.setOwnerWritable(true)
        }
    }

    /**
     * Create a [DokkaGeneratorWorker] directly, to avoid Gradle validation of task inputs,
     * and to avoid spinning up a Gradle daemon.
     */
    private fun createWorker(outputDir: Path): DokkaGeneratorWorker {
        val project = ProjectBuilder.builder().build()

        val parameters = project.objects.newInstance<DokkaGeneratorWorker.Parameters>().apply {
            dokkaParameters.set(DokkaConfigurationImpl(outputDir = outputDir.toFile()))
            logFile.set(tempDir.resolve("dokka.log").toFile())
            taskPath.set(":dokkaGenerateTest")
        }

        return object : DokkaGeneratorWorker() {
            override fun getParameters(): Parameters = parameters
        }
    }

    companion object {
        private fun Path.setOwnerWritable(writable: Boolean) {
            val permissions = getPosixFilePermissions()
            setPosixFilePermissions(if (writable) permissions + OWNER_WRITE else permissions - OWNER_WRITE)
        }
    }
}
