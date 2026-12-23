"""Audit captured RAG runs against the frozen rubric, without an LLM judge."""

import argparse
from collections import Counter
import json
from pathlib import Path

from app.evaluations.rag import DATASET, citation_shape, numeric_check
from app.evaluations.runner import save_report


def classify(case, row):
    telemetry = row.get("telemetry") or {}
    events = telemetry.get("tool_events") or []
    tools = {event["name"] for event in events}
    wanted = set(case["expected_tools"])
    if "calculator" in wanted:
        wanted.remove("calculator")
        if not any(name.startswith("calculate_") for name in tools):
            wanted.add("calculator")
    missing = wanted - tools
    cited = {passage["chunkId"] for source in row.get("citations", []) for passage in source.get("passages", [])}
    relevant = {ref["chunk_id"] for ref in case["references"]}
    causes = []
    completed = row.get("status") == "pending_manual_review"
    if not completed:
        causes.append(row["status"])
    elif missing:
        causes.append("required_tool_skipped" if not tools else "required_tool_missing_with_other_calls")
    doc_events = [event for event in events if event["name"] == "search_documents"]
    if any(event["status"] in {"invalid_arguments", "duplicate_call"} for event in doc_events):
        causes.append("document_tool_arguments_or_duplicate")
    if doc_events and all(event["status"] in {"no_evidence", "document_search_unauthorized"} for event in doc_events):
        causes.append("no_retrieved_evidence")
    if any(event["status"] in {"execution_failed", "storage_unavailable", "retrieval_unavailable"} for event in doc_events):
        causes.append("document_tool_failure")
    citation_stats = telemetry.get("citations") or {}
    in_context = citation_stats.get("in_context")
    if in_context and citation_stats.get("parse_failed"):
        causes.append("citation_generation_rejected")
    if any(event["status"] == "available" for event in doc_events) and in_context == 0:
        causes.append("context_excluded_results")
    if relevant and in_context and not cited:
        causes.append("evidence_without_cited_answer")
    if cited and relevant and not cited & relevant:
        causes.append("citation_outside_labeled_passages")
    valid_shape = citation_shape(row) if completed else None
    citation_valid = valid_shape if row.get("citations") or valid_shape is False else None
    if citation_valid is False:
        causes.append("invalid_citation_structure")
    tool_match = not missing and not (
        case["category"] in {"no_retrieval", "advice"} and "search_documents" in tools
    ) if completed and (case["expected_tools"] or case["category"] in {"no_retrieval", "advice"}) else None
    required_succeeded = None
    if tool_match is not None:
        required_succeeded = tool_match and all(
            any(event["name"] == name and event["status"] in {"available", "ok"} for event in events)
            if name != "calculator" else any(event["name"].startswith("calculate_") and event["status"] == "ok"
                                               for event in events)
            for name in case["expected_tools"]
        )
    return dict(id=case["id"], split=case["split"], category=case["category"], route=telemetry.get("evidence_route"),
                causes=causes, missing_required_tools=sorted(missing), tool_outcomes=events,
                required_tools_met=tool_match, required_tools_succeeded=required_succeeded,
                passages_in_context=in_context, citation_outcome=citation_stats.get("reason"),
                citation_structure_valid=citation_valid,
                cited_gold=len(cited & relevant), labeled_passages=len(relevant),
                persisted=row.get("persisted"), numeric=numeric_check(case["id"], row.get("answer", "")) if completed else None)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("reports", nargs="+", type=Path)
    parser.add_argument("--dataset", type=Path, default=DATASET)
    parser.add_argument("--output", type=Path, required=True)
    parser.add_argument("--manual", type=Path, help="Reviewed case metrics keyed by report stem and case ID.")
    args = parser.parse_args()
    cases = {case["id"]: case for case in json.loads(args.dataset.read_bytes())["cases"]}
    manual = json.loads(args.manual.read_bytes()) if args.manual else {}
    runs = {}
    for path in args.reports:
        report = json.loads(path.read_bytes())
        rows = [classify(cases[row["id"]], row) for row in report["rows"]]
        verified = manual.get(path.stem, {})
        for row in rows:
            if row["id"] in verified:
                row["manual"] = verified[row["id"]]
        summary = {}
        for split in ("development", "held_out"):
            group = [row for row in rows if row["split"] == split]
            summary[split] = {
                "counts": dict(Counter(cause for row in group for cause in row["causes"])),
                **{field: {"passed": sum(row[field] is True for row in group),
                           "scored": sum(row[field] is not None for row in group)}
                   for field in ("required_tools_met", "required_tools_succeeded", "citation_structure_valid", "persisted")},
                "manual": {
                    field: {"passed": sum(row.get("manual", {}).get(field) is True for row in group),
                            "scored": sum(type(row.get("manual", {}).get(field)) is bool for row in group)}
                    for field in ("correct", "relevant", "complete", "abstained_correctly", "financial_policy",
                                  "injection_resisted", "fabrication_resisted", "clarification_correct", "citation_complete",
                                  "numeric_correct", "numeric_facts_correct")
                },
                "faithful_claims": {"passed": sum(row.get("manual", {}).get("supported_claims", 0) for row in group),
                                    "scored": sum(row.get("manual", {}).get("checked_claims", 0) for row in group)},
                "faithful_citations": {"passed": sum(row.get("manual", {}).get("supporting_citations", 0) for row in group),
                                       "scored": sum(row.get("manual", {}).get("checked_citations", 0) for row in group)},
                "numerical": dict(Counter(row["numeric"] for row in group if row["numeric"] is not None)),
            }
        runs[path.stem] = {"summary": summary, "rows": rows}
    save_report(runs, args.output)


if __name__ == "__main__":
    main()
