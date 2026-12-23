/*
 * Copyright 2014-2026 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license.
 */

package org.jetbrains.kotlin.documentation.pages

import kotlinx.html.FlowContent
import kotlinx.html.HTMLTag
import kotlinx.html.a
import kotlinx.html.body
import kotlinx.html.details
import kotlinx.html.div
import kotlinx.html.h1
import kotlinx.html.h2
import kotlinx.html.head
import kotlinx.html.header
import kotlinx.html.html
import kotlinx.html.main
import kotlinx.html.meta
import kotlinx.html.nav
import kotlinx.html.span
import kotlinx.html.stream.appendHTML
import kotlinx.html.style
import kotlinx.html.summary
import kotlinx.html.title
import kotlinx.html.unsafe
import java.io.File

/**
 * Stage 2 of the pipeline (ADR-0005): presentation model -> static HTML pages.
 *
 * The chrome copies v1's DOM and CSS values (measured in `40-page-anatomy.md` against the
 * `ui-showcase` reference): a dark `header.navigation` bar, a 280px `sidebar` with a flat
 * `toc--part` tree indented by `data-nesting-level`, and a centered `main-content` column —
 * gray `tableheader` bars over bordered `table-row` cards, signatures in monospace
 * `symbol` chips. No JS: the TOC is rendered inline into every page, fully expanded, so a
 * page reads with JS disabled (the Q-032 working assumption); `<wbr>` marks camel-hump
 * word breaks (F-201). Interactivity (hover, collapse, search) is out for now.
 *
 * The presentation model carries root-absolute urls ("/org.example/-foo/Foo/"); the
 * renderer relativizes them per page, the way v1 uses `pathToRoot`, so the site works
 * from `file://` too.
 */
class HtmlRenderer(private val outDir: File) {

    fun render(pageSet: PageSet, presentation: Map<String, List<ContentNode>>) {
        outDir.deleteRecursively()
        outDir.mkdirs()
        pageSet.modules.forEach { root ->
            renderPage(root, root, presentation)
        }
    }

    private fun renderPage(page: Page, root: Page, presentation: Map<String, List<ContentNode>>) {
        val nodes = presentation[page.url].orEmpty()
        write(page, root, nodes)
        page.children.forEach { renderPage(it, root, presentation) }
    }

    /**
     * The file a page writes, mirroring the v1 shapes (P-02..P-11):
     * containers get `<dir>/index.html`, member pages `<dir>/<name>.html`,
     * a childless package a flat `<name>.html` (P-04), the module root `index.html`.
     */
    private fun Page.filePath(): List<String> = when {
        kind == PageKind.CALLABLE -> segments.dropLast(1) + "${segments.last()}.html"
        kind == PageKind.PACKAGE && children.isEmpty() -> listOf("${segments.last()}.html")
        else -> segments + "index.html"
    }

    /** `../` repeated to the output root, v1's `pathToRoot`. */
    private fun Page.pathToRoot(): String = "../".repeat(filePath().dropLast(1).size)

    /**
     * A root-absolute presentation url ("/a/b/", "/a/b/name") made relative to [current].
     * A trailing slash means a directory (its `index.html`); anything else is a member
     * page or a flat package page, both written as `<name>.html` — the extension is part
     * of the file name, not of the page url, so it is added here.
     */
    private fun href(current: Page, url: String): String {
        val rel = url.removePrefix("/")
        val pathToRoot = current.pathToRoot()
        return when {
            rel.isEmpty() -> pathToRoot + "index.html"
            rel.endsWith("/") -> pathToRoot + rel
            else -> pathToRoot + rel + ".html"
        }
    }

    private fun write(page: Page, root: Page, nodes: List<ContentNode>) {
        val rel = page.filePath()
        val file = File(outDir, rel.joinToString("/"))
        file.parentFile.mkdirs()

        val html = StringBuilder().appendHTML(prettyPrint = false).html {
            head {
                meta(charset = "utf-8")
                title { +page.title }
                // Raw, not text: the CSS holds `>` selectors, which text content
                // would escape to `&gt;` and break.
                style("text/css") { unsafe { raw(CSS) } }
            }
            body {
                div("root") {
                    // C-06: the dark bar with the library name.
                    header("navigation") {
                        a(href(page, root.url), classes = "library-name--link") { +root.title }
                    }
                    div("container") {
                        asideToc(root, page)
                        main("main-content") {
                            nodes.forEach { node -> contentNode(node, page) }
                        }
                    }
                }
            }
        }
        file.writeText(html.toString())
    }

    // ---- table of contents (C-01) ----

    /**
     * The sidebar TOC. Indentation is cumulative: the `toc` container starts at 40px
     * and every nested part adds 24px — the same numbers v1 gets from its flat
     * `data-nesting-level` rules. Branches collapse through native `<details>` (no JS):
     * only the path to the current page starts open, as in v1.
     *
     * Rows: as in v1, packages, classlikes, enum entries and top-level callables appear;
     * constructors and class members do not — they live on their owner's page. The row
     * layout is `chevron + text`, with the collapse chevron on the left (leaf rows carry
     * a blank of the same width, so the texts align); the declaration-kind icon (F-200)
     * is classified into [Page.icon] but not rendered yet.
     */
    private fun FlowContent.asideToc(root: Page, current: Page) {
        nav("sidebar") {
            div("sidebar--inner") {
                div("toc") {
                    tocPart(root, current)
                }
            }
        }
    }

    /**
     * The rows a page contributes to the TOC: every package and classlike, plus
     * callables at top level only (their page's owner is a module or package).
     * Constructors and class members owe no TOC row — see [asideToc].
     */
    private fun Page.tocRows(): List<Page> = children.filter { child ->
        child.kind == PageKind.PACKAGE || child.kind == PageKind.CLASSLIKE ||
            (child.kind == PageKind.CALLABLE && (kind == PageKind.MODULE || kind == PageKind.PACKAGE))
    }

    private fun FlowContent.tocPart(page: Page, current: Page) {
        val rowClass = if (page.url == current.url) "toc--row current" else "toc--row"
        div("toc--part") {
            val rows = page.tocRows()
            if (rows.isEmpty()) {
                div(rowClass) {
                    span("toc--chevron blank") { }
                    tocLink(page, current)
                }
            } else {
                details(classes = "toc--branch") {
                    if (page.url == current.url || current.url.startsWith(page.url)) {
                        attributes["open"] = "open"
                    }
                    summary(rowClass) {
                        span("toc--chevron")
                        tocLink(page, current)
                    }
                    rows.forEach { tocPart(it, current) }
                }
            }
        }
    }

    /** The link of a TOC row: the text. */
    private fun FlowContent.tocLink(page: Page, current: Page) {
        a(href(current, page.url), classes = "toc--link") {
            span("toc--text") { nameWithWbr(page.title) }
        }
    }

    /**
     * Camel-hump word breaks, as v1 inserts them: `Class<wbr>With<wbr>Such…` (F-201).
     * v1 splits only at a lowercase-to-uppercase boundary — `ClassKDocs` becomes
     * `Class|KDocs` and an all-caps `LONG_NAME` stays whole — so the regex looks behind
     * for a lowercase letter or digit. kotlinx.html has no typed `wbr` tag, hence the
     * raw markup.
     */
    private fun HTMLTag.nameWithWbr(name: String) {
        val humps = Regex("(?<=[a-z0-9])(?=[A-Z])").split(name).filter { it.isNotEmpty() }
        humps.forEachIndexed { i, hump ->
            if (i > 0) unsafe { raw("<wbr>") }
            +hump
        }
    }

    // ---- content nodes ----

    private fun FlowContent.contentNode(node: ContentNode, current: Page): Unit = when (node) {
        is Heading -> div("cover") {
            h1("cover") { tokens(node.signature, current) }
        }
        is Declaration -> div("symbol monospace") { tokens(node.signature, current) }
        is PackageList -> div("table") {
            node.packages.forEach { entry ->
                div("table-row") {
                    div("main-subrow") {
                        a(href(current, entry.url)) { +entry.name }
                    }
                }
            }
        }
        is MemberGroup -> {
            h2("tableheader") { +node.group.label() }
            div("table") {
                node.members.forEach { member ->
                    div("table-row") {
                        // v1's two-column member row: the linked name on the left,
                        // the signature chip on the right (E-031).
                        div("main-subrow keyValue") {
                            div { a(href(current, member.url)) { nameWithWbr(member.name) } }
                            div { div("symbol monospace") { tokens(member.signature, current) } }
                        }
                    }
                }
            }
        }
    }

    private fun FlowContent.tokens(signature: Signature, current: Page) {
        signature.tokens.forEach { token ->
            val classes = "token ${token.role.name.lowercase()}"
            val emit: HTMLTag.() -> Unit = if (token.role == SigTokenRole.NAME) {
                { nameWithWbr(token.text) }
            } else {
                { +token.text }
            }
            if (token.link != null) {
                a(href(current, token.link), classes = classes) { emit() }
            } else {
                span(classes) { emit() }
            }
        }
    }

    private fun MemberGroupKind.label(): String = when (this) {
        MemberGroupKind.CONSTRUCTORS -> "Constructors"
        MemberGroupKind.TYPES -> "Types"
        MemberGroupKind.ENTRIES -> "Entries"
        MemberGroupKind.COMPANION_PROPERTIES -> "Companion properties"
        MemberGroupKind.COMPANION_FUNCTIONS -> "Companion functions"
        MemberGroupKind.PROPERTIES -> "Properties"
        MemberGroupKind.FUNCTIONS -> "Functions"
    }

    /**
     * v1's light theme, with the values measured in the reference site's stylesheets
     * (`styles/style.css`, `ui-kit/ui-kit.min.css`): colors, fonts, sizes, paddings and
     * the layout skeleton come from there verbatim; only the dark theme, hover states,
     * fonts shipped as files, and media queries are left out. Interactivity is out.
     */
    private val CSS = """
        :root {
            --default-font-family: Inter, system-ui, -apple-system, BlinkMacSystemFont, Segoe UI, Roboto, Oxygen, Ubuntu, Cantarell, Droid Sans, Helvetica Neue, Arial, sans-serif;
            --default-monospace-font-family: JetBrains Mono, SFMono-Regular, Consolas, Liberation Mono, Menlo, Courier, monospace;
            --color-background-nav: rgb(39, 40, 44);
            --color-text-dt: rgba(255, 255, 255, 0.96);
            --color-text: rgb(0, 0, 0);
            --color-b20: rgba(0, 0, 0, 0.2);
            --color-background-page: rgb(255, 255, 255);
            --color-background-code-block: rgba(25, 25, 28, 0.05);
            --link-color: rgb(15, 91, 153);
            --cd-keyword: rgb(0, 51, 179);
            --cd-punctuation: rgb(153, 153, 153);
            --cd-operator: rgb(154, 110, 58);
            --cd-function: rgb(0, 98, 122);
            --cd-number: rgba(135, 16, 148, 1);
            --navigation-highlight-color: rgba(39, 40, 44, 0.05);
            --border-color: rgba(39, 40, 44, 0.2);
            --sidebar-width: 280px;
            --content-max-width: 1128px;
            --default-font-size: 16px;
        }
        html { height: 100%; text-rendering: optimizeLegibility; -webkit-font-smoothing: antialiased; color: var(--color-text); }
        html, body { margin: 0; padding: 0; height: 100%; width: 100%; }
        body { background-color: var(--color-background-page); font-family: var(--default-font-family); font-size: var(--default-font-size); line-height: 24px; }
        a { color: var(--link-color); text-decoration: none; }

        /* layout: .root > header + .container > .sidebar + .main-content */
        .root { display: flex; flex-direction: column; min-height: 100%; }
        .navigation { align-items: center; background-color: var(--color-background-nav); box-sizing: border-box; color: var(--color-text-dt); display: flex; flex-wrap: nowrap; justify-content: flex-start; padding: 12px 24px; }
        .library-name--link { align-items: center; display: flex; height: 48px; font: 600 16px/24px var(--default-font-family); color: var(--color-text-dt); margin-right: 8px; white-space: nowrap; }
        .container { display: flex; flex: 1 1 auto; min-height: 0; }
        .main-content { box-sizing: border-box; margin-left: auto; margin-right: auto; max-width: var(--content-max-width); padding: 0 48px 72px; width: 100%; z-index: 0; }

        /* sidebar TOC: 400 13px/24px, items padded 8px 4px. Indent is cumulative:
           the container starts at 40px and each nested part adds 24px, matching
           v1's level-0 40px + 24px/level. v1 pins the pane with a JS resizer;
           sticky does it without JS. */
        .sidebar { width: var(--sidebar-width); flex-shrink: 0; border-right: 1px solid var(--border-color); box-sizing: border-box; overflow-y: auto; position: sticky; top: 0; height: 100vh; align-self: flex-start; }
        .sidebar--inner { padding: 12px 0; }
        .toc { font: 400 13px/24px var(--default-font-family); color: var(--color-text); padding-left: 40px; box-sizing: border-box; }
        .toc--part, .toc--row { box-sizing: border-box; }
        details.toc--branch > .toc--part { padding-left: 24px; }
        .toc--row { align-items: center; display: flex; position: relative; }
        .toc--link { box-sizing: border-box; color: inherit; padding: 8px 4px 8px 0; flex: 1 1 auto; min-width: 0; }
        .toc--text { word-break: break-word; }
        .toc--row.current > .toc--link { background-color: var(--navigation-highlight-color); font-weight: 600; }

        /* branch toggling: native <details>, the marker swapped for a chevron at the
           left of the text; leaf rows carry a blank so the texts stay aligned */
        summary.toc--row { list-style: none; cursor: pointer; }
        summary.toc--row::-webkit-details-marker { display: none; }
        .toc--chevron { width: 24px; height: 24px; flex-shrink: 0; display: flex; align-items: center; justify-content: center; }
        .toc--chevron::before { content: ""; width: 7px; height: 7px; margin-top: -4px; border-right: 2px solid var(--color-text); border-bottom: 2px solid var(--color-text); transform: rotate(45deg); }
        .toc--chevron.blank::before { content: none; }
        details.toc--branch:not([open]) > .toc--row .toc--chevron::before { transform: rotate(-45deg); margin-top: -1px; }

        /* page heading: 600 44px/44px, 48px above, 24px below (E-002) */
        h1.cover { display: block; font: 600 44px/44px var(--default-font-family); margin: 48px 0 24px; }

        /* member groups (E-030, E-031): a gray header bar, then bordered rows */
        h2.tableheader { background-color: var(--color-background-code-block); border: 1px solid var(--color-b20); border-style: solid solid none; font: 600 16px/24px var(--default-font-family); margin: 0; padding: 7px 16px; }
        .table { display: flex; flex-direction: column; margin-bottom: 32px; }
        .table-row { background-color: var(--color-background-page); border: 1px solid var(--color-b20); border-style: solid solid none; display: flex; flex-direction: column; padding: 16px 16px 15px; }
        .table-row:last-of-type { border-bottom: 1px solid var(--color-b20); }
        .main-subrow { display: flex; flex-direction: row; flex-wrap: wrap; padding: 0; }
        .keyValue { display: grid; grid-gap: 16px; align-items: baseline; }
        .keyValue > div:first-child { word-break: break-word; }

        /* signature chips (E-003): gray rounded block, JetBrains Mono 15.5px/24px */
        .symbol.monospace { background-color: var(--color-background-code-block); border-radius: 4px; box-sizing: border-box; display: block; font: 400 15.5px/24px var(--default-monospace-font-family); overflow: auto; padding: 12px 16px; position: relative; white-space: pre-wrap; word-break: break-word; }
        .main-content > .symbol.monospace { margin-top: 8px; }

        /* tokens: the ui-kit code colors (prism.css variables) */
        .token.keyword, .token.modifier, .token.annotation { color: var(--cd-keyword); }
        .token.name { color: var(--cd-function); }
        .token.parameter { color: var(--color-text); }
        .token.punct { color: var(--cd-punctuation); }
        .token.type { color: var(--link-color); }
        .token.literal { color: var(--cd-number); }
    """.trimIndent()
}
