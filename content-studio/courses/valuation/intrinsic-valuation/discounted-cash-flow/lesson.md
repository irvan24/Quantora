# Discounted Cash Flow & Valuation Uncertainty

A discounted cash flow model asks how much a stream of future cash would be worth at a common date. Start with one payment before projecting a business.

## What you’ll learn

- Forecast operating cash after tax and reinvestment.
- Match FCFF and FCFE to discount rates and interpret terminal value.
- Bridge from operating enterprise value to common share value.
- Compare sensitivity and multi-input scenarios.

## From two payments to five years

In the small original example, a fictional project pays €110 after one year and €121 after two years, with no later cash flows. At 10%, each payment is worth €100 today. A **discounted cash flow** (DCF) model adds the present values to get €200. A business forecast uses the same arithmetic, with explicit annual cash flows and a continuation value for the later years. [C1]

## Step 1. Forecast cash the operations can generate

For fictional Nova Technologies, the model starts on **1 January 2027** with FY2026 sales of €9,000 thousand and operating working capital of €10 thousand. Use **free cash flow to the firm** (FCFF), cash available to debt and equity capital after operating tax and reinvestment, before interest and financing flows. Start with EBIT × (1 − operating tax rate), also called after-tax operating profit. Add back depreciation and amortization (D&A), subtract cash capex, and subtract the increase in net operating working capital. An increase ties up cash. A decrease releases it. [C2]

The case applies a 25% operating tax rate. D&A is 5% of sales, cash capex 8%, and closing net operating working capital 1%. In the first year, revenue grows 12% to €10,080 thousand. The 19.5% operating margin gives EBIT of €1,965.60 thousand and after-tax operating profit of €1,474.20 thousand. Then add €504.00 thousand D&A, subtract €806.40 thousand capex and subtract the €90.80 thousand increase in working capital. Year-one FCFF is €1,081.00 thousand. [C2]

| End of fiscal year | Sales growth | EBIT margin | FCFF (€k) | Present value (€k) |
| --- | ---: | ---: | ---: | ---: |
| 2027 | 12% | 19.5% | 1,081.00 | 990.83 |
| 2028 | 10% | 20.0% | 1,320.48 | 1,109.39 |
| 2029 | 8% | 21.0% | 1,517.95 | 1,168.91 |
| 2030 | 6% | 21.5% | 1,658.84 | 1,170.86 |
| 2031 | 4% | 22.0% | 1,777.10 | 1,149.71 |

FY2026 reported operating cash flow less capex was €659.50 thousand. FY2026 FCFF under the case convention was €745.00 thousand. Historical operating cash flow includes the €114 thousand interest payment and the taxes actually paid in the case. The gap of €85.50 thousand equals €114 thousand less the 25% modeled interest tax benefit. **Free cash flow to equity** (FCFE) is a different approach. In this simple case it would start with net income, account for noncash costs and reinvestment, and include net borrowing. FCFE goes with the cost of equity. FCFF goes with the cost of all capital. [C2, C3]

## Step 2. Match the discount rate to the cash flows

The **weighted average cost of capital** (WACC) combines required returns on equity and debt with their weights. The model assumes long-run market-value weights of 80% equity and 20% debt, a nominal euro cost of equity of 10.25%, a 6% pretax cost of debt and usable interest deductions at 25%. WACC = 0.80 × 10.25% + 0.20 × 6% × (1 − 25%) = 9.10%. The funding mix and rates are teaching assumptions. They need not equal today’s book funding mix or last year’s coupon. [C3]

Discount each year’s FCFF by 1.091 raised to the number of years after the valuation date. For instance, €1,081.00 thousand ÷ 1.091 ≈ €990.83 thousand. The five present values total €5,589.70 thousand, rounded after summation. [C1, C3]

## Step 3. Include the cash flows beyond the forecast

**Terminal value** is the value at the end of FY2031 of all later cash flows. Continue the FY2031 margin, tax and reinvestment ratios, with sales growing 2.50% per year. Recalculate FY2032 working-capital investment using that new rate. The resulting first post-forecast FCFF is €1,823.43 thousand. With stable subsequent growth, divide the unrounded FY2032 FCFF by (9.10% − 2.50%) to get terminal value of €27,627.69 thousand at the end of FY2031. Discount it back five years to €17,873.96 thousand. WACC must exceed the stable growth rate, and the model has to allow for continued reinvestment. [C4]

## Step 4. Reconcile operations to common equity

| Base case bridge | Modeled amount |
| --- | ---: |
| PV of explicit FCFF + PV of terminal value | €23,463.66k operating enterprise value |
| Add cash separately and subtract debt | +€4,831.50k and −€1,600.00k |
| Equity before option allocation | €26,695.16k |
| Less simplified employee option claim | €1,144.09k |
| Common equity after option allocation | €25,551.08k |
| Divide by 1,250 thousand actual shares | €20.44 per share |

The model treats cash as separately valued and uses the closing debt carrying amount as a market-value proxy. The 100 thousand vested options have a €9 exercise price. For this demonstration, allocate exercise value only. If pre-option equity divided by actual shares exceeds €9, add the assumed €900 thousand exercise proceeds to pre-option equity and divide by 1,350 thousand shares as a shortcut. It gives the same answer as deducting the exercise-value claim and dividing by actual shares. If equity per actual share is at or below €9, this approximation assigns the options zero value. No cash receipt or share issue is recorded in the forecast. A full allocation would incorporate option time value and terms. Results shown are independently rounded. [C5]

## Step 5. Test what changes the answer

A **sensitivity analysis** tests selected inputs. Keep the operating forecast and 2.50% terminal growth fixed and change WACC from 9.10% to 10.10%. Operating EV falls from €23,463.66 thousand to €20,265.75 thousand. About 76% of base operating EV comes from the present value of the terminal period, making the result sensitive to assumptions beyond year five. The case dossier also varies terminal growth with WACC and recalculates first terminal-year cash flow. [C4, C6]

A **scenario analysis** changes assumptions together. The lower operating case uses slower sales growth, lower profit margins and different discount and terminal assumptions. Its EV is €12,780.50 thousand. The higher operating case changes those inputs in the other direction and gives €39,893.29 thousand. These are selected examples and have no probability weights or implied guaranteed bounds. The stated per-share figure is one model output under this set of assumptions. [C6]

## Check your reasoning

If someone substitutes reported operating cash flow less capex for Nova’s historical FCFF anchor, which cost could be inadvertently reflected in both cash flows and the discount rate?

**Answer.** Debt interest. Operating cash flow already includes paid interest here, while WACC already reflects the debt component of capital costs. Use the operating-tax and reinvestment bridge to keep the firm cash flows unlevered.

## Common mistakes

Use the first post-forecast cash flow in the terminal formula and discount the terminal result back to the same date as explicit flows. Divide by actual common shares after removing the option claim, or use the equivalent exercise-value shortcut once. Applying both adjustments double counts dilution.

## Key takeaways

A DCF ties expected operating cash, reinvestment, risk and timing to a common date. The result changes when those assumptions change. Use the equity bridge and sensitivity checks to explain the model output.

<!-- VISUAL_PLACEHOLDER
id: valuation-033-visual-01
type: timeline
purpose: Make the model inputs or timing easier to interpret.
description: Show valuation date 1 January 2027, five labeled year-end FCFF amounts from the forecast table, and a separate terminal value arrow anchored at end-FY2031. Label all money € thousands and distinguish forecast and discounted amounts. Use direct labels and the forecast table and terminal paragraph as text equivalents.
-->

## Sources

- Aswath Damodaran, NYU Stern, [Approaches to Valuation](https://pages.stern.nyu.edu/~adamodar/New_Home_Page/lectures/approach.html) · C1, C3
- Aswath Damodaran, NYU Stern, [Cash Flows](https://pages.stern.nyu.edu/~adamodar/New_Home_Page/littlebook/cashflows.htm) · C2
- Aswath Damodaran, NYU Stern, [Discount Rates](https://pages.stern.nyu.edu/~adamodar/New_Home_Page/littlebook/discountrates.htm) · C3
- Aswath Damodaran, NYU Stern, [Terminal Value](https://pages.stern.nyu.edu/~adamodar/New_Home_Page/littlebook/terminalvalue.htm) · C4
- Aswath Damodaran, NYU Stern, [Value per Share](https://pages.stern.nyu.edu/~adamodar/New_Home_Page/littlebook/valuepershare.htm) · C5
- Aswath Damodaran, NYU Stern, [Investment Valuation, Chapter 16](https://pages.stern.nyu.edu/~adamodar/pdfiles/val3ed/c16.pdf#page=23) · C5
- Aswath Damodaran, NYU Stern, [Sensitivity Analysis](https://pages.stern.nyu.edu/~adamodar/New_Home_Page/lectures/cbuncert.html) · C6
- OpenStax, Rice University, [11.3 Discounted Cash Flow (DCF) Model](https://openstax.org/books/principles-finance-2e/pages/11-3-discounted-cash-flow-dcf-model) · C1, C3
- U.S. Securities and Exchange Commission, [Non-GAAP Financial Measures](https://www.sec.gov/rules-regulations/staff-guidance/corporation-finance-interpretations/non-gaap-financial-measures) · C2

## Knowledge check

[Try the quiz and read the explanations](quiz.json).
