# Sapios Learn Content Studio

This repository directory contains internal drafts. The local app can read these drafts through its opt-in development preview.

- [34-unit beta proposal](curriculum/beta-curriculum-manifest.json) and [global validation](curriculum/global-curriculum-validation.md)
- [Curriculum V1](curriculum/curriculum.md) and [historical MVP selection](curriculum/mvp.md)
- [Editorial workflow](policies/workflow.md), [compounding pilot brief](policies/pilot.md) and the existing [Sapios reliability policy](../AI_RELIABILITY_POLICY.md)
- [Source registry](sources/sources.md)
- [Glossary definitions](glossary/terms.json) and [glossary review](glossary/review.md)
- [Understanding Investing](courses/foundations/understanding-investing/overview.md)

The curriculum, source registry, workflow and pilot brief are snapshots of the supplied Sapios Learn skills pack. The compounding research dossier carries forward the existing pilot research. Its live reference checks are recorded alongside the lesson. The author's skill instructions stay in the supplied pack.

## Production workflow

1. Read the curriculum and policy. Document each material claim and worked example in `research.md` before drafting, then log the exact references in `sources.json`.
2. Write an original Markdown lesson with a worked example and a static practice exercise. Put three to five single-answer questions and explanations in `quiz.json`. Add a `VISUAL_PLACEHOLDER` comment only when it would help someone understand the concept.
3. Record identifiers, reading time, prerequisites and status in `metadata.json`. Reading times use 200 words per minute for the lesson alone, rounded up. Allow extra time for the exercise and quiz.
4. Send the five lesson files for review in a separate context. Record findings, the revision and the reviewed files' SHA-256 digests in `review.md`. A substantive correction requires a new review of the affected content. The module manifest records teaching order and links only to drafts.
5. Seek human approval of the reviewed revision, rights and release scope. Record the decision separately from the review verdict. Publication requires explicit approval.

The 34-unit beta proposal maps to established lesson IDs and three new draft IDs. The 17 supplemental routes keep their own lesson IDs and progress. Existing module manifests continue to control the private preview.

## Local application preview

From the repository root, start the usual local backend and database, then run
`cd frontend && LEARN_DRAFT_PREVIEW=true npm run dev -- --hostname 127.0.0.1`.
Sign in with a local account and open `/learn`. The development preview reads the
editorial files directly. The backend persists progress for the signed-in user
after Flyway applies the Learn migration. A quiz attempt completes a lesson
when all questions have been answered and the completion write succeeds.
Draft visibility requires the development preview. A separately configured production content root serves published content. The editorial approval process
above still applies.
