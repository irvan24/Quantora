# Nova Technologies valuation dossier

Draft teaching case · 19 December 2026

Fictional Nova Technologies’ [verified FY2024–FY2026 financial dossier](nova-technologies.md) supplies the completed fictional financial statements. This extension adds a hypothetical valuation snapshot and forecasts. Its calculations describe model outputs for teaching.

## Valuation date and source inputs

Use the opening of **1 January 2027**, immediately after FY2026 close. For this exercise, the FY2026 figures are assumed available at that moment. The hypothetical same-date share quote is **€12.00**, independently specified from both the earlier Foundations sale and the FY2026 period-average price. All money amounts are **nominal € thousands**, except euros per share. Share counts below are in thousands. Closing case data are carried forward without a time gap.

| Input | Amount | Status |
| --- | ---: | --- |
| Common shares outstanding at the date | 1,250 | Verified FY2026 close |
| Unexercised vested option shares, strike €9 | 100 | Verified case terms through FY2026; no future awards assumed |
| Cash | 4,831.50 | Verified FY2026 close; this model treats all cash as separately valued and excludes it from operating working capital |
| Interest-bearing debt | 1,600.00 | Verified closing carrying amount; assume it approximates debt market value on the valuation date |
| FY2026 revenue / EBIT / D&A | 9,000.00 / 1,700.00 / 500.00 | Verified FY2026; zero amortization |
| FY2026 common net income / closing common equity | 1,189.50 / 6,541.50 | Verified FY2026 |
| FY2026 diluted weighted shares | 1,275 | Accounting denominator for historical diluted EPS only |
| FY2026 operating cash flow / cash equipment purchases | 1,759.50 / 1,100.00 | Verified FY2026; operating cash flow includes paid interest in Nova’s US GAAP case |
| FY2025 / FY2026 net operating working capital | 80.00 / 10.00 | Verified closing balances; operating receivables and prepayments less payables and contract liabilities |
| Market capitalization at €12 | 15,000.00 | 1,250 × €12 |
| Net debt | −3,231.50 | 1,600 − 4,831.50, indicating net cash |
| Quoted common-share-based EV | 11,768.50 | 15,000 + 1,600 − 4,831.50 |

The quoted EV convention omits an employee-option claim, as do the fictional peers below. A same-date exercise-value check would add €300 thousand (100 × max(€12 − €9, 0)) to that EV, giving €12,068.50 thousand. This adjustment is optional for comparisons only when all companies are treated consistently. No preferred stock, noncontrolling interests or other nonoperating assets are included in this model.

## Trailing multiples and cash yield

All trailing flow denominators cover FY2026. A ratio displayed in × means euros of price per euro of the stated denominator. Values use unrounded inputs.
| Measure | Result | Basis |
| --- | ---: | ---: |
| Trailing P/E, diluted | 12.86× | €12 ÷ unrounded FY2026 diluted EPS (€1,189.5k ÷ 1,275k weighted shares) |
| Trailing P/E, basic | 12.61× | €12 ÷ unrounded FY2026 basic EPS (€1,189.5k ÷ 1,250k weighted shares) |
| Trailing P/S | 1.67× | €15,000k ÷ FY2026 revenue €9,000k |
| Closing P/B | 2.29× | €15,000k ÷ closing common book equity €6,541.5k |
| Trailing EV/EBITDA | 5.35× | €11,768.5k ÷ FY2026 EBITDA €2,200k |
| Forward P/E, separate EPS scenario | 10.91× | €12 ÷ assumed FY2027 diluted EPS €1.10, separate from the DCF forecast |

Simple equity cash-flow yield here = (reported operating cash flow − cash equipment purchases) ÷ common market capitalization = 659.50 ÷ 15,000.00 = **4.40%**. It is an equity-denominated historical screening ratio with a stated numerator, not a payout yield or cash flow to the firm. It also excludes net debt borrowing or repayment, so it is not a full FCFE forecast. The FY2026 FCFF bridge is 1,700 × 75% + 500 − 1,100 − (10 − 80) = **745.00**. The €85.50 difference from €659.50 of simple FCF is €114.00 × 75% of modeled after-tax interest.

## Comparable-company practice set

All three peers are invented subscription-software businesses. Their illustrative EV and adjusted-to-a-common-definition EBITDA are measured on the same hypothetical date and trailing annual basis, in € thousands. Rates, capital needs and retention can still differ.

| Fictional peer | EV | Trailing EBITDA | EV/EBITDA | Comparison note |
| --- | ---: | ---: | ---: | --- |
| Harbor Desk | 9,000 | 1,800 | 5.00× | Similar customer mix, slower subscriptions growth |
| Meridian Workflow | 14,400 | 2,400 | 6.00× | Similar subscriptions mix, higher retention |
| Cedar Ops | 17,500 | 2,500 | 7.00× | Similar product market, greater equipment intensity |

The median is 6.00×. Multiplying by Nova’s 2,200 trailing EBITDA gives an illustrative relative operating value of 13,200. The 5.00×–7.00× input range gives 11,000–15,400. These are outputs of the selected peer set and EV convention. No model reconciles their prices to intrinsic values.

## Five-year FCFF forecast

FCFF is cash from the operations available to debt and equity capital after operating taxes and reinvestment, before interest and financing flows. Model nominal end-of-year cash flows. NOPAT is EBIT less modeled operating tax. Depreciation and amortization (D&A) is 5% of sales, cash capex 8%, closing net operating working capital (NOWC) 1%, and operating tax 25% of EBIT. The first forecast change in NOWC starts from the actual case balance of €10.00 thousand. Assume no other operating cash adjustments, new options, acquisitions, leases or nonoperating flows. These scenario inputs are separate from completed FY2026 figures.
| €k except rates | FY2027 | FY2028 | FY2029 | FY2030 | FY2031 |
| --- | ---: | ---: | ---: | ---: | ---: |
| Revenue growth | 12.00% | 10.00% | 8.00% | 6.00% | 4.00% |
| EBIT margin | 19.50% | 20.00% | 21.00% | 21.50% | 22.00% |
| Revenue | 10,080.00 | 11,088.00 | 11,975.04 | 12,693.54 | 13,201.28 |
| EBIT | 1,965.60 | 2,217.60 | 2,514.76 | 2,729.11 | 2,904.28 |
| Operating tax | 491.40 | 554.40 | 628.69 | 682.28 | 726.07 |
| NOPAT | 1,474.20 | 1,663.20 | 1,886.07 | 2,046.83 | 2,178.21 |
| D&A | 504.00 | 554.40 | 598.75 | 634.68 | 660.06 |
| Cash capex | 806.40 | 887.04 | 958.00 | 1,015.48 | 1,056.10 |
| Closing NOWC | 100.80 | 110.88 | 119.75 | 126.94 | 132.01 |
| Increase in NOWC | 90.80 | 10.08 | 8.87 | 7.19 | 5.08 |
| FCFF | 1,081.00 | 1,320.48 | 1,517.95 | 1,658.84 | 1,777.10 |
| Discount factor | 0.916590 | 0.840138 | 0.770062 | 0.705831 | 0.646958 |
| PV of FCFF | 990.83 | 1,109.39 | 1,168.91 | 1,170.86 | 1,149.71 |

## Discount rate, terminal calculation and present value

Assume a long-run market-value funding mix of 80% equity and 20% debt, nominal euro cost of equity of 10.25%, pretax cost of debt of 6.00% and usable tax deductions at 25%. WACC = 80% × 10.25% + 20% × 6% × (1 − 25%) = **9.10%**. The assumed target weights and costs are model inputs. They are separate from the observed-date book debt and its historical coupon. In this example the blended required return stays constant.

After FY2031, assume nominal revenue growth of 2.50% and continue FY2031’s margin, tax and reinvestment ratios. Recompute the first terminal-year cash flow from FY2032 operating inputs so the change in working capital reflects the new growth rate. With these ratios fixed from FY2032 onward, subsequent FCFF grows at 2.50%. The model requires a stable rate below WACC. Cash reinvestment continues in the terminal period.

| Base bridge (€k unless indicated) | Value |
| --- | ---: |
| FY2032 revenue | 13,531.32 |
| FY2032 EBIT / operating tax | 2,976.89 / 744.22 |
| FY2032 D&A / cash capex / increase in NOWC | 676.57 / 1,082.51 / 3.30 |
| FY2032 FCFF | 1,823.43 |
| Terminal value at end of FY2031 = FY2032 FCFF ÷ (WACC − 2.50%) | 27,627.69 |
| Present value of modeled terminal value | 17,873.96 |
| Present value of five explicit FCFF amounts | 5,589.70 |
| Operating enterprise value | 23,463.66 |
| Add separate cash / subtract debt | 4,831.50 / (1,600.00) |
| Equity value before employee option allocation | 26,695.16 |
| Less simplified option claim | (1,144.09) |
| Common equity value after option allocation | 25,551.08 |
| Common equity model output per existing share | €20.44 |

Approximately 76.2% of enterprise value comes from the present value of the terminal period. Figures displayed are rounded independently; calculations use full precision.

## Employee options and share reconciliation

For this teaching model, use an exercise-value-only approximation. Let E be pre-option equity value in € thousands, N = 1,250 thousand actual shares, O = 100 thousand options and K = €9. If E ÷ N is at or below K, the assumed intrinsic option claim is zero and the common per-share output is E ÷ N (for positive equity). Otherwise solve E = N × P + O × (P − K), so P = (E + O × K) ÷ (N + O). Subtract O × (P − K) from pre-option equity and divide the remaining value by N to get the same P. The exercise proceeds appear only in the equivalent formula. They are never added to valuation-date cash or FCFF. No actual option exercise is modeled. No time value, expiry assumption, future awards or related tax benefit is modeled. A full option valuation would require additional terms and inputs. The accounting diluted EPS share count is not an end-date economic allocation.

FCFE is cash available to equity after operating needs and net debt flows. In a simple US GAAP bridge, start with net income, add D&A, subtract capex and the increase in operating working capital, and add net borrowing (new borrowings less principal repayments). Discount FCFE at the cost of equity. Nova's DCF instead discounts FCFF at WACC. The operating model does not forecast a financing schedule, so it does not calculate forward FCFE.

## Sensitivity

Each cell recalculates both the discount factors and FY2032 terminal cash flow. Explicit operating inputs are the base case. Cells show **operating enterprise value in € thousands**, before cash, debt and options.
| WACC | g = 1.50% | g = 2.50% | g = 3.50% |
| --- | ---: | ---: | ---: |
| 8.10% | 24,297.08 | 27,808.63 | 32,846.93 |
| 9.10% | 20,971.35 | 23,463.66 | 26,846.08 |
| 10.10% | 18,422.74 | 20,265.75 | 22,667.24 |

## Alternative scenarios

Each row changes the full set of listed assumptions together. All use the same starting accounts, share and debt bridge, 25% operating tax, 5% D&A, 8% cash capex and 1% closing operating working capital ratios. Within each scenario the last explicit margin continues in the terminal period. No probabilities are assigned.

| Scenario | Revenue growth FY2027–31 | EBIT margins FY2027–31 | WACC / g | Operating EV (€k) | Pre-option equity (€k) | Common model output (€/share) |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| Lower operating case | 7.0% / 6.0% / 5.0% / 4.0% / 3.0% | 17.0% / 17.5% / 18.0% / 18.0% / 18.0% | 10.10% / 1.50% | 12,780.50 | 16,012.00 | 12.53 |
| Base operating case | 12.0% / 10.0% / 8.0% / 6.0% / 4.0% | 19.5% / 20.0% / 21.0% / 21.5% / 22.0% | 9.10% / 2.50% | 23,463.66 | 26,695.16 | 20.44 |
| Higher operating case | 15.0% / 13.0% / 10.0% / 8.0% / 5.0% | 20.0% / 21.0% / 22.0% / 23.0% / 24.0% | 8.10% / 3.50% | 39,893.29 | 43,124.79 | 32.61 |

Different scenario cash flows and discount assumptions can generate very different outputs. The hypothetical quote and model outputs serve different teaching purposes and are not an investment recommendation or an actionable price target.

## Method references

- [NYU Stern, Damodaran: Approaches to Valuation](https://pages.stern.nyu.edu/~adamodar/New_Home_Page/lectures/approach.html), Choice of cash flows and rates.
- [NYU Stern, Damodaran: Cash Flows](https://pages.stern.nyu.edu/~adamodar/New_Home_Page/littlebook/cashflows.htm), free cash flow to equity and to the firm.
- [NYU Stern, Damodaran: Discount Rates](https://pages.stern.nyu.edu/~adamodar/New_Home_Page/littlebook/discountrates.htm), cost of capital.
- [NYU Stern, Damodaran: Terminal Value](https://pages.stern.nyu.edu/~adamodar/New_Home_Page/littlebook/terminalvalue.htm), stable growth and reinvestment.
- [NYU Stern, Damodaran: Investment Valuation, Chapter 16](https://pages.stern.nyu.edu/~adamodar/pdfiles/val3ed/c16.pdf#page=23), treasury stock shortcut and option time value.
- [SEC: Non-GAAP Financial Measures](https://www.sec.gov/rules-regulations/staff-guidance/corporation-finance-interpretations/non-gaap-financial-measures), Questions 102.07, 103.01 and 103.02.
