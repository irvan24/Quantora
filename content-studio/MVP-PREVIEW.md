# Learn MVP preview

The four original lessons remain in place. The other 44 lessons are short draft first passes, with original examples and three quiz questions each. The independent reviewer sampled source applicability and recalculated quantitative examples across the new batch. Follow-up fixes added targeted quiz examples, corrected the WACC/cash-flow distinction and supplied narrower institutional references. Full lesson-by-lesson sign-off on the final revision is pending.

Keep the preview on a local development server with `LEARN_DRAFT_PREVIEW=true`. The current loader returns no studio materials outside that mode. Publishing approved content later requires a separate content release step. The initial reading estimates reflect the current short draft text.

Subject folders have a `subject.json` manifest. Module manifests specify subject, difficulty, order and ordered lesson IDs. Stable lesson IDs, slugs, Markdown headings, glossary references, source ledger, revision and editorial status travel with each lesson. The canonical reader URL is `/learn/{subject}/{module}/{lesson}`. Future ingestion can read approved `lesson.md` files, strip visual comments and exclude the trailing knowledge-check section. Quiz answers and editorial files are separate.

A reading checkpoint reflects scroll position. A submitted quiz attempt stores its score and marks the lesson completed regardless of score. Completion records participation and does not measure mastery. Submit another attempt to retake the quiz. Scores are computed in the local preview and reported to the backend; they are not an authoritative certification.
