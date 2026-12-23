/*
 * Copyright 2014-2026 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license.
 */

package org.jetbrains.kotlin.documentation.pages

import org.jetbrains.kotlin.documentation.KdClass
import org.jetbrains.kotlin.documentation.KdConstructor
import org.jetbrains.kotlin.documentation.KdElement
import org.jetbrains.kotlin.documentation.KdElementId
import org.jetbrains.kotlin.documentation.KdFragmentName
import org.jetbrains.kotlin.documentation.KdFunction
import org.jetbrains.kotlin.documentation.KdInheritedMember
import org.jetbrains.kotlin.documentation.KdModule
import org.jetbrains.kotlin.documentation.KdPackage
import org.jetbrains.kotlin.documentation.KdProperty
import org.jetbrains.kotlin.documentation.KdRefinedElement
import org.jetbrains.kotlin.documentation.KdTypealias

/**
 * What a page represents: one declaration in one fragment. The fragment belongs to the
 * reference, not to the page — expect and actual share the same id string across fragments
 * (`expectActualMappings`), and a single page represents them all.
 */
data class ElementRef(
    val fragment: KdFragmentName,
    val id: KdElementId,
)

enum class PageKind {
    MODULE,
    PACKAGE,
    CLASSLIKE,
    CALLABLE,
}

/**
 * The declaration-kind icon of a TOC row (F-200), ported from v1's `NavigationNodeIcon`.
 * Q-021 stays open — for now this is a renderer-side classification over the KDM element,
 * produced while the page tree is built. Java variants (`class`, `interface`, …) are not
 * produced: KDM carries no source language on the element, so everything gets the Kotlin
 * icon.
 */
enum class TocIcon(val fileName: String) {
    CLASS("class-kotlin.svg"),
    CLASS_KT("class-kotlin.svg"),
    ABSTRACT_CLASS("abstract-class-kotlin.svg"),
    ABSTRACT_CLASS_KT("abstract-class-kotlin.svg"),
    EXCEPTION("exception-class.svg"),
    INTERFACE("interface-kotlin.svg"),
    INTERFACE_KT("interface-kotlin.svg"),
    OBJECT("object.svg"),
    ENUM_CLASS("enum-kotlin.svg"),
    ENUM_CLASS_KT("enum-kotlin.svg"),
    ANNOTATION_CLASS("annotation-kotlin.svg"),
    ANNOTATION_CLASS_KT("annotation-kotlin.svg"),
    TYPEALIAS_KT("typealias-kotlin.svg"),
    FUNCTION("function.svg"),
    VAL("field-value.svg"),
    VAR("field-variable.svg"),
}

/**
 * One page of the site. [segments] are the URL path segments — the package name as-is,
 * declaration names after sanitize. [represents] holds every element the page stands for:
 * a member page of overloaded functions carries one ref per overload. [title] is the display
 * name for the TOC and `<h1>` — for a constructor it is the owning class's name.
 */
data class Page(
    val kind: PageKind,
    val segments: List<String>,
    val represents: List<ElementRef>,
    val title: String,
    /** Declaration-kind icon of the TOC row; null for module and package rows, as in v1. */
    val icon: TocIcon? = null,
    val children: List<Page> = emptyList(),
    val url: String = segments.joinToString("/", prefix = "/").let { path -> when {
        // The module page is the site root: segments are empty and the path is already "/".
        segments.isEmpty() -> "/"
        kind == PageKind.CALLABLE -> path
        // A package with no visible members is a flat `<name>.html` page in v1 (P-04),
        // not a directory — so no trailing slash and no `index.html`.
        kind == PageKind.PACKAGE && children.isEmpty() -> path
        else -> "$path/"
    } },
)

/** The whole site: one root page per module. The aggregate root (step 7) comes later. */
data class PageSet(
    val modules: List<Page>,
)

/**
 * Flat, sorted URL list, in the shape of `expected.txt`: pages rendered as `index.html`
 * become a trailing slash, member pages lose their extension.
 *
 * The trailing-slash rules live in [Page.url]; this function only walks the tree.
 * Percent-encoding is display-only (a browser shows `[37]` as `%5B37%5D`) and is not
 * applied here — file names on disk carry the raw segment.
 */
fun PageSet.urls(): List<String> = modules.flatMap { it.urls() }.sorted()

private fun Page.urls(): List<String> = listOf(url) + children.flatMap { it.urls() }

sealed interface PageDecision {
    data class Create(val pageKind: PageKind) : PageDecision
    data class Skip(val reason: String) : PageDecision
}

fun KdElement.pageDecision(): PageDecision = when (this) {
    is KdModule -> PageDecision.Create(PageKind.MODULE)
    is KdPackage -> PageDecision.Create(PageKind.PACKAGE)
    is KdClass -> PageDecision.Create(PageKind.CLASSLIKE)
    is KdTypealias -> PageDecision.Create(PageKind.CLASSLIKE)   // as in Dokka v1
    is KdFunction -> PageDecision.Create(PageKind.CALLABLE)
    is KdProperty -> PageDecision.Create(PageKind.CALLABLE)
    is KdConstructor -> PageDecision.Create(PageKind.CALLABLE)
    is KdRefinedElement -> PageDecision.Skip("page comes from $fragmentName")
    is KdInheritedMember -> PageDecision.Skip("lives on the page of $originalId")
}
