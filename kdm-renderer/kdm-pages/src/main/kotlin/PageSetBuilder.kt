/*
 * Copyright 2014-2026 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license.
 */

package org.jetbrains.kotlin.documentation.pages

import org.jetbrains.kotlin.documentation.KdClass
import org.jetbrains.kotlin.documentation.KdClassKind
import org.jetbrains.kotlin.documentation.KdClassLikeType
import org.jetbrains.kotlin.documentation.KdConstructor
import org.jetbrains.kotlin.documentation.KdElement
import org.jetbrains.kotlin.documentation.KdElementId
import org.jetbrains.kotlin.documentation.KdFragment
import org.jetbrains.kotlin.documentation.KdFunction
import org.jetbrains.kotlin.documentation.KdInheritedMember
import org.jetbrains.kotlin.documentation.KdModality
import org.jetbrains.kotlin.documentation.KdModule
import org.jetbrains.kotlin.documentation.KdPackage
import org.jetbrains.kotlin.documentation.KdProperty
import org.jetbrains.kotlin.documentation.KdRefinedElement
import org.jetbrains.kotlin.documentation.KdTypealias

class PageSetBuilder {

    fun buildPageSet(fragment: KdFragment): PageSet =
        PageSet(
            fragment.elements.entries
                .mapNotNull { (id, element) -> (element as? KdModule)?.let { id to it } }
                .ifEmpty { error("no modules in ${fragment.name}") }
                .mapNotNull { (id, module) ->
                    buildPage(fragment, id, module, parentSegments = emptyList(), enumEntries = fragment.enumEntryIds(), ownerName = null)
                }
        )
}

/**
 * The ids of enum-entry properties: a property owned by an `enum class` whose type is that
 * same enum class. Entries are full classlike pages in v1 (P-07: `…/-<enum>/-o-n-e/index.html`),
 * so the builder upgrades them from CALLABLE to CLASSLIKE.
 */
private fun KdFragment.enumEntryIds(): Set<KdElementId> =
    elements.entries
        .mapNotNull { (id, element) -> (element as? KdClass)?.takeIf { it.classKind == KdClassKind.ENUM_CLASS }?.let { id to it } }
        .flatMap { (classId, cls) ->
            cls.declarations.mapNotNull { childId ->
                val child = elements[childId] as? KdProperty ?: return@mapNotNull null
                if ((child.type as? KdClassLikeType)?.classLikeId == classId) childId else null
            }
        }
        .toSet()

private fun KdElement.urlSegment(parentSegments: List<String>): String = when (this) {
    is KdModule -> name
    is KdPackage -> name
    is KdClass -> identifierToFilename(name)
    is KdTypealias -> identifierToFilename(name)
    is KdFunction -> identifierToFilename(name)
    is KdProperty -> identifierToFilename(name)
    is KdConstructor -> parentSegments.last()
    is KdRefinedElement -> error("unreachable: skipped before naming")
    is KdInheritedMember -> error("unreachable: skipped before naming")
}

private fun KdElement.nameForTitle(ownerName: String?): String = when (this) {
    is KdConstructor -> ownerName ?: error("constructor $this without an owning class")
    is KdModule -> name
    is KdPackage -> name
    is KdClass -> name
    is KdTypealias -> name
    is KdFunction -> name
    is KdProperty -> name
    is KdRefinedElement -> error("unreachable: skipped before naming")
    is KdInheritedMember -> error("unreachable: skipped before naming")
}

private fun buildPage(
    fragment: KdFragment,
    id: KdElementId,
    element: KdElement,
    parentSegments: List<String>,
    enumEntries: Set<KdElementId>,
    ownerName: String?,
): Page? =
    when (val decision = element.pageDecision()) {
        is PageDecision.Skip -> {
            println("  skip $id: ${decision.reason}")
            null
        }
        is PageDecision.Create -> {
            // The module page is the site root: no segment of its own, so a single-module
            // site matches a v1 single-module site (root index.html = the module page).
            val segments = if (element is KdModule) parentSegments
                else parentSegments + element.urlSegment(parentSegments)
            // An enum entry gets a full classlike page (P-07), not a callable page.
            val kind = if (id in enumEntries) PageKind.CLASSLIKE else decision.pageKind
            Page(
                kind = kind,
                segments = segments,
                represents = listOf(ElementRef(fragment = fragment.name, id = id)),
                title = element.nameForTitle(ownerName),
                icon = element.tocIcon(id, enumEntries),
                children = buildChildPages(fragment, element, segments, enumEntries, childOwnerName = (element as? KdClass)?.name),
            )
        }
    }

/**
 * The TOC icon of a page, ported from v1's `NavigationDataProvider.chooseNavigationIcon`.
 * Constructors never appear in the TOC, so they get none. The Java variants are not
 * produced — see [TocIcon].
 */
private fun KdElement.tocIcon(id: KdElementId, enumEntries: Set<KdElementId>): TocIcon? = when {
    this is KdModule || this is KdPackage || this is KdConstructor -> null
    id in enumEntries -> TocIcon.ENUM_CLASS_KT
    this is KdTypealias -> TocIcon.TYPEALIAS_KT
    this is KdFunction -> TocIcon.FUNCTION
    this is KdProperty -> if (isMutable) TocIcon.VAR else TocIcon.VAL
    this is KdClass -> when (classKind) {
        KdClassKind.ENUM_CLASS -> TocIcon.ENUM_CLASS_KT
        KdClassKind.ANNOTATION_CLASS -> TocIcon.ANNOTATION_CLASS_KT
        KdClassKind.INTERFACE -> TocIcon.INTERFACE_KT
        KdClassKind.OBJECT -> TocIcon.OBJECT
        KdClassKind.CLASS -> when {
            isThrowableSupertype() -> TocIcon.EXCEPTION
            modality == KdModality.ABSTRACT -> TocIcon.ABSTRACT_CLASS_KT
            else -> TocIcon.CLASS_KT
        }
    }
    else -> null
}

/**
 * v1's `isException` rests on the analysis-time `ExceptionInSupertypes` extra: it knows the
 * whole supertype chain. KDM carries no supertypes for classes outside the analyzed module
 * (`kotlin/Exception` itself is not in the fragment), so the transitive walk is impossible
 * here and this checks the direct supertypes only — a heuristic, not parity. A model gap
 * worth a row in `60-model-gaps.md` if the icon distinction matters.
 */
private fun KdClass.isThrowableSupertype(): Boolean =
    superTypes.any { type ->
        val id = (type as? KdClassLikeType)?.classLikeId?.value ?: return@any false
        id.endsWith("/Throwable") || id.endsWith("/Exception")
    }

/**
 * Sibling pages under one container. Callables that sanitize to the same segment — the six
 * `overload` functions, several constructors of one class — share a single page in v1
 * (`overload.html`), so their refs merge into one [Page.represents] list, kept at the position
 * of the first occurrence. Container pages never merge: same-named classlikes cannot be
 * siblings in one package.
 */
private fun buildChildPages(
    fragment: KdFragment,
    element: KdElement,
    segments: List<String>,
    enumEntries: Set<KdElementId>,
    childOwnerName: String?,
): List<Page> {
    /** The container axis — the only thing we descend by. Never by fragment.elements.values. */
    val pages = element.childIds().mapNotNull { childId ->
        val child = fragment.elements[childId]
            ?: error("no element for $childId (child of ${element.javaClass.simpleName}) in ${fragment.name}")
        buildPage(fragment, childId, child, segments, enumEntries, childOwnerName)
    }
    val merged = mutableListOf<Page>()
    for (page in pages) {
        val clash = merged.indexOfFirst { it.kind == PageKind.CALLABLE && it.segments == page.segments }
        if (page.kind == PageKind.CALLABLE && clash >= 0) {
            merged[clash] = merged[clash].let { it.copy(represents = it.represents + page.represents) }
        } else {
            merged.add(page)
        }
    }
    return merged
}

/** The container axis — the only thing we descend by. Never by fragment.elements.values. */
private fun KdElement.childIds(): List<KdElementId> = when (this) {
    is KdModule -> packages
    is KdPackage -> declarations
    is KdClass -> declarations
    is KdTypealias -> emptyList()
    is KdFunction -> emptyList()
    is KdProperty -> emptyList()
    is KdConstructor -> emptyList()
    is KdRefinedElement -> emptyList()
    is KdInheritedMember -> emptyList()
}
