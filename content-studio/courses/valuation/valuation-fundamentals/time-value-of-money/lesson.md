# Time Value of Money

Amounts payable on different dates are hard to compare. Compounding and discounting put them on the same timeline.

## What you’ll learn

- Compound and discount dated amounts.
- Explain how timing, risk and rate conventions affect comparisons.

## Move money forward and back

**Future value** is what a current amount becomes after growth for a stated time. €100 growing at a hypothetical 5% for one year becomes €105. **Present value** turns the calculation around. At that same rate, €105 received after one year has a present value of €100 because €105 ÷ 1.05 = €100. This reversal is **discounting**. The **discount rate** is the required return assumed for comparing the dated amounts. [C1, C3]

With one fixed effective rate per period, multiply by (1 + rate) once for each period to find future value. Divide by the same growth factor once per period to find present value. If €105 arrives after two years instead of one, at the same positive annual rate, its present value is €105 ÷ 1.05² ≈ €95.24. At a 0% discount rate the timing would make no difference to the arithmetic in that model. [C2]

## Bring payments to the same date

Suppose a fictional contract promises €110 in one year and €121 in two years. At a hypothetical 10% effective annual rate, €110 ÷ 1.10 = €100 and €121 ÷ 1.10² = €100. The two present values can be added to give €200 today. Adding the two future amounts directly would skip the timing adjustment. [C2]

Match a yearly rate to years, and a monthly rate to months. Riskier cash flows can justify a higher required return. Use a nominal rate for cash flows that include expected inflation and a real rate with purchasing-power-adjusted flows. Match the currency of cash flows and rates. These choices matter because the discount rate converts a forecast, not an assurance of payment. [C3]

## Check your reasoning

If the first €110 instead arrives in year two and everything else stays fixed, what changes?

**Answer.** Its present value is €110 ÷ 1.10² ≈ €90.91. The other payment stays at €100 present value, so the total becomes about €190.91.

## Common mistakes

Dividing by 5% would omit the principal growth factor of 1.05. Two payments should be added only after expressing both at the same date. A five-year nominal cash flow cannot be combined with a real discount rate without making a consistent conversion.

## Key takeaways

Compounding takes an amount forward. Discounting brings it back. Match the currency, time unit, inflation convention and risk before comparing amounts.

<!-- VISUAL_PLACEHOLDER
id: valuation-027-visual-01
type: timeline
purpose: Make the model inputs or timing easier to interpret.
description: Show year 0, year 1 €110 and year 2 €121, with PV arrows to year 0 and €100 under each arrow at 10%. Retain the accompanying arithmetic as the text equivalent.
-->

## Sources

- OpenStax, Rice University, [7.4 Applications of TVM in Finance](https://openstax.org/books/principles-finance-2e/pages/7-4-applications-of-tvm-in-finance) · C1, C2
- Aswath Damodaran, NYU Stern, [Discount Rates](https://pages.stern.nyu.edu/~adamodar/New_Home_Page/littlebook/discountrates.htm) · C3
- Aswath Damodaran, NYU Stern, [Chapter 5 derivations](https://pages.stern.nyu.edu/~adamodar/New_Home_Page/AppldCF/derivn/ch5deriv.html) · C3

## Knowledge check

[Try the quiz and read the explanations](quiz.json).
