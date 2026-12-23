# Market Capitalization & Enterprise Value

A share price covers one unit of ownership. Valuing the operations requires looking beyond the shares to other financing claims and any cash treated separately.

## What you’ll learn

- Compute and interpret market capitalization, net debt and operating EV.
- Identify the adjustments that can change the bridge.

## Start with the common shares

**Market capitalization** is share price multiplied by the number of common shares outstanding at that date for a company with one class. It measures the quoted market value of existing common shares. Use actual outstanding shares at the snapshot, which can differ from the weighted-average shares used in EPS. [C1]

## Bridge to the operations

Under a simple convention, **net debt** is interest-bearing debt minus the cash being removed from the operating business. **Enterprise value** (EV) is common market capitalization plus that net debt, with other adjustments as needed. Debt is a claim against the business. Separately valued cash is removed because it is outside the operations being measured. A negative net debt figure means the cash in this calculation exceeds the debt. [C2]

A fictional company has 10 shares priced at €12, €35 of debt and €15 of excess cash. Market capitalization is €120 and simplified enterprise value is €140. If it borrows €10 and holds all of it as excess cash, the simplified EV remains €140 with market equity held fixed. The same €10 is added to debt and subtracted as cash. [C2]

## Read the Nova snapshot

At the hypothetical opening of 1 January 2027, fictional Nova Technologies has an assumed €12 quote and 1,250,000 actual common shares. All amounts in the bridge are € thousands.

| Item | Amount (€k) |
| --- | ---: |
| Common market capitalization | 15,000.00 |
| Add interest-bearing debt | 1,600.00 |
| Subtract separately valued cash | (4,831.50) |
| Quoted common-share-based EV | 11,768.50 |

The model treats all cash as separately valued and uses book debt as a market-value proxy. In other cases some cash may be necessary for operations, or debt may trade far from book value. Preferred stock, noncontrolling interests and other nonoperating assets can change an EV bridge. If the denominator includes all of a subsidiary’s operating results, an EV comparison may need the outside owners’ interest too. Describe the treatment of leases and outstanding options before comparing different datasets. Nova’s comparison convention excludes the option claim. Its DCF later allocates equity value to those options explicitly. [C2, C3]

## Check your reasoning

How much net debt does this Nova convention imply? **Answer.** €1,600 thousand − €4,831.50 thousand = −€3,231.50 thousand. Subtracting a negative number when moving from operating EV back to equity increases equity.

## Common mistakes

Adding all liabilities can mistakenly include operating obligations already reflected in operating cash flow. A diluted EPS denominator measures historical share equivalents over a period and is not the actual share count for market capitalization.

## Key takeaways

Market capitalization measures quoted common equity. EV isolates the operating value implied by that quote under a stated bridge and date.

<!-- VISUAL_PLACEHOLDER
id: valuation-026-visual-01
type: bridge chart
purpose: Make the model inputs or timing easier to interpret.
description: Label fictional Nova, 1 January 2027, in € thousands. Start with quoted common market capitalization 15,000, add 1,600 debt, subtract 4,831.50 separately valued cash and end at 11,768.50 quoted common-share-based EV. Label the exclusion of the employee option claim, show signs and keep the equivalent table and its explanatory paragraph.
-->

## Sources

- Aswath Damodaran, NYU Stern, [Financial Measures & Ratios](https://pages.stern.nyu.edu/~adamodar/New_Home_Page/definitions.html) · C1, C2, C3
- U.S. Securities and Exchange Commission, [Market Capitalization](https://www.investor.gov/introduction-investing/investing-basics/glossary/market-capitalization) · C1
- Aswath Damodaran, NYU Stern, [Investment Valuation, Chapter 16](https://pages.stern.nyu.edu/~adamodar/pdfiles/val3ed/c16.pdf#page=23) · C3

## Knowledge check

[Try the quiz and read the explanations](quiz.json).
