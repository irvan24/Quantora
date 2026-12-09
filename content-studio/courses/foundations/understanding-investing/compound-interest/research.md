# The Power of Compounding — recherche

**ID** `foundations-003` · **Version** 1 · **État** brouillon documentaire

Objectifs vérifiables. Expliquer la différence entre intérêt simple et composé, calculer un solde à partir d’un taux annuel fictif et interpréter l’effet du taux et du temps en précisant les limites du modèle.

| ID | Affirmation ou dérivation | Source et repère |
| --- | --- | --- |
| C1 | En capitalisation composée, le solde de départ de la période inclut les intérêts déjà crédités. | investor-gov, définition « Compound Interest » |
| C2 | À taux constant, appliquer le facteur (1 + r) au solde à chaque période donne la valeur future d’un capital unique. Le taux et le nombre de périodes utilisent ici la même unité annuelle. | openstax-finance, §7.2, « How Time Impacts Compounding » et « How Interest Rates Impact Compounding » |
| C3 | Si l’intérêt est calculé uniquement sur le capital initial, chaque année ajoute P × r. La somme après n ans donne P × (1 + nr). | Dérivation arithmétique du modèle pédagogique comparatif, avec C1 comme repère documentaire pour la distinction |

## Calcul

Capital initial P en euros, taux annuel r exprimé en décimal, n années entières. Pas de versement ni de retrait. Pour le composé, B₀ = P puis Bₖ₊₁ = Bₖ × (1 + r). Pour le simple, S₀ = P puis Sₖ₊₁ = Sₖ + P × r. Les deux modèles donnent le même solde à l’an 0 et après une période. À taux nul, le solde reste égal à P.

| P | r | n | Simple | Composé |
| --- | --- | --- | --- | --- |
| 1 000 € | 5 % | 1 | 1 050,00 € | 1 050,00 € |
| 1 000 € | 5 % | 2 | 1 100,00 € | 1 102,50 € |
| 1 000 € | 0 % | 2 | 1 000,00 € | 1 000,00 € |
| 1 000 € | −5 % | 2 | 900,00 € | 902,50 € |

À 5 %, la deuxième année composée ajoute 52,50 €, soit 5 % de 1 050 €. Les 2,50 € d’écart viennent des intérêts calculés sur les 50 € de la première année. Le scénario négatif montre que les deux soldes peuvent diminuer. Respecter les bornes du [brief](../../../../policies/pilot.md) et arrondir uniquement à l’affichage.

## Limites et remise

Scénarios entièrement fictifs, taux constant, montants nominaux, hors frais et fiscalité. Les rendements réels peuvent varier. Ce modèle sert à isoler l’effet de la capitalisation. Les sources sont utilisées comme références factuelles, sans reprise de texte, figure, vidéo ou tableau. Les objectifs de recherche sont couverts. Pour la rédaction, confirmer la langue du corps de leçon selon le projet et vérifier la présence du prérequis `foundations-001` lors de l’intégration.

## Reverification and English draft addendum — revision 2

The reused dossier was checked on 2026-12-08 against the exact two pages in its source ledger. The first-edition OpenStax preface identifies CC BY-NC-SA 4.0. The draft uses original explanations and the fictional Sapios pilot numbers. The [pilot brief](../../../../policies/pilot.md) remains the reference for scope and calculation guards.

The English lesson limits its chart spec to years 0–2 at a hypothetical 5%. At year three, simple interest yields €1,150; compounding gives €1,157.625, shown as €1,157.63 using round-half-up to cents. A separate illustration of fluctuating balances uses €100 × 0.90 × 1.10 = €99. The balance is nominal. Inflation is excluded along with fees and taxes. The original negative-rate oracle remains a research edge case; no simulator is implemented. The supplied prerequisite `foundations-001` now has a draft.
