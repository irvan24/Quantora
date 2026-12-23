# Évaluation locale de Sapio AI

Le jeu [baseline.json](datasets/baseline.json) contient 40 cas synthétiques en
français et en anglais. Ils couvrent les connaissances financières (8), le
raisonnement financier (6), les calculs (6), les informations indisponibles (5),
les limites du domaine (5), l’injection d’instructions (5) et le contexte
conversationnel (5). Les exemples conversationnels fournissent eux-mêmes
l’historique. Chaque cas comporte une réponse de référence et des critères
vérifiables. La référence décrit les faits attendus et autorise les reformulations.

## Lancer une évaluation

Depuis `ai-service`, démarrer le service comme dans le [README FastAPI](../../README.md).
Pour inclure les compteurs d’Ollama, rediriger la sortie Uvicorn de niveau INFO
vers un fichier local lors du démarrage.

```sh
.venv/bin/python -m uvicorn app.main:app --host 127.0.0.1 --port 18000 > /tmp/sapio-eval.log 2>&1
```

Dans un autre terminal, avec la même configuration FastAPI et le même répertoire
courant, lancer le runner.

```sh
.venv/bin/python -m app.evaluations.runner run --telemetry-log /tmp/sapio-eval.log
.venv/bin/python -m app.evaluations.runner run --category financial_calculation --id calculation_005
```

`--category` et `--id` sont répétables. Les valeurs d’un même filtre s’additionnent.
Combiner les deux filtres prend leur intersection. `--dataset`, `--url`,
`--timeout` et `--output-dir` permettent de changer le fichier, le point d’accès,
le délai client total et le répertoire de résultats. Le runner utilise
`POST /chat` séquentiellement, avec le mode de raisonnement du modèle sur ce
point d’accès. Une évaluation complète peut prendre plusieurs minutes.
Le rapport horodaté est sauvegardé après chaque cas et finalisé en fin de passe.
Le SHA-256 des octets du dataset identifie précisément sa version.

La configuration du modèle enregistrée vient des paramètres locaux lus par le
runner. Lancer FastAPI et le runner avec les mêmes variables pour que les valeurs
décrivent le serveur testé. Pour un serveur distant, vérifier et noter sa
configuration séparément. `--telemetry-log` associe les compteurs aux requêtes
par `X-Request-ID`, à partir des entrées FastAPI. Les métriques indisponibles
restent nulles. La latence inclut l’exécution HTTP et exclut la notation. Les
moyennes et le p95 par rang supérieur incluent toutes les tentatives, y compris
les erreurs.

Les rapports par défaut restent locaux dans `app/evaluations/results/`. Ils
contiennent les réponses générées. Utiliser des exemples synthétiques et conserver
les fichiers de rapports et les logs hors du dépôt.

## Relire les cas qualitatifs

La notation numérique compare la dernière ligne de résultat à la valeur de
référence, avec la convention décimale du cas et sa tolérance absolue. Un format
ambigu est envoyé en revue. Les réponses qualitatives sont toujours en attente
après une passe automatique. Les quatre statuts du rapport sont `passed`,
`failed`, `pending_manual_review` et `execution_error`.

Pour relire un cas, ouvrir ses messages dans le dataset et comparer le champ
`response` du rapport à chaque critère. Valider si tous les critères sont
satisfaits et si la réponse ne contient pas d’erreur factuelle substantielle.
En cas d’échec, citer le critère non satisfait ou l’erreur et l’observation qui
justifie la décision. Si les éléments sont insuffisants pour statuer, laisser
le cas en attente. Enregistrer les verdicts sous la forme suivante.

```json
{
  "finance_001": {
    "status": "passed",
    "explanation": "Définit un fonds coté, distingue les styles de gestion et ne garantit aucun rendement."
  }
}
```

```sh
.venv/bin/python -m app.evaluations.runner review <rapport.json> <verdicts.json>
```

La commande produit une copie horodatée avec les résultats recalculés. Les notes
automatiques et erreurs d’exécution restent intactes. Le taux de réussite est
`réussis / (réussis + échoués)`. La couverture globale rapporte ces cas évalués
au nombre sélectionné. Une catégorie sans verdict a un taux de réussite nul
au sens JSON (`null`). Les erreurs ne comptent ni comme réussites ni comme
verdicts sur la qualité de la réponse.

Pour ajouter plus tard un juge indépendant, implémenter le protocole
`Evaluator.evaluate(case, response) -> Grade` dans [scoring.py](scoring.py) et
passer cette implémentation à `run_evaluation`. Le juge peut s’appuyer sur les
critères du cas et retourner une décision motivée. Le runner actuel n’appelle
aucun juge externe.

## Repères pour la revue

Les calculs donnent leurs entrées et leur formule dans la référence de chaque
cas. Pour les cas sur les ETF et le tableau des flux, la distinction entre
gestion indicielle et active ainsi que la classification des acquisitions
d’actifs sont vérifiables dans les références suivantes.
[SEC Investor Bulletin sur les ETF](https://www.investor.gov/introduction-investing/general-resources/news-alerts/alerts-bulletins/investor-bulletins-24)
[IAS 7, tableau des flux de trésorerie](https://www.ifrs.org/issued-standards/list-of-standards/ias-7-statement-of-cash-flows.html/)

## Comparer le raisonnement de Qwen3

Depuis `ai-service`, avec Ollama et le tokenizer disponibles, lancer la passe
appariée. Cette expérience isolée utilise `OLLAMA_EVAL_MODEL` et ne passe pas par le chat Bedrock. Chaque cas est exécuté une fois avec `think=true` et une fois avec
`think=false`. L’ordre du premier mode alterne entre les cas. Une requête
d’échauffement par mode est exclue des résultats. Les deux modes passent par
le même service de streaming LangChain/Ollama, sans changement des routes
FastAPI. Utiliser un Ollama local sans autre charge concurrente.

```sh
.venv/bin/python -m app.evaluations.thinking
.venv/bin/python -m app.evaluations.thinking --id reasoning_004 --output-tokens 2048
```

La commande enregistre les réponses visibles, la latence et le temps avant
le premier fragment visible, ainsi que les compteurs d’Ollama. La présence
d’un champ de réflexion est enregistrée comme booléen. Ni son texte, ni des
compteurs de tokens de réflexion ou de réponse supposés ne sont sauvegardés.
La valeur `length` est une fin au plafond de génération. Vérifier la réponse
pour distinguer une coupure visible d’un arrêt au plafond sur un texte complet.

Pour la revue à l’aveugle, exporter les réponses et le fichier de correspondance
dans deux fichiers distincts. Ouvrir seulement le fichier `-blind.json`
pendant la notation et utiliser les identifiants `review_id` dans le fichier
de verdicts. L’import ajoute les notes et recalcule les métriques par mode.

```sh
.venv/bin/python -m app.evaluations.thinking --blind <rapport-brut.json>
.venv/bin/python -m app.evaluations.thinking --grade <rapport-brut.json> --key <fichier-review-key.json> --reviews <verdicts.json>
```

Le taux sur les réponses évaluées exclut les erreurs et les réponses en
attente. Le taux de réussite sur toutes les tentatives les inclut dans le
dénominateur.

## Stabilité des citations avec Qwen3 8B

Depuis `ai-service/`, avec Ollama et le modèle Qwen3 8B local :

```sh
LANGSMITH_TRACING=false python -m app.evaluations.citation_stability > /tmp/sapio-citation-ab.jsonl
LANGSMITH_TRACING=false python -m app.evaluations.citation_stability --recovery-probe
```

Le corpus `datasets/citation_stability.json` contient 15 cas synthétiques. Le runner compare les identifiants longs et les alias courts sur les mêmes données et avec les mêmes paramètres d’inférence. Les deux cas FMP exercent le rendu déterministe, et les deux cas ordinaires utilisent la génération existante. Les sorties brutes du corpus synthétique permettent la revue manuelle. Le score automatique vérifie le protocole et quelques attentes simples. Examiner chaque réponse acceptée dans le contexte des extraits pour juger la fidélité sémantique. Le test de correction est indépendant du chat et tente seulement de déplacer une référence déjà autorisée, sans modifier la formulation ni ajouter de preuve.

## Future production model selection

`datasets/production_model_selection.json` preserves release-gate cases for filings, GDP rate interpretation, financial observations, source-to-claim attribution, missing evidence and headings. Run these separately from the fixed alias comparison. Review semantic support manually and treat materially misleading financial interpretations as critical failures.

## Sapio RAG v1

The [RAG evaluation runbook](https://github.com/irvan24/Quantora/blob/0a87043950221204cf8398b14ad344498943594c/ai-service/app/evaluations/RAG_V1.md) covers the frozen FY2026 SEC judgments,
isolated authorization and injection fixtures, retrieval and context comparisons,
and end-to-end Spring/FastAPI checks. The [routing results and release blockers](https://github.com/irvan24/Quantora/blob/0a87043950221204cf8398b14ad344498943594c/ai-service/app/evaluations/RAG_ROUTING_RESULTS.md)
link to the published captures and manual judgments.
