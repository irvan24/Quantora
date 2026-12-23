# Sapio Learn beta integration

19 December 2026 · local editorial preview · human approval pending

## Preview

Open [Learn on localhost](http://127.0.0.1:3259/learn). The running preview uses a workspace copy of the integrated frontend, the Sapio backend on loopback, and a disposable PostgreSQL database. The optional temporary demo login is `learn-preview@example.test` with password `Sapio-Local-Learn-34!`. Its records exist only in the disposable database. To restart against that backend, run `API_URL=http://127.0.0.1:3258 LEARN_DRAFT_PREVIEW=true npm run dev -- --webpack --hostname 127.0.0.1 --port 3259` from the frontend directory.

## Integration and checks

- The [validated manifest](beta-curriculum-manifest.json) controls the 9/10/7/8 core sequence, catalogue links, module grouping and counts, prerequisite links and cross-discipline navigation. Existing module manifests provide the canonical route locations and presentation metadata. Prerequisites and optional refreshers are visible links. The 17 supplemental routes appear separately and retain their original progress IDs.
- The existing reader renders reviewed Markdown, tables, financial formulas in the authored notation, glossary popovers, links, citations and quiz feedback. Four Nova teaching documents are available in preview. All 19 visual placeholders retain their original placement, type, purpose and description. They display a short label and keep the original static explanation or table alongside it.
- The focused Studio inventory test, frontend TypeScript and targeted lint checks passed. The inventory validates lesson and quiz identities, exact beta ordering metadata, prerequisites, source references, supplemental coverage and visual IDs without a fixed lesson count per module.
- Chrome verified a Core Learn count of 1/34 with a separate completed supplemental lesson, resuming a seeded 43% checkpoint, persisting a new checkpoint after reload, and preserving an older score of 2/3 when a new quiz attempt was submitted. Answer explanations and completion appeared in the reader, and a second test user had an empty server-side progress record.
- Chrome checked Investment Research ordering, the Valuation-to-Research transition and return link, glossary activation, a linked Nova dossier, formulas, source links, and wide table containment at 1440px and 390px in both themes. The Financial Statements and Valuation legacy pages still opened. The compounding legacy route continued to resolve through the existing conditional redirect.
- A separate instance with preview disabled withheld a core draft, a supplemental draft and the Nova case even when pointed at the Studio directory. The explicit preview has no reader-level Ask Sapio shortcut. Draft content status and the production knowledge-base ingestion configuration remain unchanged.

## Before release

Record human approval for the exact curriculum and source rights. Confirm the production content root, glossary visibility and permitted dataset availability, including live Economy, Company and Industry exercises. Complete assistive-technology and representative release-environment checks. Record separate publication authorization before activating any release or AI ingestion.
