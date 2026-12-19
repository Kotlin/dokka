/*
 * Copyright 2014-2024 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license.
 */
package org.jetbrains.dokka.gradle.internal

import org.gradle.api.*
import org.gradle.api.artifacts.Configuration
import org.gradle.api.artifacts.Dependency
import org.gradle.api.artifacts.ProjectDependency
import org.gradle.api.attributes.Attribute
import org.gradle.api.attributes.AttributeContainer
import org.gradle.api.model.ObjectFactory
import org.gradle.api.plugins.ExtensionAware
import org.gradle.api.plugins.ExtensionContainer
import org.gradle.api.provider.Provider
import org.gradle.api.services.BuildService
import org.gradle.api.services.BuildServiceParameters
import org.gradle.api.services.BuildServiceRegistry
import org.gradle.api.services.BuildServiceSpec
import org.gradle.api.specs.Spec
import org.gradle.api.tasks.TaskProvider
import org.gradle.kotlin.dsl.*
import org.gradle.util.GradleVersion
import org.jetbrains.dokka.gradle.engine.plugins.DokkaPluginParametersBaseSpec
import kotlin.reflect.KClass
import kotlin.reflect.jvm.jvmName


/**
 * Mark this [Configuration] as one that should be used to declare dependencies in
 * [Project.dependencies] block.
 *
 * Declarable Configurations should be extended by [resolvable] and [consumable] Configurations.
 *
 * ```
 * isCanBeResolved = false
 * isCanBeConsumed = false
 * isCanBeDeclared = true
 * ```
 */
internal fun Configuration.declarable() {
    isCanBeResolved = false
    isCanBeConsumed = false
    canBeDeclared(true)
    setInvisibleIfSupported()
}


/**
 * Mark this [Configuration] as one that will be consumed by other subprojects.
 *
 * ```
 * isCanBeResolved = false
 * isCanBeConsumed = true
 * isCanBeDeclared = false
 * ```
 */
internal fun Configuration.consumable() {
    isCanBeResolved = false
    isCanBeConsumed = true
    canBeDeclared(false)
    setInvisibleIfSupported()
}


/**
 * Mark this [Configuration] as one that will consume artifacts from other subprojects (also known as 'resolving')
 *
 * ```
 * isCanBeResolved = true
 * isCanBeConsumed = false
 * isCanBeDeclared = false
 * ```
 */
internal fun Configuration.resolvable() {
    isCanBeResolved = true
    isCanBeConsumed = false
    canBeDeclared(false)
    setInvisibleIfSupported()
}


/**
 * Enable/disable [Configuration.isCanBeDeclared] only if it is supported by the
 * [CurrentGradleVersion]
 *
 * This function should be removed when the minimal supported Gradle version is 8.2.
 */
@Suppress("UnstableApiUsage")
private fun Configuration.canBeDeclared(value: Boolean) {
    if (CurrentGradleVersion >= "8.2") {
        isCanBeDeclared = value
    }
}

private val gradle9 = GradleVersion.version("9.0.0")

internal fun Configuration.setInvisibleIfSupported() {
    if (GradleVersion.current() < gradle9) {
        isVisible = false
    }
}

/** Shortcut for [GradleVersion.current] */
internal val CurrentGradleVersion: GradleVersion
    get() = GradleVersion.current()


/** Compare a [GradleVersion] to a [version]. */
internal operator fun GradleVersion.compareTo(version: String): Int =
    compareTo(GradleVersion.version(version))


/** Invert the result of a [Spec] predicate */
internal operator fun <T> Spec<T>.not(): Spec<T> = Spec<T> { !this@not.isSatisfiedBy(it) }


/**
 * Convert a project path to a relative path.
 *
 * E.g. `:x:y:z:my-cool-subproject` → `x/y/z/my-cool-subproject`.
 *
 * Used for [org.jetbrains.dokka.gradle.DokkaExtension.modulePath].
 * The path has to be unique per module - using the project path is a useful way to achieve this.
 */
internal fun Project.pathAsFilePath(): String = path
    .removePrefix(GradleProjectPath.SEPARATOR)
    .replace(GradleProjectPath.SEPARATOR, "/")


/**
 * Apply some configuration to a [Task] using
 * [configure][org.gradle.api.tasks.TaskContainer.configure],
 * and return the same [TaskProvider].
 */
internal fun <T : Task> TaskProvider<T>.configuring(
    block: Action<T>
): TaskProvider<T> = apply { configure(block) }


internal fun <T> NamedDomainObjectContainer<T>.maybeCreate(
    name: String,
    configure: T.() -> Unit,
): T = maybeCreate(name).apply(configure)


/**
 * Create a new [NamedDomainObjectContainer], using
 * [org.gradle.kotlin.dsl.domainObjectContainer]
 * (but [T] is `reified`).
 *
 * @param[factory] an optional factory for creating elements
 * @see org.gradle.kotlin.dsl.domainObjectContainer
 */
internal inline fun <reified T : Any> ObjectFactory.domainObjectContainer(
    factory: NamedDomainObjectFactory<T>? = null
): NamedDomainObjectContainer<T> =
    if (factory == null) {
        domainObjectContainer(T::class)
    } else {
        domainObjectContainer(T::class, factory)
    }


/**
 * Create a new [ExtensiblePolymorphicDomainObjectContainer], using
 * [org.gradle.kotlin.dsl.polymorphicDomainObjectContainer]
 * (but [T] is `reified`).
 *
 * @see org.gradle.kotlin.dsl.polymorphicDomainObjectContainer
 */
internal inline fun <reified T : Any> ObjectFactory.polymorphicDomainObjectContainer()
        : ExtensiblePolymorphicDomainObjectContainer<T> =
    polymorphicDomainObjectContainer(T::class)


/**
 * Add an extension to the [ExtensionContainer], and return the value.
 *
 * Adding an extension is especially useful for improving the DSL in build scripts when [T] is a
 * [NamedDomainObjectContainer].
 * Using an extension will allow Gradle to generate
 * [type-safe model accessors](https://docs.gradle.org/current/userguide/kotlin_dsl.html#kotdsl:accessor_applicability)
 * for added types.
 *
 * ([name] should match the property name. This has to be done manually. I tried using a
 * delegated-property provider, but then Gradle can't introspect the types properly, so it fails to
 * create accessors).
 */
internal inline fun <reified T : Any> ExtensionContainer.adding(
    name: String,
    value: T,
): T {
    add<T>(name, value)
    return value
}


/** Create a new [DokkaPluginParametersContainer] instance. */
internal fun ObjectFactory.dokkaPluginParametersContainer(): DokkaPluginParametersContainer {
    val container = polymorphicDomainObjectContainer<DokkaPluginParametersBaseSpec>()
    container.whenObjectAdded {
        // workaround for https://github.com/gradle/gradle/issues/24972
        (container as ExtensionAware).extensions.add(name, this)
    }
    return container
}


/**
 * Creates a new [Attribute] of the given name with a type of [String].
 *
 * @see Attribute.of
 */
@JvmName("StringAttribute")
internal fun Attribute(
    name: String
): Attribute<String> =
    Attribute.of(name, String::class.java)


internal val ArtifactTypeAttribute: Attribute<String> = Attribute("artifactType")


internal fun AttributeContainer.artifactType(value: String) {
    attribute(ArtifactTypeAttribute, value)
}


/**
 * Get all [Attribute]s as a [Map] (helpful for debug printing)
 */
internal fun AttributeContainer.toMap(): Map<Attribute<*>, Any?> =
    keySet().associateWith { getAttribute(it) }


internal fun AttributeContainer.toDebugString(): String =
    toMap().entries.joinToString { (k, v) -> "$k[name:${k.name}, type:${k.type}, type.hc:${k.type.hashCode()}]=$v" }


/**
 * Get an [Attribute] from an [AttributeContainer].
 *
 * (Nicer Kotlin accessor function).
 */
internal operator fun <T : Any> AttributeContainer.get(key: Attribute<T>): T? {
    // first, try the official way
    val value = getAttribute(key)
    if (value != null) {
        return value
    }

    // Failed to get attribute using official method, which might have been caused by a Gradle bug
    // https://github.com/gradle/gradle/issues/28695
    // Attempting to check...

    // Quickly check that any attribute has the same name.
    // (There's no point in checking further if no names match.)
    if (keySet().none { it.name == key.name }) {
        return null
    }

    val actualKey = keySet()
        .firstOrNull { candidate -> candidate.name == key.name && candidate.matchesTypeOf(key) }
        ?: return null

    error(
        """
          Gradle failed to fetch attribute from AttributeContainer, even though the attribute is present.
          Please report this error to Gradle https://github.com/gradle/gradle/issues/28695
            Requested attribute: $key ${key.type} ${key.type.hashCode()}
            Actual attribute: $actualKey ${actualKey.type} ${actualKey.type.hashCode()}
            All attributes: ${toDebugString()}
            Gradle Version: $CurrentGradleVersion
        """.trimIndent()
    )
}

/** Leniently check if [Attribute.type]s are equal, avoiding [Class.hashCode] classloader differences. */
private fun Attribute<*>.matchesTypeOf(other: Attribute<*>): Boolean {
    val thisTypeId = this.typeId() ?: return false
    val otherTypeId = other.typeId() ?: return false
    return thisTypeId == otherTypeId
}

/**
 * An ID for [Attribute.type] that is stable across different classloaders.
 *
 * Workaround for https://github.com/gradle/gradle/issues/28695.
 */
private fun Attribute<*>.typeId(): String? =
    type.toString().ifBlank { null }


/**
 * Registers a service, named by the [jvmName] of [serviceClass].
 *
 * @param[classLoaderScoped] If `true`, register a new service with a new name, suffixed with the value of [ClassLoader.hashCode],
 * to avoid issues related to Gradle classloaders isolation.
 *
 * See
 * - https://github.com/gradle/gradle/issues/17559
 * - https://github.com/JetBrains/kotlin/blob/96205cabfdb14a5aa5b1f0127871cee9c09aaef9/libraries/tools/kotlin-gradle-plugin/src/common/kotlin/org/jetbrains/kotlin/gradle/utils/gradleUtils.kt#L29-L35
 * @see [BuildServiceRegistry.registerIfAbsent]
 * @see [PluginFeaturesService.Params.primaryService]
 */
internal fun <T : BuildService<P>, P : BuildServiceParameters> BuildServiceRegistry.registerIfAbsent(
    serviceClass: KClass<T>,
    classLoaderScoped: Boolean = false,
    configureAction: Action<BuildServiceSpec<P>> = Action {},
): Provider<T> {
    val serviceName =
        if (classLoaderScoped) {
            "${serviceClass.jvmName}_${serviceClass.java.classLoader.hashCode()}"
        } else {
            serviceClass.jvmName
        }
    return registerIfAbsent(serviceName, serviceClass, configureAction)
}

/**
 * Suffix tag to indicate that a [Configuration] is internal, and is intended for users.
 *
 * Dokka has a lot of Configurations, so this helps with deciphering which Configuration to use in
 * a build scripts `dependencies {}` block.
 */
internal const val INTERNAL_CONF_NAME_TAG = "~internal"


/**
 * Dependencies on the other projects that the configuration named [configurationName] depends on,
 * including those it inherits from the configurations it extends.
 *
 * Each dependency is created from the project path alone.
 * A requested capability, attribute, or target configuration selects a compiled artifact,
 * and would not match a Dokka Module variant.
 *
 * Returns an empty list if the configuration does not exist.
 */
internal fun Project.projectDependenciesOf(configurationName: String): List<Dependency> {
    val thisPath = path
    return configurations.findByName(configurationName)
        ?.allDependencies
        ?.withType<ProjectDependency>()
        .orEmpty()
        .map { it.projectPath() }
        .filter { it != thisPath }
        .distinct()
        .map { dependencies.project(mapOf("path" to it)) }
}

/** [ProjectDependency.getPath] was added in Gradle 8.11. */
private fun ProjectDependency.projectPath(): String =
    if (CurrentGradleVersion >= "8.11") {
        path
    } else {
        @Suppress("DEPRECATION")
        dependencyProject.path
    }


internal const val INTERNAL_CONF_DESCRIPTION_TAG = "[Internal Dokka Configuration]"


/**
 * Get the root project name.
 *
 * This function will try to be compatible with
 * [Isolated Projects](https://docs.gradle.org/current/userguide/isolated_projects.html).
 */
internal fun Project.rootProjectName(): String {
    return when {
        CurrentGradleVersion >= "8.8" -> {
            @Suppress("UnstableApiUsage")
            isolated.rootProject.name
        }

        else -> {
            rootProject.name
        }
    }
}


/**
 * Determine if the project is the root project.
 *
 * This function will try to be compatible with
 * [Isolated Projects](https://docs.gradle.org/current/userguide/isolated_projects.html).
 */
internal fun Project.isRootProject(): Boolean {
    return when {
        CurrentGradleVersion >= "8.8" ->
            @Suppress("UnstableApiUsage")
            isolated == isolated.rootProject

        else ->
            this == rootProject
    }
}
