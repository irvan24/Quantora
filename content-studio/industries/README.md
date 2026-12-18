# Industry Foundation and Content

These six English profiles are Content Studio drafts. Each `profile.json` contains an immutable industry identifier, revision, language, the structured profile sections, and sources with claim locators and access dates. The [editorial workflow](../policies/workflow.md) applies to these profiles. The Industry-specific schema replaces lesson exercises, quizzes and progress fields, which are outside this milestone.

- [Semiconductors](semiconductors/profile.json)
- [Software](software/profile.json)
- [Banking](banking/profile.json)
- [REITs](reits/profile.json)
- [Retail](retail/profile.json)
- [Oil & Gas](oil-and-gas/profile.json)

## Application contract

`backend/src/main/resources/industries/registry.json` is the canonical taxonomy and issuer association list. It keeps the existing 11 sectors and assigns stable IDs and slugs to the six profiles. The sector directory reads the authenticated Industries API. It displays the registry's publication status and identifies sectors without profiles.

| Endpoint | Returns |
|---|---|
| `GET /api/industries` | All sectors and registered profiles with `DRAFT` or `PUBLISHED` status. |
| `GET /api/industries/{slug}` | Registry identity, sector ID, and structured content for an approved release. Drafts return metadata with null content. Unknown slugs return 404. |
| `GET /api/industries/{slug}/companies` | Curated associations present in the existing SEC catalog, with the issuer/listing identity and evidence. An absent catalog snapshot follows the existing 503 behavior. |

SIC describes an issuer's business for EDGAR and supports SEC filing-review assignments. It does not encode the whole business mix or identify a unique Sapio industry. One example per industry was verified against its EDGAR filing and business description. ConocoPhillips illustrates the distinction because the SEC filing index records petroleum refining as its SIC while the annual report describes an upstream exploration and production business. ExxonMobil’s filing was useful for the industry draft, but the live SEC ticker/exchange snapshot used for verification did not provide its exact XOM listing, so it was left out of the association set. Runtime resolution requires the exact CIK, ticker and exchange. Missing or changed listings are omitted. Ambiguous symbols have no company link. No broad SIC rule, provider fallback or new catalog job is involved. [SEC SIC code list](https://www.sec.gov/search-filings/standard-industrial-classification-sic-code-list)

## Source review and publication

The profiles use original paraphrases of the sources linked in each file. No reported figures, charts or excerpts are republished. Financial ratios are explained as analytical measures with limitations, and the texts avoid recommendations and predictions. The [independent editorial review](review.md) records the evidence, verdicts and exact revision 2 file digests. All six profiles are ready for human approval and remain unpublished.

After human approval and explicit release authorization for the reviewed revision, copy the exact approved JSON as `backend/src/main/resources/industries/published/{slug}.json`. Add the slug to `backend/src/main/resources/industries/publication.json` with `version`, `approvedBy`, ISO `approvedOn`, `reviewRef`, `releaseRef` and the file's lowercase `sha256`. Only releases matching registered identity, revision and digest are readable. The release manifest is empty in this milestone. Drafts are outside the backend classpath, and no indexing or runtime preview of draft prose was added.
