/*
 * Copyright 2014-2024 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license.
 */
package org.jetbrains.dokka.gradle.tasks

import kotlinx.serialization.json.JsonElement
import org.gradle.api.file.ArchiveOperations
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.model.ObjectFactory
import org.gradle.api.provider.Property
import org.gradle.api.tasks.*
import org.gradle.kotlin.dsl.newInstance
import org.gradle.kotlin.dsl.submit
import org.gradle.workers.WorkerExecutor
import org.jetbrains.dokka.DokkaConfiguration
import org.jetbrains.dokka.DokkaConfiguration.DokkaModuleDescription
import org.jetbrains.dokka.DokkaConfigurationImpl
import org.jetbrains.dokka.gradle.DokkaBasePlugin.Companion.jsonMapper
import org.jetbrains.dokka.gradle.engine.parameters.DokkaGeneratorParametersSpec
import org.jetbrains.dokka.gradle.engine.parameters.DokkaSourceSetSpec
import org.jetbrains.dokka.gradle.engine.parameters.builders.DokkaParametersBuilder
import org.jetbrains.dokka.gradle.internal.DokkaPluginParametersContainer
import org.jetbrains.dokka.gradle.internal.InternalDokkaGradlePluginApi
import org.jetbrains.dokka.gradle.workers.ClassLoaderIsolation
import org.jetbrains.dokka.gradle.workers.DokkaGeneratorWorker
import org.jetbrains.dokka.gradle.workers.ProcessIsolation
import org.jetbrains.dokka.gradle.workers.WorkerIsolation
import org.jetbrains.dokka.toPrettyJsonString
import java.io.File
import javax.inject.Inject

/**
 * Base task for executing Dokka Generator, producing documentation.
 *
 * The Dokka Plugins added to the generator classpath determine the type of documentation generated.
 */
@CacheableTask
abstract class DokkaGenerateTask
@InternalDokkaGradlePluginApi
@Inject
constructor(
    objects: ObjectFactory,
    archives: ArchiveOperations,
    private val workers: WorkerExecutor,

    /**
     * Configurations for Dokka Generator Plugins. Must be provided from
     * [org.jetbrains.dokka.gradle.formats.DokkaPublication.pluginsConfiguration].
     */
    pluginsConfiguration: DokkaPluginParametersContainer,
) : DokkaBaseTask() {

    init {
        // Hide the 'generate module' and 'generate publication' tasks from the task list,
        // because they are lower level and potentially confusing
        // (for most users it's not obvious what the difference between a 'module' and 'publication' is).
        // For general generation usage the lifecycle tasks should be used instead.
        setGroup(null)
    }

    private val dokkaParametersBuilder = DokkaParametersBuilder(archives)

    /**
     * Directory containing the generation result. The content and structure depends on whether
     * the task generates a Dokka Module or a Dokka Publication.
     */
    @get:OutputDirectory
    abstract val outputDirectory: DirectoryProperty

    /**
     * Classpath required to run Dokka Generator.
     *
     * Contains the Dokka Generator, Dokka plugins, and any transitive dependencies.
     */
    @get:Classpath
    abstract val runtimeClasspath: ConfigurableFileCollection

    /** @see org.jetbrains.dokka.gradle.formats.DokkaPublication.cacheRoot */
    @get:LocalState
    abstract val cacheDirectory: DirectoryProperty

    /** @see org.jetbrains.dokka.gradle.formats.DokkaPublication.enabled */
    @get:Input
    abstract val publicationEnabled: Property<Boolean>

    @get:Nested
    val generator: DokkaGeneratorParametersSpec = objects.newInstance(pluginsConfiguration)

    /**
     * Control how Dokka Gradle Plugin launches Dokka Generator.
     *
     * Defaults to [org.jetbrains.dokka.gradle.DokkaExtension.dokkaGeneratorIsolation].
     *
     * @see org.jetbrains.dokka.gradle.DokkaExtension.dokkaGeneratorIsolation
     * @see org.jetbrains.dokka.gradle.workers.ProcessIsolation
     */
    @get:Nested
    abstract val workerIsolation: Property<WorkerIsolation>

    /**
     * All [org.jetbrains.dokka.DokkaGenerator] logs will be saved to this file.
     * This can be used for debugging purposes.
     */
    @get:Internal
    abstract val workerLogFile: RegularFileProperty

    /**
     * The [DokkaConfiguration] by Dokka Generator can be saved to a file for debugging purposes.
     * To disable this behaviour use [Property.unsetConvention] to clear the default value.
     */
    @InternalDokkaGradlePluginApi
    @get:Internal
    abstract val dokkaConfigurationJsonFile: RegularFileProperty

    /**
     * Completely override the default Dokka configuration with JSON encoded
     * Dokka Configuration.
     *
     * This should only be used for local debugging.
     */
    @get:Input
    @get:Optional
    @InternalDokkaGradlePluginApi
    abstract val overrideJsonConfig: Property<String>

    /** Only needed to be able to relativize paths in error messages. */
    private val projectDir: File = project.projectDir

    @InternalDokkaGradlePluginApi
    enum class GeneratorMode {
        Module,
        Publication,
    }

    @InternalDokkaGradlePluginApi
    protected fun generateDocumentation(
        generationType: GeneratorMode,
        outputDirectory: File,
    ) {
        verifySourceRootsIntersectionsBasedOnAndroidVariants()

        val dokkaConfiguration =
            if (overrideJsonConfig.isPresent) {
                logger.warn("w: [$path] Overriding DokkaConfiguration with overrideJsonConfig")
                DokkaConfigurationImpl(overrideJsonConfig.get())
            } else {
                createDokkaConfiguration(generationType, outputDirectory)
            }

        logger.info("dokkaConfiguration: $dokkaConfiguration")
        verifyDokkaConfiguration(dokkaConfiguration)
        dumpDokkaConfigurationJson(dokkaConfiguration)

        logger.info("DokkaGeneratorWorker runtimeClasspath: ${runtimeClasspath.asPath}")

        val isolation = workerIsolation.get()
        logger.info("[$path] running with workerIsolation $isolation")
        val workQueue = when (isolation) {
            is ClassLoaderIsolation ->
                workers.classLoaderIsolation()

            is ProcessIsolation ->
                workers.processIsolation {
                    forkOptions {
                        isolation.defaultCharacterEncoding.orNull?.let(this::setDefaultCharacterEncoding)
                        isolation.debug.orNull?.let(this::setDebug)
                        isolation.enableAssertions.orNull?.let(this::setEnableAssertions)
                        isolation.maxHeapSize.orNull?.let(this::setMaxHeapSize)
                        isolation.minHeapSize.orNull?.let(this::setMinHeapSize)
                        isolation.jvmArgs.orNull?.filter { it.isNotBlank() }?.let(this::setJvmArgs)
                        isolation.systemProperties.orNull?.let(this::systemProperties)
                    }
                }
        }

        workQueue.submit(DokkaGeneratorWorker::class) {
            this.dokkaClasspath.from(runtimeClasspath)
            this.dokkaParameters.set(dokkaConfiguration)
            this.logFile.set(workerLogFile)
            this.taskPath.set(this@DokkaGenerateTask.path)
        }
    }

    /**
     * Run some helper checks on the [DokkaConfiguration].
     *
     * Fails if a module output directory is outside of, or equal to, the publication directory.
     * Logs a warning if module paths are duplicated.
     */
    private fun verifyDokkaConfiguration(dokkaConfiguration: DokkaConfiguration) {
        checkModulePathsAreInsidePublicationDir(dokkaConfiguration)
        checkModulePathsAreDistinct(dokkaConfiguration)
    }

    private fun checkModulePathsAreInsidePublicationDir(
        dokkaConfiguration: DokkaConfiguration,
    ) {
        fun DokkaModuleDescription.resolvedOutputDir(): File =
            dokkaConfiguration.outputDir.resolve(relativePathToOutputDirectory).normalize()


        val modulesWithOutputDirOutsidePublicationDir = dokkaConfiguration.modules
            .filter { module ->
                val moduleOutputDir = module.resolvedOutputDir()
                !moduleOutputDir.startsWith(dokkaConfiguration.outputDir.normalize())
            }
        check(modulesWithOutputDirOutsidePublicationDir.isEmpty()) {
            val modules = modulesWithOutputDirOutsidePublicationDir
                .map { "${it.name} (modulePath: '${it.relativePathToOutputDirectory.invariantSeparatorsPath}')" }
                .sorted()
                .joinToString("\n") { "  - $it" }
            """
            |[$path] Found ${modulesWithOutputDirOutsidePublicationDir.size} modules with directories that are outside the Dokka output directory.
            |  All module output directories must be a subdirectory inside the Dokka output directory.
            |  Update the `modulePath` in these modules:
            |$modules
            |""".trimMargin()
        }


        val modulesWithOutputDirSameAsPublicationDir = dokkaConfiguration.modules
            .filter { module ->
                val moduleOutputDir = module.resolvedOutputDir()
                moduleOutputDir == dokkaConfiguration.outputDir.normalize()
            }
        check(modulesWithOutputDirSameAsPublicationDir.isEmpty()) {
            val modules = modulesWithOutputDirSameAsPublicationDir
                .map { "${it.name} (modulePath: '${it.relativePathToOutputDirectory.invariantSeparatorsPath}')" }
                .sorted()
                .joinToString("\n") { "  - $it" }
            """
            |[$path] Found ${modulesWithOutputDirSameAsPublicationDir.size} modules with output directories that resolve to the same directory as the Dokka output directory.
            |  All module output directories must be a subdirectory inside the Dokka output directory.
            |  Specify `modulePath` in these modules:
            |$modules
            |""".trimMargin()
        }
    }

    private fun checkModulePathsAreDistinct(
        dokkaConfiguration: DokkaConfiguration,
    ) {
        val modulesWithDuplicatePaths = dokkaConfiguration.modules
            .groupBy { it.relativePathToOutputDirectory.toString() }
            .filterValues { it.size > 1 }

        if (modulesWithDuplicatePaths.isNotEmpty()) {
            val modulePaths = modulesWithDuplicatePaths.entries
                .map { (path, modules) ->
                    "${modules.joinToString { "'${it.name}'" }} have modulePath '$path'"
                }
                .sorted()
                .joinToString("\n") { "  - $it" }
            logger.warn(
                """
                |[$path] Duplicate `modulePath`s in Dokka Generator parameters.
                |  modulePaths must be distinct for each module, as they are used to determine the output
                |  directory. Duplicates mean Dokka Generator may overwrite one module with another.
                |$modulePaths
                |
                """.trimMargin()
            )
        }
    }

    /**
     * Throws an actionable error if the project with multiple Android variants has intersected source roots.
     *
     * See [org.jetbrains.dokka.gradle.engine.parameters.DokkaSourceSetSpec.basedOnAndroidVariant]
     * for more information on why we need it.
     */
    private fun verifySourceRootsIntersectionsBasedOnAndroidVariants() {
        val sourceSets = generator.dokkaSourceSets

        // no check in case there is only single source-set
        if (sourceSets.size <= 1) return

        // check only source sets based on Android variants;
        // everything else should be handled by the default checker in analysis
        val sourceRootsIntersections = detectSourceRootsIntersections(
            sourceSets.filter { it.basedOnAndroidVariant.getOrElse(false) }
        )

        if (sourceRootsIntersections.isEmpty()) return

        val intersectedSourceSets = mutableSetOf<String>().apply {
            sourceRootsIntersections.forEach { (s1Name, s2Name, _) ->
                add(s1Name)
                add(s2Name)
            }
        }

        error(
            """
            |Dokka cannot generate documentation for Android projects with multiple enabled variants that have common source roots.
            |Please suppress all variants except ONE via the following configuration:
            |dokka {
            |    dokkaSourceSets.configureEach {
            |        suppress.set(name != VARIANT_NAME)
            |    }
            |}
            |Where VARIANT_NAME could be one of the following: $intersectedSourceSets
            |For more information regarding the reasoning behind this restriction: https://github.com/Kotlin/dokka/issues/4472
            |Common source roots:
            |${
                sourceRootsIntersections.joinToString("\n") { (s1Name, s2Name, intersectedPaths) ->
                    "  '$s1Name' and '$s2Name' have common source roots (relative to project directory):\n${
                        intersectedPaths.joinToString("\n") {
                            "    - ${it.relativeTo(projectDir).invariantSeparatorsPath}"
                        }
                    }"
                }
            }""".trimMargin()
        )
    }

    /**
     * Dump the [DokkaConfiguration] JSON to a file ([dokkaConfigurationJsonFile]) for debugging
     * purposes.
     */
    private fun dumpDokkaConfigurationJson(
        dokkaConfiguration: DokkaConfiguration,
    ) {
        val destFile = dokkaConfigurationJsonFile.asFile.orNull ?: return
        destFile.parentFile.mkdirs()
        destFile.createNewFile()

        val compactJson = dokkaConfiguration.toPrettyJsonString()
        val json = jsonMapper.decodeFromString(JsonElement.serializer(), compactJson)
        val prettyJson = jsonMapper.encodeToString(JsonElement.serializer(), json)

        destFile.writeText(prettyJson)

        logger.info("[$path] Dokka Generator configuration JSON: ${destFile.toURI()}")
    }

    private fun createDokkaConfiguration(
        generationType: GeneratorMode,
        outputDirectory: File,
    ): DokkaConfiguration {

        val delayTemplateSubstitution = when (generationType) {
            GeneratorMode.Module -> true
            GeneratorMode.Publication -> false
        }

        val moduleOutputDirectories = generator.moduleOutputDirectories.toList()
        logger.info("[$path] got ${moduleOutputDirectories.size} moduleOutputDirectories: $moduleOutputDirectories")

        return dokkaParametersBuilder.build(
            spec = generator,
            delayTemplateSubstitution = delayTemplateSubstitution,
            outputDirectory = outputDirectory,
            moduleDescriptorDirs = moduleOutputDirectories,
            cacheDirectory = cacheDirectory.asFile.orNull,
        )
    }
}


private data class SourceRootIntersections(
    val s1Name: String,
    val s2Name: String,
    val intersectedPaths: Set<File>,
)

// based on SourceRootIndependentChecker
private fun detectSourceRootsIntersections(sourceSets: List<DokkaSourceSetSpec>): List<SourceRootIntersections> {
    fun Set<File>.normalize() = mapTo(mutableSetOf(), File::normalize)
    fun intersectOfNormalizedPaths(normalizedPaths: Set<File>, normalizedPaths2: Set<File>): Set<File> {
        val result = mutableSetOf<File>()
        for (p1 in normalizedPaths) {
            for (p2 in normalizedPaths2) {
                if (p1.startsWith(p2) || p2.startsWith(p1)) {
                    result.add(p1)
                    result.add(p2)
                }
            }
        }
        return result
    }

    fun intersect(paths: Set<File>, paths2: Set<File>): Set<File> {
        return intersectOfNormalizedPaths(paths.normalize(), paths2.normalize())
    }

    // no check in case there is only single source-set
    if (sourceSets.size <= 1) return emptyList()

    val intersections = mutableListOf<SourceRootIntersections>()
    for (i in sourceSets.indices) {
        for (j in i + 1 until sourceSets.size) {
            val intersection = intersect(sourceSets[i].sourceRoots.files, sourceSets[j].sourceRoots.files)
            if (intersection.isNotEmpty()) {
                intersections.add(
                    SourceRootIntersections(
                        s1Name = sourceSets[i].name,
                        s2Name = sourceSets[j].name,
                        intersectedPaths = intersection
                    )
                )
            }
        }
    }
    return intersections
}