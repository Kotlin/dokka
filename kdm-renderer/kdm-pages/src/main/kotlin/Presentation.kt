/*
 * Copyright 2014-2026 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license.
 */

package org.jetbrains.kotlin.documentation.pages

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.jetbrains.kotlin.documentation.KdClass
import org.jetbrains.kotlin.documentation.KdClassKind
import org.jetbrains.kotlin.documentation.KdClassLikeType
import org.jetbrains.kotlin.documentation.KdConstructor
import org.jetbrains.kotlin.documentation.KdDefinitelyNotNullType
import org.jetbrains.kotlin.documentation.KdDynamicType
import org.jetbrains.kotlin.documentation.KdElement
import org.jetbrains.kotlin.documentation.KdElementId
import org.jetbrains.kotlin.documentation.KdErrorUnionType
import org.jetbrains.kotlin.documentation.KdFlexibleType
import org.jetbrains.kotlin.documentation.KdFragment
import org.jetbrains.kotlin.documentation.KdFunction
import org.jetbrains.kotlin.documentation.KdFunctionalType
import org.jetbrains.kotlin.documentation.KdInheritedMember
import org.jetbrains.kotlin.documentation.KdModality
import org.jetbrains.kotlin.documentation.KdModule
import org.jetbrains.kotlin.documentation.KdPackage
import org.jetbrains.kotlin.documentation.KdProperty
import org.jetbrains.kotlin.documentation.KdRefinedElement
import org.jetbrains.kotlin.documentation.KdType
import org.jetbrains.kotlin.documentation.KdTypeParameter
import org.jetbrains.kotlin.documentation.KdTypeParameterType
import org.jetbrains.kotlin.documentation.KdTypeProjection
import org.jetbrains.kotlin.documentation.KdTypeVariance
import org.jetbrains.kotlin.documentation.KdTypealias
import org.jetbrains.kotlin.documentation.KdValueParameter

/**
 * Presentation model: page content ready to be handed to the HTML renderer.
 *
 * Built on the Kotlin side from KDM and the page tree ([Page]).
 * Serialized with [PJson] using the `kind` discriminator, like KDM — see KdJson.
 *
 * Rule: a node describes meaning, not layout. The overview shape of the whole
 * vocabulary is `docs/presentation-model.sketch.kt`; this file is the real
 * vocabulary, growing step by step from the `models/{jvm,kmp}/model.json` data
 * and the current reference. When a type appears here, its sketch is obsolete.
 */
@Serializable
sealed interface ContentNode

/**
 * The `<h1>` of a page. For member pages it is the bare name (E-002); for classlike,
 * module and package pages the signature builder decides — a classlike heading is the
 * full class signature (`class ClassKDocs<T : Any?>`).
 */
@Serializable
@SerialName("heading")
data class Heading(
    val signature: Signature,
) : ContentNode

/**
 * One signature block of the declaration(s) the page stands for (E-003). A page of
 * merged overloads carries one of these per overload.
 */
@Serializable
@SerialName("declaration")
data class Declaration(
    val signature: Signature,
) : ContentNode

/**
 * The module page (P-02, `/jvm/`) carries a list of packages (E-036).
 *
 * Data: `MODULE:jvm` -> `packages`: 8 ids, each resolving to a `KdPackage`
 * with a `name` field. The row address is the url of the child package page
 * in the [Page] tree.
 *
 * Notes:
 *  - module documentation (F-044, includes) is absent from the jvm model;
 *    if it appears, it is a separate content node, not a field here;
 *  - the empty package (`emptypackage`, 0 declarations, P-04) is included in
 *    the list — filter it or not, open question Q-019;
 *  - platform badges on rows (E-036, fragment set) come at the kmp step.
 */
@Serializable
@SerialName("packageList")
data class PackageList(
    val packages: List<PackageEntry>,
) : ContentNode

/** One row of the package list on the module page. */
@Serializable
data class PackageEntry(
    /** Full package name: "org.jetbrains.dokka.uitest". */
    val name: String,
    /** Ready url of the package page: "/org.jetbrains.dokka.uitest/". */
    val url: String,
)

/**
 * A named group of member rows: the Constructors / Types / Entries / Properties /
 * Functions sections of a package or classlike page (E-030). Only non-empty groups
 * are built; how they are presented is a UI decision.
 *
 * Data: the declarations of the package or class — the child pages of the page.
 * The group comes from the element kind, the signature from the KDM element,
 * the address from the child page url.
 *
 * Notes:
 *  - a typealias goes into Types, as in Dokka v1;
 *  - the enum order of [MemberGroupKind] is the group order on the page (K-07),
 *    taken from the reference: Constructors, Types, Entries, Companion properties,
 *    Companion functions, Properties, Functions.
 */
@Serializable
@SerialName("memberGroup")
data class MemberGroup(
    val group: MemberGroupKind,
    val members: List<MemberEntry>,
) : ContentNode

/** Group kinds of a package or classlike page. The declaration order is the display order. */
enum class MemberGroupKind {
    CONSTRUCTORS,
    TYPES,
    ENTRIES,
    COMPANION_PROPERTIES,
    COMPANION_FUNCTIONS,
    PROPERTIES,
    FUNCTIONS,
}

/**
 * One row of a member group.
 *
 * [name] is plain, for search and sorting; the signature carries the linked display name.
 * [documentation] is the full KDoc of the declaration — same text as the member page shows;
 * whether to show it whole or shortened is a UI decision. Null until KDM carries docs.
 */
@Serializable
data class MemberEntry(
    /** Simple declaration name: "Foo", "printHello". */
    val name: String,
    /** Ready url of the member page: "/org.jetbrains.dokka.uitest/-foo/Foo/". */
    val url: String,
    /** How the declaration is shown: "fun <T> foo(bar: Int): String". */
    val signature: Signature,
    /** Full KDoc of the declaration; null until KDM carries documentation. */
    val documentation: DocBlock? = null,
)

/**
 * How a declaration is shown in a row or a page header: a list of meaning-tagged tokens.
 * Rendering is plain concatenation of [SigToken.text]; spacing lives in the texts, so the
 * UI makes no layout decisions. Links come later, with reference resolution — for now
 * only the declaration name links to its own page.
 */
@Serializable
data class Signature(
    val tokens: List<SigToken>,
)

/** One piece of a [Signature]. [role] carries the meaning; the UI maps it to style. */
@Serializable
data class SigToken(
    val text: String,
    val role: SigTokenRole,
    /** Url when the piece leads to a page; null for plain text. */
    val link: String? = null,
)

/**
 * Token roles, grounded in the `uitest.signature` showcase: KEYWORD (class, fun),
 * MODIFIER (suspend, operator, noinline), ANNOTATION (@Foo), NAME (Signature, invoke),
 * PARAMETER (firstParam), TYPE (SimpleKotlinClass, T), LITERAL ("hello", 0),
 * PUNCT (`( ) : , = < > . ->`).
 */
enum class SigTokenRole {
    KEYWORD,
    MODIFIER,
    ANNOTATION,
    NAME,
    PARAMETER,
    TYPE,
    LITERAL,
    PUNCT,
}

/**
 * Documentation text: the brief of a row, the full docs of a page, a package description.
 *
 * Interim shape: a markdown string, because KDM's `KdDocumentation` is itself a
 * placeholder (KT-88346). Replaced with the real KDM form when that lands.
 */
@Serializable
data class DocBlock(
    val markdown: String,
)

/** JSON format for the presentation model. The same `kind` discriminator as KDM,
 * so one rule reads both formats. */
val PJson: Json = Json {
    classDiscriminator = "kind"
    ignoreUnknownKeys = true
    prettyPrint = true
}

/**
 * Content of a single page of the [Page] tree.
 *
 * Data comes from KDM through `represents`: id from the ref -> element in [fragment].
 * Addresses come from the tree: a child page already has its url computed.
 */
fun buildContent(fragment: KdFragment, page: Page): List<ContentNode> = when (page.kind) {
    PageKind.MODULE -> {
        val entries = page.children.mapNotNull { child ->
            val element = child.represents.singleOrNull()?.let { fragment.elements[it.id] }
            (element as? KdPackage)?.let { PackageEntry(name = it.name, url = child.url) }
        }
        listOf(
            Heading(Signature(listOf(SigToken(page.title, SigTokenRole.NAME, link = null)))),
            PackageList(entries),
        )
    }
    PageKind.PACKAGE -> {
        val members = page.children.flatMap { child ->
            child.represents.mapNotNull { ref -> fragment.elements[ref.id] }
                .mapNotNull { element -> memberRow(element, child.url) }
        }
        listOf(Heading(Signature(listOf(SigToken(page.title, SigTokenRole.NAME))))) +
            memberGroups(members)
    }
    PageKind.CLASSLIKE -> {
        val element = fragment.elements[page.represents.single().id]
        // v1's h1 carries the bare name only (E-002); the full signature is a separate
        // block under it, like the Declaration nodes of a member page.
        val name = when (element) {
            is KdClass -> element.name
            is KdTypealias -> element.name
            is KdProperty -> element.name   // an enum entry (P-07)
            else -> page.title
        }
        val heading = Heading(Signature(listOf(SigToken(name, SigTokenRole.NAME))))
        val declaration = when (element) {
            is KdClass -> Declaration(classSignature(element))
            is KdTypealias -> Declaration(typealiasSignature(element))
            else -> null    // an enum entry shows its name only
        }
        // Enum entries are CLASSLIKE children, so the enum-class context reaches every row.
        val members = page.children.flatMap { child ->
            val childElements = child.represents.mapNotNull { ref -> fragment.elements[ref.id] }
            childElements.mapNotNull { childElement ->
                memberRow(childElement, child.url, owner = element, ownerId = page.represents.single().id)
            }
        }
        listOfNotNull(heading, declaration) + memberGroups(members)
    }
    PageKind.CALLABLE -> {
        val heading = Heading(Signature(listOf(SigToken(page.title, SigTokenRole.NAME))))
        val declarations = page.represents.mapNotNull { ref ->
            fragment.elements[ref.id]?.let { element ->
                Declaration(signatureOf(element, ownerName = page.title))
            }
        }
        listOf(heading) + declarations
    }
}

private fun memberGroups(members: List<Pair<MemberGroupKind, MemberEntry>>): List<ContentNode> =
    MemberGroupKind.entries.mapNotNull { kind ->
        members.filter { it.first == kind }.map { it.second }
            .takeIf { it.isNotEmpty() }
            ?.let { MemberGroup(group = kind, it) }
    }

/**
 * Group, entry or null when the element owes no row. The group order is [MemberGroupKind].
 * [owner]/[ownerId] carry the containing classlike — the constructor's class name and the
 * enum-entry test need them.
 */
private fun memberRow(
    element: KdElement,
    url: String,
    owner: KdElement? = null,
    ownerId: KdElementId? = null,
): Pair<MemberGroupKind, MemberEntry>? {
    val ownerClass = owner as? KdClass
    val isEnumEntry = ownerClass?.classKind == KdClassKind.ENUM_CLASS &&
        ((element as? KdProperty)?.type as? KdClassLikeType)?.classLikeId == ownerId
    val group: MemberGroupKind
    val signature: Signature
    when (element) {
        is KdConstructor -> {
            group = MemberGroupKind.CONSTRUCTORS
            signature = constructorSignature(element, className = ownerClass?.name ?: "?")
        }
        is KdClass -> {
            group = MemberGroupKind.TYPES
            signature = classSignature(element)
        }
        is KdTypealias -> {
            group = MemberGroupKind.TYPES
            signature = typealiasSignature(element)
        }
        is KdFunction -> {
            group = if (element.isCompanion) MemberGroupKind.COMPANION_FUNCTIONS else MemberGroupKind.FUNCTIONS
            signature = functionSignature(element)
        }
        is KdProperty -> {
            group = when {
                isEnumEntry -> MemberGroupKind.ENTRIES
                element.isCompanion -> MemberGroupKind.COMPANION_PROPERTIES
                else -> MemberGroupKind.PROPERTIES
            }
            signature = if (isEnumEntry) Signature(listOf(SigToken(element.name, SigTokenRole.NAME)))
            else propertySignature(element)
        }
        is KdModule, is KdPackage, is KdRefinedElement, is KdInheritedMember -> return null
    }
    val name = signature.tokens.lastOrNull { it.role == SigTokenRole.NAME }?.text ?: "?"
    return group to MemberEntry(name = name, url = url, signature = withNameLink(signature, url))
}

/** Links the first NAME token to the page — the only link resolution there is so far. */
private fun withNameLink(signature: Signature, url: String): Signature =
    Signature(signature.tokens.mapIndexed { i, token ->
        if (i == signature.tokens.indexOfFirst { it.role == SigTokenRole.NAME }) token.copy(link = url) else token
    })

/** The main signature of a page's own declaration (E-003). */
private fun signatureOf(element: KdElement, ownerName: String): Signature = when (element) {
    is KdClass -> classSignature(element)
    is KdTypealias -> typealiasSignature(element)
    is KdFunction -> functionSignature(element)
    is KdProperty -> propertySignature(element)
    is KdConstructor -> constructorSignature(element, className = ownerName)
    else -> error("unexpected declaration element type: $element")
}

private fun KdClassKind.keyword(): String = when (this) {
    KdClassKind.CLASS -> "class"
    KdClassKind.INTERFACE -> "interface"
    KdClassKind.OBJECT -> "object"
    KdClassKind.ENUM_CLASS -> "enum class"
    KdClassKind.ANNOTATION_CLASS -> "annotation class"
}

private fun keyword(text: String) = SigToken("$text ", SigTokenRole.KEYWORD)
private fun modifier(text: String) = SigToken("$text ", SigTokenRole.MODIFIER)
private fun punct(text: String) = SigToken(text, SigTokenRole.PUNCT)
private fun type(text: String) = SigToken(text, SigTokenRole.TYPE)

private fun classSignature(cls: KdClass): Signature {
    val modifiers = buildList {
        if (cls.isExternal) add(modifier("external"))
        if (cls.isFun) add(modifier("fun"))
        if (cls.isData) add(modifier("data"))
        if (cls.isValue) add(modifier("value"))
        when (cls.modality) {
            KdModality.ABSTRACT -> add(modifier("abstract"))
            KdModality.OPEN -> add(modifier("open"))
            KdModality.SEALED -> add(modifier("sealed"))
            else -> {}
        }
    }
    val keywordText = if (cls.classKind == KdClassKind.OBJECT && cls.isCompanion) "companion object" else cls.classKind.keyword()
    val tokens = modifiers +
        listOf(keyword(keywordText), SigToken(cls.name, SigTokenRole.NAME)) +
        typeParameterTokens(cls.typeParameters) +
        supertypeTokens(cls.superTypes)
    return Signature(tokens)
}

private fun typealiasSignature(alias: KdTypealias): Signature =
    Signature(
        listOf(keyword("typealias"), SigToken(alias.name, SigTokenRole.NAME)) +
            typeParameterTokens(alias.typeParameters) +
            listOf(punct(" = ")) + alias.underlyingType.tokens()
    )

private fun functionSignature(function: KdFunction): Signature {
    val modifiers = buildList {
        if (function.isSuspend) add(modifier("suspend"))
        if (function.isExternal) add(modifier("external"))
        if (function.isInline) add(modifier("inline"))
        if (function.isTailRec) add(modifier("tailrec"))
        if (function.isOperator) add(modifier("operator"))
        if (function.isInfix) add(modifier("infix"))
    }
    val receiver = function.extensionReceiverParameter?.type?.tokens()?.let { it + listOf(punct(".")) } ?: emptyList()
    val parameters = parameterListTokens(function.valueParameters)
    // v1 omits the return type of Unit-returning functions; keep that habit.
    val returnsUnit = (function.returnType as? KdClassLikeType)?.classLikeId == KdElementId("CLASS:kotlin/Unit") &&
        !(function.returnType as KdClassLikeType).isMarkedNullable
    val returnType = if (returnsUnit) emptyList() else listOf(punct(": ")) + function.returnType.tokens()
    return Signature(
        modifiers + listOf(keyword("fun")) + typeParameterTokens(function.typeParameters) +
            receiver + listOf(SigToken(function.name, SigTokenRole.NAME)) + parameters + returnType
    )
}

private fun propertySignature(property: KdProperty): Signature {
    val modifiers = buildList {
        if (property.constExpression != null) add(modifier("const"))
        if (property.isLateinit) add(modifier("lateinit"))
        if (property.isInline) add(modifier("inline"))
        if (property.isExternal) add(modifier("external"))
    }
    val receiver = property.extensionReceiverParameter?.type?.tokens()?.let { it + listOf(punct(".")) } ?: emptyList()
    return Signature(
        modifiers + listOf(keyword(if (property.isMutable) "var" else "val")) +
            typeParameterTokens(property.typeParameters) +
            receiver + listOf(SigToken(property.name, SigTokenRole.NAME)) +
            listOf(punct(": ")) + property.type.tokens()
    )
}

private fun constructorSignature(constructor: KdConstructor, className: String): Signature =
    Signature(
        listOf(SigToken(className, SigTokenRole.NAME)) + parameterListTokens(constructor.valueParameters)
    )

private fun parameterListTokens(parameters: List<KdValueParameter>): List<SigToken> =
    if (parameters.isEmpty()) listOf(punct("()"))
    else buildList {
        add(punct("("))
        parameters.forEachIndexed { i, parameter ->
            if (i > 0) add(punct(", "))
            if (parameter.isVararg) add(modifier("vararg"))
            if (parameter.isNoinline) add(modifier("noinline"))
            if (parameter.isCrossinline) add(modifier("crossinline"))
            add(SigToken(parameter.name, SigTokenRole.PARAMETER))
            add(punct(": "))
            addAll(parameter.type.tokens())
        }
        add(punct(")"))
    }

private fun typeParameterTokens(parameters: List<KdTypeParameter>): List<SigToken> =
    if (parameters.isEmpty()) emptyList()
    else buildList {
        add(punct("<"))
        parameters.forEachIndexed { i, parameter ->
            if (i > 0) add(punct(", "))
            parameter.variance?.let { variance ->
                add(keyword(if (variance == KdTypeVariance.IN) "in" else "out"))
            }
            add(SigToken(parameter.name, SigTokenRole.TYPE))
            if (parameter.isReified) add(modifier("reified"))
            if (parameter.upperBounds.isNotEmpty()) {
                add(punct(" : "))
                parameter.upperBounds.forEachIndexed { j, bound ->
                    if (j > 0) add(punct(" & "))
                    addAll(bound.tokens())
                }
            }
        }
        add(punct(">"))
    }

private fun supertypeTokens(superTypes: List<KdType>): List<SigToken> =
    if (superTypes.isEmpty()) emptyList()
    else buildList {
        add(punct(" : "))
        superTypes.forEachIndexed { i, supertype ->
            if (i > 0) add(punct(", "))
            addAll(supertype.tokens())
        }
    }

private fun typeArgumentTokens(projections: List<KdTypeProjection>): List<SigToken> =
    if (projections.isEmpty()) emptyList()
    else buildList {
        add(punct("<"))
        projections.forEachIndexed { i, projection ->
            if (i > 0) add(punct(", "))
            when (projection) {
                is KdTypeProjection.Invariant -> addAll(projection.type.tokens())
                is KdTypeProjection.In -> { add(keyword("in")); addAll(projection.type.tokens()) }
                is KdTypeProjection.Out -> { add(keyword("out")); addAll(projection.type.tokens()) }
                is KdTypeProjection.Star -> add(SigToken("*", SigTokenRole.LITERAL))
            }
        }
        add(punct(">"))
    }

/** A type as it is spelled in a signature: `Outer<A>.Inner`, `String?`, `(Int) -> Unit`. */
private fun KdType.tokens(): List<SigToken> = when (this) {
    is KdClassLikeType -> {
        val base = qualifiers.flatMapIndexed { i, qualifier ->
            (if (i > 0) listOf(punct(".")) else emptyList()) +
                listOf(type(qualifier.name)) + typeArgumentTokens(qualifier.typeArguments)
        }
        base + if (isMarkedNullable) listOf(punct("?")) else emptyList()
    }
    is KdFunctionalType -> {
        val prefix = if (isSuspend) listOf(keyword("suspend")) else emptyList()
        val receiver = receiverType?.let { (it as KdTypeProjection).tokens() + listOf(punct(".")) } ?: emptyList()
        prefix + receiver + listOf(punct("(")) +
            valueParameterTypes.flatMapIndexed { i, parameterType ->
                (if (i > 0) listOf(punct(", ")) else emptyList()) + parameterType.tokens()
            } +
            listOf(punct(") -> ")) + returnType.tokens() +
            if (isMarkedNullable) listOf(punct("?")) else emptyList()
    }
    is KdTypeParameterType -> listOf(type(name + if (isMarkedNullable) "?" else ""))
    is KdDynamicType -> listOf(type("dynamic"))
    is KdFlexibleType -> lowerBound.tokens() + listOf(punct("!"))
    is KdDefinitelyNotNullType -> original.tokens() + listOf(punct(" & Any"))
    is KdErrorUnionType -> primaryType.tokens()
}

private fun KdTypeProjection.tokens(): List<SigToken> = when (this) {
    is KdTypeProjection.Invariant -> type.tokens()
    is KdTypeProjection.In -> listOf(keyword("in")) + type.tokens()
    is KdTypeProjection.Out -> listOf(keyword("out")) + type.tokens()
    is KdTypeProjection.Star -> listOf(SigToken("*", SigTokenRole.LITERAL))
}
