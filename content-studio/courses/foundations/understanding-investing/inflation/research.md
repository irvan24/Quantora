# Inflation & purchasing power — Research

**ID** `foundations-004` · **Revision** 2 · **Status** draft

Scope: explain changes in a representative price level and use one hypothetical basket to distinguish money returns from purchasing-power returns.

| Claim | Evidence and locator |
| --- | --- |
| P1. Broad price changes differ from single-item changes. A lower positive annual rate still indicates a higher price level year over year. | `ecb-inflation`, “Broad increase in prices”; implication of the rate definition under “Compare the price of the shopping basket from year to year”. |
| P2. Inflation measures reflect household spending weights. Personal experience may differ. Official series have a specified population, frequency and reference base. | `ecb-inflation`, “Different people buy different things”; `fred-cpi`, header and series notes as a US metadata check only. |
| P3. A basket price increase reduces what an unchanged balance buys. | `ecb-inflation`, “Broad increase in prices”; the exact real-return relationship is derived from the units below. |

## Worked arithmetic

Basket prices are fictional euros per basket: €20 at start and €21 after one year. The price increase is 100 × (€21 − €20) ÷ €20 = 5%. Balances are €100 and €103, nominal growth of 3%, no cash flows, fees or taxes. The same balance divided by each basket price yields quantities at each point: 5 and 103 ÷ 21 ≈ 4.904762 baskets. The end quantity divided by the start quantity equals (103/100) ÷ (21/20) = 103/105. Subtracting 1 yields −2/105, or approximately −1.904762%. A €105 ending balance buys exactly five baskets. Example assumes the basket does not change.

## Boundaries and open questions

Euro values are invented, independent of both euro-area inflation releases and the US CPI. FRED is a distributor here; the original producer is the U.S. Bureau of Labor Statistics. No series observations, charts or data files were copied. The national methodology, index revisions, deflation effects and differences between index families are outside scope.
