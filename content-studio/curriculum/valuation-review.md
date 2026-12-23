# Valuation editorial and quantitative review

19 December 2026 · editorial verdict `pass` · human approval pending

## Lesson and assessment checks

Seven existing units were revised as revision 2 under the [beta sequence and lesson-ID crosswalk](valuation-beta.md). All seven lesson IDs and paths and 21 existing question IDs were preserved. The set includes 30 questions with explanations, four visual specifications with text or table equivalents, and a historical Microsoft EDGAR exercise using a hypothetical, explicitly identified quotation. Existing supplemental drafts and manifest routes are retained.

## Case and quantitative checks

The [Nova Technologies valuation case](nova-technologies-valuation.md) was independently rebuilt from the prior verified [FY2024–FY2026 financial dossier](nova-technologies.md) before the lessons used its numbers. The review matched historical multiples, five forecast years, WACC, terminal timing and reinvestment, cash/debt and options reconciliation, all nine sensitivity cells and the three scenarios. The historical accounting dossier’s reviewed hash remained unchanged. The case uses nominal euro year-end flows and a hypothetical opening 1 January 2027 valuation date. The options bridge is an exercise-value teaching approximation and omits option time value.

## Source and reuse rights checks

There are 27 consultation records across 20 distinct URLs in the seven lesson dossiers. Institutional and academic references support each claim map, including the NYU Stern valuation methods, SEC and EDGAR material, OpenStax and IAS 38. Original explanations and fictional figures are used. OpenStax preface conditions, SEC Government and EDGAR rights, and the IFRS Foundation’s copyright terms are documented. Damodaran’s materials are cited for factual methods without reproducing slides, tables or examples.

## Glossary and visual checks

Glossary revision 4 preserves prior term IDs and adds 19 terms. The four visual specs specify scenario, units and equivalent learner-readable arithmetic or tables. Lesson records below and per-lesson review files identify the exact reviewed content.

## Remaining approval and integration checks

Human review and approval of these exact drafts are pending. Application rendering, keyboard and mobile behavior, and live enrolled-user history were outside this editorial verification. The existing manifests continue to display supplemental material in draft preview. The repository ignores `HANDOFF.md` by default, so the handoff update is local. Publication requires explicit authorization.

## Independent case verification

# Independent quantitative verification — Nova Technologies valuation

19 December 2026 · Valuation draft · independent review verdict `pass`

Reviewed dossier SHA-256 `350b93b4326f2c549f0a8a1c2f0f5284f00649bf13f26d5d2ef50a5cec3202c3`. Reconstructed the values independently with exact rational arithmetic, taking historical inputs directly from the previously reviewed FY2024–FY2026 financial dossier (SHA-256 `3ba3fab2bfed3119d70b1e85b438778bc99c040fc1b1fffdcf147f1c22f3354f`). Compared the unrounded calculations to every annual forecast row and every valuation output at its displayed precision.

## Date, units and quoted multiples

The hypothetical opening quote on 1 January 2027 uses the close-of-FY2026 cash, debt and actual outstanding common shares. FY2026 revenue, earnings and EBITDA form the trailing flow denominators. Common book equity is the closing balance. Historical diluted EPS uses its fiscal-period denominator rather than the instantaneous share count. The €1.10 forward EPS is explicitly a separate assumption.

- Basic market capitalization is €15,000.00 thousand. Net debt is −€3,231.50 thousand and quoted common-share-based EV is €11,768.50 thousand. The separate option exercise-value adjustment is €300.00 thousand and adjusted EV is €12,068.50 thousand.
- Trailing diluted P/E 12.86×, trailing basic P/E 12.61×, trailing P/S 1.67×, book P/B 2.29×, trailing EV/EBITDA 5.35× and illustrative forward P/E 10.91× all match.
- Simple FCF is €659.50 thousand, 4.40% of common market capitalization. FY2026 unlevered FCFF is €745.00 thousand. The €85.50 thousand difference equals after-tax interest at the modeled rate. This reconciliation depends on the specific historical accounting and simplifying assumptions.
- The fictional peers’ EV/EBITDA ratios are 5.00×, 6.00× and 7.00×. Multiplying the median and endpoints by €2,200 thousand trailing EBITDA yields €13,200 thousand at the median and €11,000–€15,400 thousand across the input interval.

## Forecast, terminal value and option allocation

Verified all FY2027–FY2031 growth bases, operating margins, tax amounts, D&A, capex, closing working capital, year-on-year working-capital investment, FCFF and discount factors. FY2027 starts from working capital of €10.00 thousand and invests €90.80 thousand. Annual FCFF is €1,081.00, €1,320.48, €1,517.95, €1,658.84 and €1,777.10 thousand. WACC of 9.10% is the 80/20 weighted cost using debt after the stated 25% tax adjustment. It matches nominal euro operating cash flows.

FY2032 switches the working-capital investment to the 2.50% growth rate while retaining the FY2031 operating ratios. Recalculated FY2032 FCFF of €1,823.43 thousand supports €27,627.69 thousand of terminal value as of the end of FY2031. Discounting it five years gives €17,873.96 thousand. The explicit PV is €5,589.70 thousand, yielding EV of €23,463.66 thousand. The terminal period contributes 76.2% of EV. In all modeled cases WACC is greater than terminal growth.

Adding separately valued cash and subtracting the debt proxy gives €26,695.16 thousand pre-option equity. The exercise-only solution allocates €1,144.09 thousand to options and €25,551.08 thousand to outstanding common shares, yielding €20.44 per existing share. The count used in the allocation excludes the historical accounting dilution increment. The piecewise formula is continuous at the €9 exercise threshold. The worksheet treats the option claim as zero at or below that threshold while acknowledging that economic time value can still exist.

## Sensitivities and scenarios

All nine sensitivity cells recalculate the first terminal cash flow and discounting with the specified inputs. Scenario calculations apply the relevant complete growth and margin paths. They retain the same forecast tax, capex, D&A, working-capital and valuation-date bridge conventions.

| WACC | 1.50% terminal growth | 2.50% terminal growth | 3.50% terminal growth |
| --- | ---: | ---: | ---: |
| 8.10% | 24,297.08 | 27,808.63 | 32,846.93 |
| 9.10% | 20,971.35 | 23,463.66 | 26,846.08 |
| 10.10% | 18,422.74 | 20,265.75 | 22,667.24 |

| Case | Operating EV (€k) | Pre-option equity (€k) | Common model output (€/share) |
| --- | ---: | ---: | ---: |
| Lower | 12,780.50 | 16,012.00 | 12.53 |
| Base | 23,463.66 | 26,695.16 | 20.44 |
| Higher | 39,893.29 | 43,124.79 | 32.61 |

No arithmetic or convention issue remains in the reviewed dossier. The standing limitations are the hypothetical date and early availability of fictional results, treating all cash separately, the debt carrying amount proxy and option exercise value without time value. The scenarios have no probabilities and the per-share values are output illustrations. Human approval remains pending.

## Independent editorial review

# Independent editorial and quantitative review — Valuation

19 December 2026 · Independent verdict `pass` · human approval pending

Inspected seven draft lesson packages, all 30 quiz items, the central glossary, four visual specifications, the Nova valuation dossier and the beta crosswalk. The review independently recreated the financial arithmetic and checked conventions, references, accessibility alternatives, teaching sequence, and draft continuity. Nova’s earlier verified financial dossier retains its byte fingerprint.

## Findings and corrections

| Scope | Finding | Correction verified |
| --- | --- | --- |
| 025, market expectations | The pricing puzzle supported price versus value but did not directly substantiate the specific possibility of improving news disappointing relative to expectations. | Added direct NYU Stern evidence for the expectation-surprise distinction to the claim matrix. |
| 026 and 033, option claims | The source locator mislabeled viewer page numbers as printed numbers. | Damodaran’s chapter cites PDF viewer pages 22–23 and printed pages 444–445. These pages distinguish the treasury stock shortcut from a separate model of option value. |
| 027, matching cash flows and rates | The rate reference supported risk and discounting but did not directly discuss both reporting currency and nominal/real consistency. | The additional reference identifies the matching currency and nominal/real rule. |
| 029, quiz 3 | The direction of a P/E move after a one-off gain requires positive starting earnings for a meaningful comparison. | The question now gives positive earnings before the one-off gain. |
| 033, cash flow bridge and quiz 2 | The narrative could conflate reported cash interest with the modeled after-tax difference. The quiz explanation could imply two different present-value dates. | Separates €114 thousand of paid interest from €85.50 thousand of after-tax impact under the case model. Each payoff is discounted to the same valuation date using its own timing. |

## Independent checks by lesson

| Unit | Evidence |
| --- | --- |
| 025 · Price vs. Value | The €20 transaction and €18/€24 conditional estimates retain distinct meanings. For the one-payment example, €20 implies €22 at 10% or €21 at 5%. The separate quiz claim trades at €30 and implies €33 at 10%. The assessment distinguishes assumptions from forecasts shared by an entire market. |
| 026 · Market Capitalization & Enterprise Value | 10 × €12 + €35 − €15 = €140 simplified EV. Borrowing and retaining €10 as excess cash cancels if equity is held fixed. Nova’s €15,000 thousand quoted common equity, −€3,231.50 thousand net debt and €11,768.50 thousand quoted EV match the case. The bridge specification shows each sign and provides a table equivalent. The quiz tests actual shares versus the historical diluted denominator and consolidated claim matching. |
| 027 · Time Value of Money | €100 × 1.05 = €105 and compounding two years gives €110.25. €105 discounted at 5% for one year gives €100 and for two years gives €95.24. At 10%, €110 and €121 paid in years one and two give €200 in combined present value. Delaying the first payment gives €190.91. Both arrows in the timeline point to the same comparison date, with text calculations available. |
| 029 · Understanding P/E | The smaller case gives €24/€2 = 12×. Nova reproduces 12.86× diluted trailing, 12.61× basic trailing and 10.91× under the separate forward assumption. SEC EDGAR Microsoft Form 10-K FY2025 Note 2 reports $13.64 annual diluted EPS. The hypothetical post-filing quote of $272.80 produces 20.00×. All quiz answers agree with the earnings basis and nonpositive earnings limitations. |
| 030 · Understanding P/S & P/B | €120/€80 = 1.50× and €120/€60 = 2.00×. Nova gives 1.67× annual P/S and 2.29× P/B using FY2026 common book equity as the closing balance. IAS 38 distinguishes research expense from development costs that meet recognition criteria. The quiz limits comparisons across leverage and capitalization conventions. |
| 031 · EV/EBITDA & Comparable Company Analysis | €180/€30 = 6×. Nova’s 5.35× and comparative 5×/6×/7× match the case. The peer median gives €13,200 thousand, and endpoints €11,000 and €15,400 thousand. The operating and simple equity yield calculations reproduce 6.33% and 4.40%, while the quiz’s separate cash yield is 5%. The peer chart specification preserves the three values and contextual differences supplied in the accessible table. |
| 033 · Discounted Cash Flow & Valuation Uncertainty | Re-ran the prior independent case worksheet. All five FCFF and PV rows, 9.10% WACC, terminal timing and FY2032 cash flow, €23,463.66 thousand operating EV, cash/debt bridge, €1,144.09 thousand option allocation and €20.44 common model output agree. The DCF exercise timing example gives €200 and the terminal quiz gives €220 at the end of year five. The discount-rate sensitivity reproduces €20,265.75 thousand and the lower/higher scenarios reproduce €12,780.50 / €39,893.29 thousand of operating EV. The timeline anchors terminal value at the end of FY2031 and distinguishes undiscounted flows from PV. |

## References, glossary and continuity

Reopened staged reference URLs and confirmed locators for the substantive methods and claims. Reopened the OpenStax 2e edition preface (CC BY-NC-SA 4.0), SEC website dissemination and EDGAR reuse pages, the primary Microsoft filing, the IFRS IAS 38 landing page and IFRS terms. The draft uses original explanations, tables and fictional data. NYU and IFRS sources are cited for factual substance without assuming reproduction permission. The Microsoft example uses a limited attributed filing figure with a made-up quotation. SEC staff guidance distinguishes commonly presented CFO-less-capex free cash flow from cash that could simply be paid out. That proxy and operating FCFF have separate labels in the lessons.

The glossary adds 19 terms with resolved source and related-term references. Seven lesson IDs, slugs and paths and the 21 pre-existing quiz item IDs remain. The beta crosswalk explains the five retained supplemental drafts without transferring completion or merging history. Existing module manifests remain available, all revised metadata remains draft, and there is no publication. Runtime progress, mobile layout and keyboard behavior were outside the file-based review.

## Exact revision fingerprints

| Reviewed file | SHA-256 |
| --- | --- |
| `content-studio/courses/valuation/intrinsic-valuation/discounted-cash-flow/lesson.md` | `7202acc353fee9e23e4c0b0acb909bbf201f6617f699165e737359ff7465ac91` |
| `content-studio/courses/valuation/intrinsic-valuation/discounted-cash-flow/metadata.json` | `0d9e6924a6dec1e439d2f15c420d9949aa3f3a5516610e07037f93de117f15ee` |
| `content-studio/courses/valuation/intrinsic-valuation/discounted-cash-flow/quiz.json` | `aed42aa3f6cbba054361e2b2cf78fc2099e35d0364109a7d76a4c3a2d74f009f` |
| `content-studio/courses/valuation/intrinsic-valuation/discounted-cash-flow/research.md` | `ca17a7c0e69e82aa50fad8a08301413917095058057a72aba58b946e771a76a8` |
| `content-studio/courses/valuation/intrinsic-valuation/discounted-cash-flow/sources.json` | `55123e9422a0cbded2099732f48cb986ea4cff993409a21759f54d42b84c7b26` |
| `content-studio/courses/valuation/relative-valuation/ev-ebitda-and-ev-revenue/lesson.md` | `32b81d5fa2b2234ac30e5afa99a4a8e6afec03e3b3784a8869f295a610b65fe3` |
| `content-studio/courses/valuation/relative-valuation/ev-ebitda-and-ev-revenue/metadata.json` | `fb9e1c49b4d07e9dbaf2ea3988ad140b3db05377e5c978d9faa55e6b3d925bf8` |
| `content-studio/courses/valuation/relative-valuation/ev-ebitda-and-ev-revenue/quiz.json` | `dc0e466ff987901c1218ba73aae5059833b2ac7e5575c9ce98f28b5a2019e01c` |
| `content-studio/courses/valuation/relative-valuation/ev-ebitda-and-ev-revenue/research.md` | `c898eb3aa3ea45868ebf9ac4774e35ee840ae77fa292336ada598c27a76cd6a3` |
| `content-studio/courses/valuation/relative-valuation/ev-ebitda-and-ev-revenue/sources.json` | `1a9f4595a48c48d2201170d61ab088657b27aea7d8f4f401d23c72ae055f0fc1` |
| `content-studio/courses/valuation/relative-valuation/price-to-earnings-ratio/lesson.md` | `9292428f9e7d6773409a15d61baeb478e1fa07858a4654001f69bcc937e8a251` |
| `content-studio/courses/valuation/relative-valuation/price-to-earnings-ratio/metadata.json` | `6bcbaf2d740ff846c7102d5ffd63595d262c6738e9f50f61586729b6ee761ef1` |
| `content-studio/courses/valuation/relative-valuation/price-to-earnings-ratio/quiz.json` | `f5a4e89f583436b953387cd6264848fc9ac690d864e3a76fc8ad372327068869` |
| `content-studio/courses/valuation/relative-valuation/price-to-earnings-ratio/research.md` | `29a97343f671a727e531fb34444e613219325b7887c41091e59d55de95a363c0` |
| `content-studio/courses/valuation/relative-valuation/price-to-earnings-ratio/sources.json` | `2000f40cea278d177bce9a9cd54bfc266b2ad1b747cdf703883dc0beb7d0471a` |
| `content-studio/courses/valuation/relative-valuation/price-to-sales-and-price-to-book/lesson.md` | `2e019aa16fe5fb85ac8debf81d0acb70f872be9796cfbd2a7f487712a6926e16` |
| `content-studio/courses/valuation/relative-valuation/price-to-sales-and-price-to-book/metadata.json` | `5b710845e600590e1e0458064ad68e884c13f45b48c18b8dd7500187c34c5c21` |
| `content-studio/courses/valuation/relative-valuation/price-to-sales-and-price-to-book/quiz.json` | `69a2908adb86817c025337f7c2c4002a94294ceff471ae36958ebf949bf6033d` |
| `content-studio/courses/valuation/relative-valuation/price-to-sales-and-price-to-book/research.md` | `cb7e097570c92926a8c5daf74800344ba7f303333364c36e1a9da1d99b933310` |
| `content-studio/courses/valuation/relative-valuation/price-to-sales-and-price-to-book/sources.json` | `d3625b3dbbfc563f9727af0b5f8f76e4bbe78fb7c438d3cf410b042731e8cb35` |
| `content-studio/courses/valuation/valuation-fundamentals/market-cap-and-enterprise-value/lesson.md` | `117d1e1e8bb1184980a99b4d3f61967a2727e5399231a38f68593b9c1bf6faab` |
| `content-studio/courses/valuation/valuation-fundamentals/market-cap-and-enterprise-value/metadata.json` | `78dfed96a4f97cf03518aad1634ca0d1a8ccdc04cac47d35da095e70d8ffd2b3` |
| `content-studio/courses/valuation/valuation-fundamentals/market-cap-and-enterprise-value/quiz.json` | `70099de1dfa3a6d4d436f9d990d678cc1bd4fd29e7aeee886df58608b55109e3` |
| `content-studio/courses/valuation/valuation-fundamentals/market-cap-and-enterprise-value/research.md` | `e7abba2e0b6b38564c7d33d10c89837a65b14386c17d0784ca508842da7b7c65` |
| `content-studio/courses/valuation/valuation-fundamentals/market-cap-and-enterprise-value/sources.json` | `5f8aee5a55d8d4e8a1cd2f33c5bcc34979cd3ce27d5e177e93a1ea45b0062dea` |
| `content-studio/courses/valuation/valuation-fundamentals/price-vs-value/lesson.md` | `e549aa6fccbcf7386e57dc18da2c79497aff32df0aa0ed6f402200ecf6d3ef3f` |
| `content-studio/courses/valuation/valuation-fundamentals/price-vs-value/metadata.json` | `38551a2019d997c0e44814187d54de07bf9fd590c4c696e96cab0417a5f931fb` |
| `content-studio/courses/valuation/valuation-fundamentals/price-vs-value/quiz.json` | `57473cfdf0a2fa449302e5181115c31255b5187411ca3364d884ed03403ea571` |
| `content-studio/courses/valuation/valuation-fundamentals/price-vs-value/research.md` | `754d5a2d9d9833322fc2182c65cae035b65c9b532240fe2df4c4b4d27ce5d087` |
| `content-studio/courses/valuation/valuation-fundamentals/price-vs-value/sources.json` | `1b6693f97b864c3cf55375b11240187649768b2dabb8f69ae7bcaf10cb938a5f` |
| `content-studio/courses/valuation/valuation-fundamentals/time-value-of-money/lesson.md` | `e9429a9ea796420d3daaa1e9a12f88af089a42a9248645575771c5871e4a83bb` |
| `content-studio/courses/valuation/valuation-fundamentals/time-value-of-money/metadata.json` | `e47b6d745e65922a236364080d801ca233dbc36961d0f52ab41c186afcade2da` |
| `content-studio/courses/valuation/valuation-fundamentals/time-value-of-money/quiz.json` | `cc079149959f5e5c43c4a94b495f31f8c8e26c455bd40ea01a18319dd70253df` |
| `content-studio/courses/valuation/valuation-fundamentals/time-value-of-money/research.md` | `e8837c914e018f8e91bc8ca962f3d52eb44b41c60100f1c01fba8ca77664c3d4` |
| `content-studio/courses/valuation/valuation-fundamentals/time-value-of-money/sources.json` | `6aebd38e4b7028edc1a3a1bdec286d1674f42cfe272156a00f7a25470d92c5f9` |
| `content-studio/glossary/terms.json` | `97efaca78c26caaddf37a88d8227a7d69a9962a9eb2f1e5e0b1c3017dd89f8f4` |
| `content-studio/curriculum/nova-technologies-valuation.md` | `350b93b4326f2c549f0a8a1c2f0f5284f00649bf13f26d5d2ef50a5cec3202c3` |
| `content-studio/curriculum/valuation-beta.md` | `a4d45f07c7e0aee35ad7353a488afb1e7f65dcf2f7812161240c46261f592841` |
