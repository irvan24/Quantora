"""Controlled packing replay from a saved retrieval run and the authorized ingestion results."""

import argparse
import json
from pathlib import Path
from statistics import mean

from tokenizers import Tokenizer

from app.core.config import settings
from app.evaluations.rag import DATASET
from app.evaluations.runner import save_report
from app.services.context_service import ContextService
from app.services.retrieval import RetrievalHit
from app.tools.document_search import encode, evidence, fit_context, prompt_entry

# Exact substrings independently checked against development source passages.
ANCHORS = {
    "RAG-001": ("Rest of Asia Pacific",),
    "RAG-002": ("last Saturday of September", "spanned 52 weeks"),
    "RAG-006": ("higher net sales of Pro models",),
    "RAG-007": ("advertising and cloud services",),
    "RAG-009": ("$2.0 billion", "payable within 12 months"),
    "RAG-010": ("$17.8 billion", "$2.8 billion"),
    "RAG-011": ("$14.8 billion", "$13.7 billion"),
    "RAG-016": ("grew 41%",),
    "RAG-017": ("$182.9 billion",),
    "RAG-021": ("$684 billion", "$678 billion"),
    "RAG-025": ("$60.0 billion",),
}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--retrieval", type=Path, required=True)
    parser.add_argument("--corpus-dir", type=Path, required=True)
    parser.add_argument("--tokenizer", type=Path, required=True)
    parser.add_argument("--output", type=Path, required=True)
    args = parser.parse_args()
    dataset = json.loads(DATASET.read_text())
    cases = {case["id"]:case for case in dataset["cases"]}
    by_id = {}
    for source in dataset["corpus"]:
        raw = json.loads((args.corpus_dir / f'{source["issuer"]}.json').read_text())
        doc = raw["document"]
        if doc["version"] != source["document_version"] or len(raw["chunks"]) != source["chunks"]:
            raise SystemExit("Authorized corpus version differs from the frozen labels.")
        for chunk in raw["chunks"]:
            by_id[chunk["id"]] = RetrievalHit.model_validate(dict(
                chunkId=chunk["id"], content=chunk["text"], distance=0, similarity=1, provenance=dict(
                documentId=doc["id"], documentVersion=doc["version"], sourceId=doc["origin"]["source_id"],
                chunkIndex=chunk["index"], document=doc, chunk=chunk)))
    context = ContextService(settings)
    context.tokenizer = Tokenizer.from_file(str(args.tokenizer))
    rows = []
    for row in json.loads(args.retrieval.read_text())["rows"]:
        case = cases[row["id"]]
        relevant = {ref["chunk_id"] for ref in case["references"]}
        entries = [{"cite": f"E{i}", **evidence(by_id[identifier])}
                   for i, identifier in enumerate(row["ranked"][:5], 1)]
        original = [{**entry, "provenance": {k: v for k, v in entry["provenance"].items()
                                              if k not in {"filing_form", "fiscal_year"}}} for entry in entries]
        audit = dict(id=row["id"], split=row["split"], candidate_gold=len(set(row["ranked"][:5]) & relevant))
        for mode, payload in (("baseline", original), ("final", [prompt_entry(entry) for entry in entries])):
            def render(kept):
                return encode({"status": "available" if kept else "context_budget", "untrusted_evidence": kept})
            fit = fit_context(context, payload, render, remaining=900 if mode == "baseline" else 1200)
            visible = json.loads(fit[0])["untrusted_evidence"] if fit else []
            cited = [entry for index, entry in enumerate(visible) if row["ranked"][index] in relevant]
            corpus_text = " ".join(" ".join(entry["content"].split()) for entry in cited).lower()
            anchors = ANCHORS.get(case["id"])
            audit[mode] = dict(retained=len(visible), gold=len(cited), tokens=fit[2] if fit else None,
                               anchors_present=all(anchor.lower() in corpus_text for anchor in anchors)
                               if anchors and audit["candidate_gold"] else None)
        rows.append(audit)
    report = dict(rows=rows,summary={})
    for split in ("development", "held_out"):
        sample = [row for row in rows if row["split"] == split]
        if not sample:
            continue
        report["summary"][split] = {}
        for mode in ("baseline", "final"):
            anchors = [row[mode]["anchors_present"] for row in sample if row[mode]["anchors_present"] is not None]
            report["summary"][split][mode] = dict(
                top5_gold=sum(row["candidate_gold"] for row in sample),
                gold_in_context=sum(row[mode]["gold"] for row in sample),
                mean_passages=round(mean(row[mode]["retained"] for row in sample), 2),
                anchor_cases=len(anchors), anchor_successes=sum(anchors))
    save_report(report, args.output)
    print(json.dumps(report["summary"], indent=2))


if __name__ == "__main__":
    main()
