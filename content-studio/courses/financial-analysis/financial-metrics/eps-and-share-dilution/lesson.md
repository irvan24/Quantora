# EPS & Share Dilution

Company profit can rise while the amount of profit per share grows more slowly. Both the earnings and the number of shares matter.

## What you’ll learn

- Calculate basic EPS with time-weighted common shares.
- Calculate diluted EPS in a simple options case and explain the exclusions.
- Distinguish accounting dilution from an actual change in ownership.

## Basic EPS counts shares over time

**Basic earnings per share** (basic EPS) divides profit available to common shareholders by the **weighted-average shares** actually outstanding during the earnings period. A share issued partway through the year counts for the time it was outstanding. In this example all net income is available to common shareholders. Different capital structures can require numerator adjustments. [C1]

Fictional Nova Technologies has 1,000,000 shares for 181 days of FY2025 and 1,250,000 for 184 days following the July issuance. Add the share-days and divide by 365. The result is about 1,126,027 shares. Divide €904,500 of FY2025 income by the unrounded share count to get about €0.8033 basic EPS. Using the 1.25 million year-end count would understate EPS for the case. [C1]

## Diluted EPS tests potential shares

**Diluted earnings per share** estimates per-share results after accounting for dilutive potential common shares. An option can let its holder buy a new share at an agreed price. Under the US GAAP treasury stock method in this simplified fully vested example, assume exercise of options and use the proceeds for a hypothetical repurchase at the period-average share price. The shares left after that assumed repurchase are the increment. Other instruments can require a different method. Convertible debt can change both shares and earnings, for instance by removing after-tax interest under the applicable if-converted calculation. [C2, C3]

In FY2026, 100,000 options at €9 would provide €900,000, enough to repurchase 75,000 shares at the €12 period-average price. The increment is 25,000. Nova’s basic EPS is €1,189,500 ÷ 1,250,000 ≈ €0.9516. Diluted EPS is €1,189,500 ÷ 1,275,000 ≈ €0.9329. No exercise or repurchase actually occurred. In FY2024 Nova’s €8 period-average price was below the €9 exercise price, so those options were excluded. Exclude **antidilutive** effects that would increase per-share earnings or make a loss per share smaller under the applicable test. IAS 33 uses similar core principles, while the framework and instrument terms govern detailed adjustments. [C2, C3]

## Filing exercise

In Microsoft’s FY2025 Form 10-K, Note 2, find the 7,433 million basic weighted-average shares and the 32 million dilutive effect of stock awards. What is the denominator for diluted EPS?

**Answer.** 7,465 million shares. With USD 101,832 million of earnings available to common shareholders, the rounded filing inputs reproduce $13.64 diluted EPS, compared with $13.70 basic. [C4]

## Common mistakes

The July issue actually changed Nova’s ownership percentages. A holder who kept 1,000 shares went from 0.10% to 0.08% of outstanding shares. The options calculation only changes the diluted EPS denominator. Basic and diluted EPS can round to the same number even when their unrounded values differ. EPS measures earnings per share and cannot tell you what cash was paid to shareholders.

## Key takeaways

Match earnings with the time-weighted shares for the same period. Look at the EPS note for the instruments, adjustments and assumptions behind dilution.

<!-- VISUAL_PLACEHOLDER
id: financial-analysis-049-visual-01
type: timeline
purpose: Show how the worked example changes across steps.
description: Show fictional Nova FY2025 181 days at 1,000,000 shares and 184 days at 1,250,000 shares, with 1 July issuance dividing the two phases. Label share units and give the weighted average 1,126,027 to the nearest share. Preserve both periods and arithmetic in text.
-->

## Sources

- Financial Accounting Standards Board, [Statement of Financial Accounting Standards No. 128, Earnings per Share (historical precursor to ASC 260)](https://storage.fasb.org/fas128.pdf) · C1, C2, C3
- Financial Accounting Standards Board, [ASU 2023-06, Disclosure Improvements](https://storage.fasb.org/ASU%202023-06.pdf) · C3
- Microsoft Corporation, filed on SEC EDGAR, [Microsoft FY2025 Form 10-K](https://www.sec.gov/Archives/edgar/data/789019/000095017025100235/msft-20250630.htm) · C1, C2, C4
- IFRS Foundation, [IAS 33 Earnings per Share](https://www.ifrs.org/issued-standards/list-of-standards/ias-33-earnings-per-share/) · C1, C3

## Knowledge check

[Try the quiz and read the explanations](quiz.json).
