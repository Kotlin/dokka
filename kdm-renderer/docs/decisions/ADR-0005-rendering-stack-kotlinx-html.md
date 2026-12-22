# ADR-0005: Rendering stack is kotlinx.html in a single JVM process

- **Status:** accepted
- **Date:** 2026-12-22
- **Affects:** `stack-criteria.md` — gates K-01…K-08 and criteria K-10…K-16, K-20…K-26, K-30…K-36, K-40…K-44 (evaluation record; no parity requirement changes)
- **Resolves:** Q-031, Q-033 (mooted), Q-036, Q-042
- **Related:** Q-030, Q-034 (keep the gate record formal), Q-035 (sharpened), Q-040, Q-041 (narrowed to (a)/(b)), Q-050–Q-053 (follow-up questions)

## Context

The constraints are fixed in `stack-criteria.md` § 1: generation runs on the user's
machine, inside Gradle/Maven/CLI; Node.js cannot be assumed or shipped; the output is
static files; React was *desirable, not mandatory* — team expertise and `resc-ui` reuse
were the pull. The pipeline sketch in `kdm-integration-into-kbt.md` proposed page JSON
consumed by a React app, rendered to static HTML either by Node.js or by GraalJS
(40–60 MB of jars) inside the JVM process.

The presentation model (`presentation-model.sketch.kt`, ADR-0004) is stack-agnostic by
construction: meaning-tagged nodes, links resolved Kotlin-side, order fixed Kotlin-side.
Nothing in it requires React — which is evidence that the KDM → presentation seam
survives a stack change, and is not an argument for any particular stack.

v1 Dokka renders HTML with kotlinx.html plus FreeMarker templates, and ships
interactivity (search, platform tabs, theme) as static JS assets — precedent K-53.

## Options

| Option | Pros | Cons |
|---|---|---|
| A — React via GraalJS, in-process | team expertise (K-30); `resc-ui` reuse (K-35); Vite dev loop (K-31) | 40–60 MB of jars (K-08); needs JDK 17/21+ against a baseline of 8 (K-02); interpreted-engine throughput on thousands of pages (K-20); JS stack traces surface to users (K-25); npm transitives inside a build tool (K-51); `resc-ui` licence unconfirmed (Q-033) |
| B — React via Node.js at generation time | same as A | requires Node on the build machine — fails gate K-01 outright |
| C — kotlinx.html, static JS assets for interactivity | v1 precedent (K-53); whole pipeline typed Kotlin (K-34 free); no engine, no npm (K-32, K-51); determinism fully ours (K-07); diagnostics are Kotlin stack traces (K-25) | no component kit: a11y (K-12) and theming (K-16) hand-built; layout iteration needs a fixture-render tool (K-31); loses `resc-ui` (K-35) |
| D — template engine only (Mustache/FreeMarker) | simplest override story | logic-less templates re-create the presentation model in a worse language |
| E — build-once SPA + prerendered shell | client richness | two rendering paths; the parity surface doubles (K-33) |

## Decision

HTML is produced by **kotlinx.html** (option C), in the **same JVM process** as the rest
of generation. No JavaScript engine runs at generation time.

Binding sub-decisions:

1. **One process, one task.** The `generateHtml` task runs the whole pipeline. Stages
   exchange in-memory objects; no intermediate files cross the stage boundary at runtime.
2. **Two stages, distinct models, one artifact.** Stage 1 (existing `kdm-pages`):
   KDM → presentation model — page set and URLs, reverse indices (ADR-0001), resolved
   links (ADR-0003), member groups, signature tokens (ADR-0004). Stage 2 (new module,
   working name `kdm-html`): presentation model → HTML pages + bundled assets. The stages
   are separate *source* modules, because they change for different reasons — model
   changes vs design changes. They are **not** separate published artifacts: two
   published modules would make the presentation format de facto public.
3. **The presentation format is the renderer's private contract** (answers Q-042). It
   carries no compatibility guarantees and can change with any release. Presentation JSON
   is written only for debugging and snapshot tests, never as the interchange between
   tasks.
4. **Interactivity stays client-side**, shipped as static JS assets, as in v1: search,
   platform tabs, filter, theme; code highlighter per Q-049. Where those assets come
   from is Q-051.
5. **If klibs.io ever renders pages, it prerenders with this same code on its backend**
   (Q-041 option (a)). Client-side rendering from KDM or the presentation model is out.

## Consequences

**Makes easy.** One language and toolchain end to end; type safety across the whole
boundary (K-34 for free). No npm in Dokka's CI, lockfiles, or the shipped artifact
(K-32, K-51). No per-platform native binaries (K-03). Byte-determinism is fully ours:
ordering is fixed Kotlin-side and no engine intervenes (K-07). Failure diagnostics are
Kotlin stack traces (K-25). v1's rendering code, templates and tests are reference
material in the same language (K-53). The `resc-ui` licence question (Q-033) goes away.

**Makes hard.** Components, accessibility (K-12) and theming (K-16) are hand-built with
no kit — K-30/K-35 flip, and Q-035 sharpens: the view layer is Kotlin, so the long-term
owner is Kotlin-side by construction. Layout iteration needs a fixture-render tool
(K-31, Q-052). The v1 template-override mechanism (FreeMarker + `<dokka-template-command>`,
K-41) has no automatic replacement (Q-050). Third-party `CustomNode`s need a
name → renderer registry (Q-053, an input to Q-004).

**Forecloses.** React and `resc-ui` component reuse; an SPA built from the same view code
(K-44, Q-036); a shared TS view layer; JS-engine-based generation, unless this ADR is
superseded.

**Conditional.** The rejection of option A rests on K-02 (JDK baseline 8, Q-030) and
K-08 (40–60 MB, pending Q-034 numbers). If the baseline moves to 17/21+ *and* the size
budget accepts tens of MB, those gates stop eliminating A. Re-evaluation then follows
the spike protocol (`stack-criteria.md` § 12) with measured evidence — not this ADR's
argument.

## Follow-ups

- [ ] Create the `kdm-html` module; wire both stages behind one entry point.
- [ ] Fill the gate matrix in `stack-criteria.md` for A-01/A-02 (done alongside this ADR).
- [ ] Move Q-030…Q-036 into `questions.md` and add Q-050–Q-053 (done alongside this ADR).
- [ ] Confirm Q-030 and Q-034 with their owners, so the K-02/K-08 gate record is formal.
- [ ] Fixture-render dev tool (Q-052) — needed before layout work starts.
- [ ] Decide the template/asset override mechanism (Q-050) before parity work on O-04/F-121.
- [ ] Prototype the `CustomNode` renderer registry (Q-053) — input to Q-004.
