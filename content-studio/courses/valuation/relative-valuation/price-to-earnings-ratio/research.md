# Research — Understanding P/E

valuation-029 · revision 2 · draft

## Objectives

- Calculate and interpret trailing and forward P/E.
- Check dilution and unusual or nonpositive earnings.

## Scope

Beginner valuation. Nova amounts are modeled in nominal euros and refer to a fictional 1 January 2027 snapshot. Standalone examples and any filing facts have their own labeled inputs.

## Claim evidence

| Claim | Teaching assertion | Exact source ID and locator |
| --- | --- | --- |
| C1 | P/E is price divided by positive common EPS on a defined basis. Trailing and forward refer to the earnings window. | multiples — Price Earnings Ratio and Earnings Yield, negative earnings and dilution caveats · os-pe — Price/Earnings (P/E) Ratio, trailing and forward |
| C2 | Profit normalization, financing, diluted versus basic shares and loss/near-zero denominators can alter or invalidate comparisons. | multiples — Price Earnings Ratio and Earnings Yield, negative earnings and dilution caveats · os-pe — Price/Earnings (P/E) Ratio, trailing and forward |
| C3 | Microsoft’s FY2025 EPS is stated in USD per share. Any assumed quotation used in practice is fictional and date-labeled. | msft-10k — Part II Item 8, Note 2, FY2025 Basic and Diluted EPS |

## Reproducible calculations

Nova 1 Jan 2027 price €12; trailing FY2026 common net income €1,189.5k and diluted weighted shares 1,275k give diluted EPS €0.932941… and P/E 12.86×. Basic €0.9516 gives 12.61×. Separate FY2027 forecast €1.10 diluted EPS gives 10.91× at the same price. Microsoft FY2025 Note 2 shows $13.64 diluted and $13.70 basic EPS; exercise uses a standalone hypothetical $272.80 quote after filing to illustrate 20.00× diluted.

[Case assumptions, full calculations and model boundaries](../../../../curriculum/nova-technologies-valuation.md). [Source records](sources.json) contain consultation dates, precise URLs and reuse decisions. Human approval is pending.
