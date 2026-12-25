import json
from pathlib import Path

import pytest

from app.core.config import Settings
from app.services.citation_diagnostic import (
    inspect_citations, render_diagnostic_report, resolve_shadow_text, write_diagnostic,
)
from app.services.citations import document_numbers

FIRST = "web:" + "1" * 24


def test_inspect_reports_the_exact_rule_token_and_line():
    evidence = {FIRST: {"_numbers": document_numbers("Growth was 4%.")}}
    report = inspect_citations("Growth was 9%. [E1]", evidence, {"E1": FIRST}, allow_uncited_prose=True)
    finding = next(item for item in report["findings"] if item["rule"] == "unsupported_number")
    assert finding["token"] == "9%"
    assert "Growth was 9%" in finding["excerpt"]
    assert report["can_shadow_publish"] is False
    unknown = inspect_citations("Claim. [E9]", evidence, {"E1": FIRST})
    assert unknown["blocking"][0]["rule"] == "unknown_reference"
    assert unknown["can_shadow_publish"] is False
    unsafe = inspect_citations("See https://example.test [E1]", evidence, {"E1": FIRST})
    assert any(item["rule"] == "unsafe_output" for item in unsafe["blocking"])
    uncited = inspect_citations("Microsoft faces cyber risk. [E1]\nRevenue grew 12%.", evidence, {"E1": FIRST},
                                allow_uncited_prose=True)
    finding = next(item for item in uncited["findings"] if item["rule"] == "unsupported_number")
    assert finding["token"].startswith("12")
    assert uncited["can_shadow_publish"] is False
    leftover = inspect_citations("Microsoft faces cyber risk. [E1]\nSee [cite source]. [E1]", evidence, {"E1": FIRST},
                                 allow_uncited_prose=True)
    assert any(item["rule"] == "unsupported_format" for item in leftover["findings"])
    markdown = inspect_citations(
        "# Risks in the latest 10-K (year ended 30 June 2026)\n## 1. Competition\nThe filing describes competition. [E1]",
        evidence, {"E1": FIRST}, allow_uncited_prose=True)
    assert markdown["findings"] == []
    assert markdown["can_shadow_publish"] is True


def test_shadow_resolution_keeps_known_aliases_only():
    text = resolve_shadow_text("Risk. [E1]", {"E1": FIRST}, {FIRST: {}})
    assert text == f"Risk. [[cite:{FIRST}]]"


def test_diagnostic_cannot_start_in_production():
    with pytest.raises(ValueError, match="local-only"):
        Settings(sapio_runtime="production", sapio_citation_diagnostic=True,
                 sapio_chat_service_key="a" * 32)
    assert Settings().sapio_runtime == "production"
    assert Settings().sapio_citation_diagnostic is False


def test_diagnostic_file_stays_local_and_omits_private_fields(tmp_path, monkeypatch):
    monkeypatch.setenv("SAPIO_CITATION_DIAGNOSTIC_DIR", str(tmp_path))
    monkeypatch.setattr("app.services.citation_diagnostic.DIAGNOSTIC_DIR", Path(tmp_path))
    monkeypatch.setattr("app.services.citation_diagnostic.settings.sapio_citation_diagnostic", True)
    monkeypatch.setattr("app.services.citation_diagnostic.settings.sapio_runtime", "local")
    write_diagnostic("aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa", {
        "question": "Analyse Microsoft",
        "draft": "Risque. [E1]",
        "synthesis": "",
        "published": "Risque. [1](#sapio-cite-1)",
        "draft_report": {"raw": "Risque. [E1]", "normalized": "Risque. [E1]", "recognized": [], "findings": []},
        "secret": "must-not-write",
    }, public_query=True, private_evidence=False)
    saved = json.loads((tmp_path / "aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa.json").read_text())
    assert saved["draft"] == "Risque. [E1]"
    assert "secret" not in saved
    assert "must-not-write" not in json.dumps(saved)
    assert oct((tmp_path / "aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa.json").stat().st_mode & 0o777) == "0o600"


def test_chat_diagnostic_does_not_break_published_citation_markers():
    report = render_diagnostic_report(
        {"raw": "Risk. [E1] [[cite:sec-edgar:abc]] [1](#sapio-cite-1)",
         "normalized": "Risk. [E1]", "recognized": [{"label": "E1", "known": True}],
         "findings": [{"rule": "internal_marker", "token": "[[cite:", "character": "[",
                       "excerpt": "Risk. [[cite:sec-edgar:abc]]"}]},
        None, "Risk. [1](#sapio-cite-1)", True)
    assert "[[cite:" not in report
    assert "#sapio-cite-" not in report.split("Réponse publiée :", 1)[1]
