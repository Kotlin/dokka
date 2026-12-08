/*
 * Copyright 2014-2024 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license.
 */
package org.jetbrains.dokka.gradle.adapters

import com.android.build.api.variant.AndroidComponentsExtension
import com.android.build.gradle.BaseExtension
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.file.FileCollection
import org.gradle.api.file.RegularFile
import org.gradle.api.logging.Logging
import org.gradle.api.model.ObjectFactory
import org.gradle.api.provider.Provider
import org.gradle.api.provider.ProviderFactory
import org.gradle.api.provider.SetProperty
import org.gradle.kotlin.dsl.apply
import org.gradle.kotlin.dsl.getByType
import org.gradle.kotlin.dsl.setProperty
import org.jetbrains.dokka.gradle.DokkaBasePlugin
import org.jetbrains.dokka.gradle.DokkaExtension
import org.jetbrains.dokka.gradle.engine.parameters.KotlinPlatform
import org.jetbrains.dokka.gradle.internal.InternalDokkaGradlePluginApi
import org.jetbrains.dokka.gradle.internal.PluginIds
import java.io.File
import javax.inject.Inject

/**
 * Discovers Android Gradle Plugin specific configuration and uses it to configure Dokka.
 *
 * This is an internal Dokka plugin and should not be used externally.
 * It is not a standalone plugin, it requires [DokkaBasePlugin] is also applied.
 */
@InternalDokkaGradlePluginApi
abstract class AndroidAdapter @Inject constructor(
    private val objects: ObjectFactory,
) : Plugin<Project> {

    override fun apply(project: Project) {
        logger.info("applied ${this::class} to ${project.path}")

        val dokkaExtension = project.extensions.getByType<DokkaExtension>()

        val androidExt = AndroidExtensionWrapper(project) ?: return

        dokkaExtension.dokkaSourceSets.configureEach dss@{

            classpath.from(
                androidExt.bootClasspath()
            )

            if ((agpMajorVersion(currentAgpVersion) ?: 0) >= 9) {
                // Lower AGP versions are bugged and return too many src dirs
                // https://issuetracker.google.com/issues/461736989
                // which triggers https://github.com/Kotlin/dokka/issues/3701
                //
                // So only collect source dirs from AGP for 9+.
                // For lower AGP versions DGP can collect src dirs from KotlinSourceSets.
                sourceRoots.from(
                    androidExt.sourceDirectories(this@dss.name)
                )

                basedOnAndroidVariant.set(
                    androidExt.isBasedOnAndroidVariant(this@dss.name)
                )
            }

            classpath.from(
                analysisPlatform.map { analysisPlatform ->
                    when (analysisPlatform) {
                        KotlinPlatform.AndroidJVM ->
                            AndroidClasspathCollector(
                                androidExt = androidExt,
                                sourceSetName = this@dss.name,
                                objects = objects,
                            )

                        else ->
                            objects.fileCollection()
                    }
                }
            )
        }
    }

    @InternalDokkaGradlePluginApi
    companion object {

        /**
         * Apply [AndroidAdapter] a single time to [project], regardless of how many AGP plugins are applied.
         */
        internal fun applyTo(project: Project) {
            PluginIds.android.forEach { pluginId ->
                project.pluginManager.withPlugin(pluginId) {
                    project.pluginManager.apply(AndroidAdapter::class)
                }
            }
        }

        private val currentAgpVersion: String by lazy {
            // com.android.Version is defined in `com.android.tools:common`,
            // but AGP7 doesn't declare it as a dependency.
            // If it's missing, fallback to the deprecated `com.android.builder.model.Version`.
            // This can be simplified when AGP8 is the minimum supported version.

            // A missing class throws NoClassDefFoundError, which is a LinkageError, not an Exception.
            try {
                com.android.Version.ANDROID_GRADLE_PLUGIN_VERSION
            } catch (_: LinkageError) {
                null
            } catch (_: Exception) {
                null
            } ?: try {
                com.android.builder.model.Version.ANDROID_GRADLE_PLUGIN_VERSION
            } catch (_: LinkageError) {
                null
            } catch (_: Exception) {
                null
            }
            ?: "not-found"
        }
    }
}


private val logger = Logging.getLogger(AndroidAdapter::class.java)


/**
 * Get the major version of an AGP version, e.g. `9` for `9.0.0-alpha01`.
 *
 * @returns `null` if the major version could not be determined.
 */
internal fun agpMajorVersion(agpVersion: String): Int? =
    agpVersion.substringBefore('.').toIntOrNull()


/** Create a [AndroidExtensionWrapper] */
private fun AndroidExtensionWrapper(
    project: Project
): AndroidExtensionWrapper? {
    try {
        val androidComponents = project.findAndroidComponentsExtension()
        if (androidComponents != null) {
            return AndroidExtensionWrapper.forAndroidComponents(
                androidComponents = androidComponents,
                providers = project.providers,
                objects = project.objects,
            )
        }
    } catch (ex: Exception) {
        logger.warn("AndroidExtensionWrapper: could not find AndroidComponentsExtension", ex)
    }

    return null
}


/**
 * Wrap the Android extension so that Dokka can still access the configuration names without
 * caring about the AGP version in use.
 */
private interface AndroidExtensionWrapper {

    fun variantsCompileClasspath(
        sourceSetName: String,
    ): Provider<FileCollection>

    /**
     * Get the `android.jar` for the current project.
     */
    fun bootClasspath(): Provider<List<File>>

    fun sourceDirectories(
        sourceSetName: String
    ): Provider<FileCollection>

    /**
     * To have a better, Android-specific error, [DokkaGenerateTask][org.jetbrains.dokka.gradle.tasks.DokkaGenerateTask]
     * requires knowledge if the source-set is based on Android variant, which could be provided only by AGP.
     *
     * See [org.jetbrains.dokka.gradle.engine.parameters.DokkaSourceSetSpec.basedOnAndroidVariant]
     * for more information on why we need it.
     */
    fun isBasedOnAndroidVariant(
        sourceSetName: String
    ): Provider<Boolean>

    companion object {

        fun forAndroidComponents(
            androidComponents: AndroidComponentsExtension<*, *, *>,
            providers: ProviderFactory,
            objects: ObjectFactory,
        ): AndroidExtensionWrapper {
            return object : AndroidExtensionWrapper {
                private val androidVariants: SetProperty<AndroidVariantInfo> =
                    objects.setProperty(AndroidVariantInfo::class)
                        .collectFrom(androidComponents)

                /**
                 * Need to double-wrap with [Provider] because AGP will only
                 * compute the boot classpath after the compilation options have been finalized.
                 * Otherwise, AGP throws `IllegalStateException: targetCompatibility is not yet finalized`.
                 * https://issuetracker.google.com/issues/461382865
                 */
                private val bootClasspath: Provider<Provider<List<RegularFile>>> =
                    providers.provider {
                        androidComponents
                            .sdkComponents
                            .bootClasspath
                    }

                /** Fetch all compilation-classpath files used by all variants. */
                override fun variantsCompileClasspath(
                    sourceSetName: String,
                ): Provider<FileCollection> {
                    return androidVariants.map { androidVariants ->
                        val collector = objects.fileCollection()
                        androidVariants
                            .filter { it.name == sourceSetName }
                            .forEach { variant ->
                                collector.from(variant.compileClasspath)
                            }
                        collector
                    }
                }

                override fun bootClasspath(): Provider<List<File>> {
                    return bootClasspath.flatMap { bootClasspath ->
                        bootClasspath.map { contents ->
                            contents.map(RegularFile::getAsFile)
                        }
                    }
                }

                override fun sourceDirectories(
                    sourceSetName: String,
                ): Provider<FileCollection> {
                    return androidVariants.map { androidVariants ->
                        val allSources = objects.fileCollection()
                        androidVariants
                            .filter { it.name == sourceSetName }
                            .forEach { variant ->
                                variant.kotlinSources?.let {
                                    allSources.from(it)
                                }
                                variant.javaSources?.let {
                                    allSources.from(it)
                                }
                            }
                        allSources
                    }
                }

                override fun isBasedOnAndroidVariant(sourceSetName: String): Provider<Boolean> {
                    return androidVariants.map { androidVariants ->
                        androidVariants.any { it.name == sourceSetName }
                    }
                }
            }
        }
    }
}


/**
 * A utility for determining the classpath of an Android compilation.
 *
 * It's important that this class is separate from [AndroidAdapter]. It must be separate
 * because it uses Android Gradle Plugin classes (like [BaseExtension]). Were it not separate, and
 * these classes were present in the function signatures of [AndroidAdapter], then when
 * Gradle tries to create a decorated instance of [AndroidAdapter] it will throw an
 * exception if the project does not have the Android Gradle Plugin applied, because the AGP
 * classes will be missing.
 */
private object AndroidClasspathCollector {

    operator fun invoke(
        sourceSetName: String,
        androidExt: AndroidExtensionWrapper,
        objects: ObjectFactory,
    ): FileCollection {
        val compilationClasspath = objects.fileCollection()

        compilationClasspath.from({ androidExt.variantsCompileClasspath(sourceSetName) })

        return compilationClasspath
    }
}
