# ADR-0004: Presentation-model signatures are meaning-tagged token lists

- **Status:** accepted
- **Date:** 2026-12-22
- **Affects:** E-003, E-031; F-060, F-065 (presentation layer only — parity requirements unchanged)
- **Resolves:** — (settled during presentation-model design; no registry question existed)
- **Related:** Q-042 (presentation format as the renderer's private contract), Q-014 / KT-88346 (documentation form), G-07 (structured types — already in KDM)

## Context

Signatures appear in two places: the signature block of a page (E-003) and the rows of
member lists (E-031). F-060 already requires that rendering works from *structured*
types, "not a pre-rendered string" — the same question reappears one level up, in the
presentation model handed to the React renderer: in what shape does a signature cross
that boundary?

What Dokka v1 does: `KotlinSignatureProvider` builds the signature by hand out of
`Text` nodes, each tagged with a `TokenStyle` (Keyword, Punctuation, Function,
Operator, Annotation, Number, String, Boolean, Constant). `TokenStyle` is a
*highlight* vocabulary — the HTML renderer maps it onto PrismJS CSS classes
(`span.token.keyword`). Spacing is part of the node text (`keyword("fun ")`,
`operator(": ")`).

The presentation model has a standing rule: a node carries meaning, not layout. That
rules out highlight classes as the primary tag, but keeps the v1 evidence that a token
list is viable in practice.

Current prototype state (`kdm-renderer/kdm-pages/src/main/kotlin/Presentation.kt`):
`Signature(tokens: List<SigToken>)` exists, filled minimally (keyword + linked name);
full parsing is the next step, verified against the `uitest.signature` showcase.

## Options

| Option | Pros | Cons |
|---|---|---|
| A — pre-rendered string | simplest; zero UI logic | React cannot style pieces, cannot link types, cannot tell name from parameter; the same rationale F-060 rejects at the KDM level |
| B — flat token + role enum | TS side is a plain object per token; concatenation is the whole contract; roles carry meaning | role vocabulary must be curated; token text mixes content and spacing |
| C — sealed token hierarchy | most type-safe in Kotlin | union types + a switch per token on the TS side; ceremony for the smallest unit in the model |
| D — structured declaration (modifiers, params, return type as fields) | most information preserved | duplicates what KDM already carries; the UI would assemble prose — layout decisions leak back into React |

## Decision

A signature in the presentation model is a flat token list, **B**:

```
Signature(tokens: List<SigToken>)
SigToken(text: String, role: SigTokenRole, link: String? = null)
```

Binding sub-decisions:

1. **Roles carry meaning, not highlighting.** Eight roles, grounded in the
   `uitest.signature` showcase: KEYWORD (`class`, `fun`), MODIFIER (`suspend`,
   `operator`, `noinline`), ANNOTATION (`@Foo`), NAME, PARAMETER, TYPE, LITERAL
   (`"hello"`, `0`), PUNCT. v1's `Punctuation`/`Operator` split is merged into PUNCT;
   it can be split again if the UI needs it. New roles are an additive change.
2. **Rendering is concatenation, nothing else.** The UI concatenates token texts in
   order; spacing lives inside the texts (v1 precedent: `keyword("fun ")`). No
   spacing or joining rules in React. The trailing-space risk is invisible-only —
   a flattening check (`tokens.joinToString("") == expected`) keeps it honest.
3. **The declaration name is linked; type links are deferred.** `link` is set only
   on the NAME token, pointing at the declaration's own page. Links from TYPE
   tokens wait for reference resolution (F-061 / Q-013) — the same deferral the
   prototype applies everywhere.
4. **`MemberEntry.name` duplicates the NAME token deliberately.** The plain field is
   for search and sorting; the token carries the linked display name. Different
   consumers, different fields.
5. **Row documentation is the full KDoc, not an excerpt.** `MemberEntry.documentation:
   DocBlock?` carries the whole documentation; showing it whole or shortened is a UI
   decision. v1 cuts to a brief in the row (E-031) — the cut moves from the model to
   the UI. The field is `null` while the model carries no documentation (no
   placeholder text); `DocBlock` holds a markdown string as an interim shape until
   Q-014 / KT-88346 settles the real form.

## Consequences

**Makes easy.** The React side renders a row in one map over tokens; a new role or
token needs no contract change. Golden tests flatten to a string and diff against v1
output directly. Nothing here constrains KDM — the decision composes with the
private-contract stance of Q-042.

**Makes hard.** Token text is no longer pure content — it carries spacing, so tooling
that trims whitespace can silently corrupt a signature (mitigated by the flattening
check). The role vocabulary is closed: every piece of a signature must map to a
role, or the vocabulary grows. PUNCT is coarser than v1 — a UI wanting v1's exact
PrismJS classes cannot recover the Punctuation/Operator distinction from today's
roles.

**Forecloses.** Pre-rendered signature strings in the presentation format.

## Follow-ups

- [ ] Full signature parse from KDM — modifiers, annotations, type parameters, value
      parameters with default values, receiver, return type; primary-constructor
      parameters and supertypes for classes — verified against the v1 rows of
      `uitest.signature`. The agreed next prototype step.
- [ ] Links from TYPE tokens, once F-061 / Q-013 lands.
- [ ] Flattening check, added when golden tests exist.
- [ ] Registry: no row tracks the presentation format itself — covered by Q-042's
      "private contract" answer, which stays open.
