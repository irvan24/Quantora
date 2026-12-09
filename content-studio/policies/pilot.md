# Brief du pilote — The Power of Compounding

| Métadonnée | Valeur |
| --- | --- |
| ID et slug | `foundations-003` / `compound-interest` |
| Niveau et module | `beginner` / `understanding-investing` |
| Durée, version, état | 8 minutes, 1, `draft` |
| Prérequis | `foundations-001` |
| Sujets | `compound-interest`, `time-value-of-money`, `reinvestment` |
| Interaction proposée | `CompoundInterestSimulator` |

Expliquer l’intérêt simple et composé, identifier le capital initial et les gains réinvestis, puis interpréter l’effet du temps et du taux. Partir d’OpenStax et d’Investor.gov via le registre. Demander une illustration originale, un exercice de comparaison et 3 à 5 questions avec corrections. Utiliser un taux constant fictif, une capitalisation annuelle et aucun versement intermédiaire. Les taux simulés ne représentent aucune prévision. Afficher que le modèle ignore frais, fiscalité et inflation. Expliquer qu’en pratique les rendements peuvent varier et le capital peut diminuer.

## Contrat de simulation

Avec un capital initial P, un taux annuel décimal r et n années entières, calculer P × (1 + r)ⁿ et comparer avec P × (1 + nr). Afficher le capital initial à l’an 0. Arrondir seulement à l’affichage, après calcul. Valider valeurs finies, P ≥ 0, n ≥ 0 entier et les bornes du composant. Si les taux négatifs sont permis, définir un domaine où le comparateur simple reste non négatif sur l’horizon, ou signaler explicitement l’inapplicabilité du comparateur. Fournir l’équivalent textuel ou tabulaire du graphique.

| P | r | n | Simple | Composé |
| --- | --- | --- | --- | --- |
| 1 000 € | 5 % | 0 | 1 000,00 € | 1 000,00 € |
| 1 000 € | 0 % | 2 | 1 000,00 € | 1 000,00 € |
| 1 000 € | 5 % | 2 | 1 100,00 € | 1 102,50 € |
| 1 000 € | −5 % | 2 | 900,00 € | 902,50 € |

Ces chiffres servent d’oracles pour la revue et les tests. La dernière ligne s’applique si le composant accepte les taux négatifs. Vérifier que les hypothèses, résultats, textes du quiz et valeurs affichées concordent.

## Mission de départ

Exécuter uniquement la recherche sur ce brief. Livrer `research.md` et `sources.json` en brouillon dans un espace dédié hors dépôt. Inclure les sources consultées, les repères vérifiables, les limites du modèle et les calculs reproductibles. Passer ces deux fichiers à la rédaction après validation de la couverture documentaire.
