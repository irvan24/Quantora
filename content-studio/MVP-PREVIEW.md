# Learn MVP preview

The Studio manifests contain 51 local draft lessons. The [34-unit beta proposal](curriculum/beta-curriculum-manifest.json) defines the intended teaching sequence. The other 17 routes are supplemental. Private preview currently renders the existing subject and module manifests in their configured order.

Enable `LEARN_DRAFT_PREVIEW=true` on a local development server to preview drafts. The standard loader accepts published content from a separately configured production root. Verify that the deployment uses only the intended released content. Human approval and explicit release authorization are pending for this beta.

Subject folders have a `subject.json` manifest. Module manifests specify subject, difficulty, order and ordered lesson IDs. Stable lesson IDs, slugs, Markdown headings, glossary references, source ledger, revision and editorial status travel with each lesson. The canonical reader URL is `/learn/{subject}/{module}/{lesson}`. Future ingestion can read approved `lesson.md` files, strip visual comments and exclude the trailing knowledge-check section. Quiz answers and editorial files are separate.

A reading checkpoint reflects scroll position. A submitted quiz attempt stores its score and marks the lesson completed regardless of score. Completion records participation and does not measure mastery. Submit another attempt to retake the quiz. Scores are computed in the local preview and reported to the backend; they are not an authoritative certification.
