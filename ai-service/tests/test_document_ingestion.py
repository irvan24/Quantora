import json
from io import BytesIO
from pathlib import Path

import pytest
from pypdf import PdfWriter
from pypdf.generic import DecodedStreamObject, DictionaryObject, NameObject

from app.ingestion.models import Config, Origin
from app.ingestion.parsers import IngestionError
from app.ingestion.service import Ingestor, digest, read_local


SEC = "https://www.sec.gov/Archives/edgar/data/320193/000032019326000026/test.htm"
HTML = b"""<html><nav>Ignore me</nav><div id="cookie-banner">Cookies</div>
<ix:header>Private iX facts</ix:header><script>do not run</script>
<div id="risk"><span style="font-weight:700">Item 1A. Risk Factors</span></div>
<p>Reported revenue is in USD millions. See note (1).</p>
<table><caption>USD millions</caption><thead><tr><th>Metric</th><th colspan="2">Fiscal year</th></tr>
<tr><th></th><th>2025</th><th>2024</th></tr></thead>
<tr><th>Revenue (1)</th><td><ix:nonfraction>(50)</ix:nonfraction></td><td>32</td></tr></table>
<article><footer>(1) Values are rounded.</footer></article><footer>Site links</footer></html>"""


def ingest_html(text=HTML, cfg=Config(), previous=None, **origin_fields):
    origin = Origin(format="html", title="Synthetic filing", source_id="sec-edgar", original_url=SEC, **origin_fields)
    return Ingestor(lambda text: len(text.split()), "test-words", cfg).external(
        text, origin, processing_authorized=True, previous=previous)


def test_sec_heading_financial_table_and_cleaning():
    result = ingest_html()
    table = next(block for block in result.blocks if block.kind == "table")
    assert table.section == ("Item 1A. Risk Factors",)
    assert table.locator == "risk"
    assert table.caption == "USD millions"
    assert table.cells[1].colspan == 2 and table.cells[1].header
    assert next(cell for cell in table.cells if cell.text == "(50)").column == 1
    assert "Revenue (1)" in table.text and "(50)" in table.text
    assert "(1) Values are rounded." in " ".join(chunk.text for chunk in result.chunks)
    assert all(value not in str(result.blocks) for value in ("Ignore me", "Cookies", "Private iX facts", "do not run", "Site links"))
    assert result.document.origin.cik == "320193"
    assert result.document.origin.accession == "000032019326000026"
    assert result.document.origin.filing_form is None
    assert all(chunk.source_id == "sec-edgar" and chunk.canonical_url == SEC for chunk in result.chunks)


def test_identity_versions_source_conflicts_and_configuration():
    first = ingest_html()
    duplicate = ingest_html(HTML + b"\n", previous=first.document)
    updated = ingest_html(HTML.replace(b"(50)", b"(51)"), previous=first.document)
    configured = ingest_html(cfg=Config(target=256, overlap=32), previous=first.document)
    assert duplicate.status == "unchanged" and first.document.raw_hash != duplicate.document.raw_hash
    assert [chunk.id for chunk in first.chunks] == [chunk.id for chunk in duplicate.chunks]
    assert updated.status == "updated" and updated.document.id == first.document.id
    assert updated.document.version != first.document.version
    assert configured.status == "reconfigured" and configured.previous_version == first.document.version
    with pytest.raises(IngestionError, match="sec_identity_mismatch"):
        ingest_html(cik="99")
    mirrored = first.document.origin.model_copy(update={"original_url": SEC.replace("test.htm", "copy.htm")})
    duplicate_source = Ingestor(lambda text:len(text.split()), "test-words").external(
        HTML, mirrored, processing_authorized=True, previous=first.document)
    assert duplicate_source.status == "duplicate" and duplicate_source.document.id != first.document.id


def test_token_limits_and_no_overlap_across_sections():
    paragraph = " ".join(f"number-{n}" for n in range(120))
    output = ingest_html(f"<h2>Risk</h2><p>{paragraph}</p><h2>Business</h2><p>Separate.</p>".encode(),
                         cfg=Config(target=32, overlap=6))
    assert len(output.chunks) > 3
    assert all(0 < chunk.token_count <= 32 and 0 <= chunk.overlap_tokens <= 6 for chunk in output.chunks)
    assert any(chunk.overlap_tokens for chunk in output.chunks)
    assert all(f"number-{n}" in " ".join(c.text for c in output.chunks) for n in range(120))
    assert output.chunks[-1].section == ("Business",) and output.chunks[-1].overlap_tokens == 0


def test_oversized_tables_repeat_header_without_splitting_rows():
    rows = "".join(f"<tr><td>Metric {n}</td><td>({n})</td></tr>" for n in range(20))
    table = f"<table><caption>USD millions</caption><tr><th>Metric</th><th>FY2025</th></tr>{rows}</table>"
    result = ingest_html(table.encode(), cfg=Config(target=32, overlap=4))
    assert len(result.chunks) > 1
    assert all("FY2025" in c.text and "USD millions" in c.text and c.overlap_tokens == 0 for c in result.chunks)
    assert "(19)" in result.chunks[-1].text
    unsafe = ingest_html(table.replace("th>", "td>").encode(), cfg=Config(target=32, overlap=4))
    assert unsafe.diagnostics["warnings"]["oversized_table_no_reliable_headers"] == 1
    assert unsafe.blocks and not unsafe.chunks
    years = "".join(f"<tr><td>Metric {n}</td><td>({n})</td><td>{n}</td><td>{n + 1}</td></tr>" for n in range(20))
    sec_table = (
        "<table><caption>USD millions</caption>"
        "<tr><td>Year Ended June 30,</td><td>2026</td><td>2025</td><td>2024</td></tr>"
        f"{years}</table>"
    )
    inferred = ingest_html(sec_table.encode(), cfg=Config(target=64, overlap=8))
    assert inferred.diagnostics["warnings"]["sec_year_header_inferred"] == 1
    assert len(inferred.chunks) > 1
    assert all("2026" in chunk.text and "Year Ended June 30," in chunk.text for chunk in inferred.chunks)
    dated = (
        "<div>Item 8.</div><div>Financial Statements and Supplementary Data</div>"
        "<table><caption>CONSOLIDATED STATEMENTS OF OPERATIONS</caption>"
        "<tr><td>September 26,2026</td><td>September 27,2025</td><td>September 28,2024</td></tr>"
        + "".join(f"<tr><td>Metric {n}</td><td>{n}</td><td>{n + 1}</td><td>{n + 2}</td></tr>" for n in range(20))
        + "</table>"
    )
    dated_result = ingest_html(dated.encode(), cfg=Config(target=64, overlap=8))
    table = next(block for block in dated_result.blocks if block.kind == "table")
    assert table.section == ("Item 8.",)
    assert dated_result.diagnostics["warnings"]["sec_year_header_inferred"] == 1
    assert len(dated_result.chunks) > 1
    table_chunks = [chunk for chunk in dated_result.chunks if chunk.kind == "table"]
    assert table_chunks and all("September 26,2026" in chunk.text for chunk in table_chunks)
    notes = (
        "<table><caption>Investments</caption>"
        "<tr><td>(In millions)</td><td>Fair Value</td><td>Unrealized Gains</td><td>Recorded Basis</td></tr>"
        + "".join(f"<tr><td>Security {n}</td><td>{n}</td><td>{n + 1}</td><td>{n + 2}</td></tr>" for n in range(20))
        + "</table>"
    )
    notes_result = ingest_html(notes.encode(), cfg=Config(target=64, overlap=8))
    assert notes_result.diagnostics["warnings"]["sec_year_header_inferred"] == 1
    assert len(notes_result.chunks) > 1
    assert all("Fair Value" in chunk.text and "Recorded Basis" in chunk.text
               for chunk in notes_result.chunks if chunk.kind == "table")


def _pdf(text=None, *, encrypted=False):
    writer = PdfWriter()
    page = writer.add_blank_page(350, 350)
    if text:
        page[NameObject("/Resources")] = DictionaryObject({NameObject("/Font"): DictionaryObject({
            NameObject("/F1"): DictionaryObject({NameObject("/Type"): NameObject("/Font"),
                NameObject("/Subtype"): NameObject("/Type1"), NameObject("/BaseFont"): NameObject("/Helvetica")})
        })})
        content = DecodedStreamObject()
        content.set_data(f"BT /F1 14 Tf 30 200 Td ({text}) Tj ET".encode())
        page[NameObject("/Contents")] = writer._add_object(content)
    if encrypted:
        writer.encrypt("synthetic")
    out = BytesIO()
    writer.write(out)
    return out.getvalue()


def _pdf_origin():
    return Origin(format="pdf", title="Fixture", source_id="bea", original_url="https://www.bea.gov/report.pdf")


def test_pdf_page_provenance_and_errors():
    engine = Ingestor(lambda text: len(text.split()), "test")
    output = engine.external(_pdf("GDP increased by 4.3 percent."), _pdf_origin(), processing_authorized=True)
    assert output.chunks[0].page == 1 and output.chunks[0].locator == "page=1"
    assert "4.3" in output.chunks[0].text
    for data, error in [(_pdf(), "empty_pdf"), (_pdf(encrypted=True), "encrypted_pdf"),
                        (b"not a pdf", "invalid_pdf_signature"), (b"%PDF-1.7\ntruncated", "pdf_extraction_failed")]:
        with pytest.raises(IngestionError, match=error):
            engine.external(data, _pdf_origin(), processing_authorized=True)


def test_local_source_and_size_limits(tmp_path):
    engine = Ingestor(len, "test", Config(max_bytes=100))
    origin = _pdf_origin()
    for candidate in [origin.model_copy(update={"original_url":"https://www.bea.gov.example.test/a"}), origin]:
        with pytest.raises(IngestionError, match="source_not_eligible|input_size_limit"):
            engine.external(b"a" * 101, candidate, processing_authorized=True)
    with pytest.raises(IngestionError, match="authorization"):
        engine.external(b"pdf", origin)
    (tmp_path / "source").write_bytes(b"fixture")
    (tmp_path / "link").symlink_to(tmp_path / "source")
    assert read_local(tmp_path, "source", 8) == b"fixture"
    for filename in ("../source", "link", str(tmp_path / "source")):
        with pytest.raises(IngestionError):
            read_local(tmp_path, filename, 100)


def test_learn_approval_is_bound_to_content_and_references(tmp_path):
    base = tmp_path / "courses" / "subject"
    module = base / "module"
    lesson = module / "lesson"
    lesson.mkdir(parents=True)
    (base / "subject.json").write_text(json.dumps({"id":"subject","status":"published"}))
    (module / "module.json").write_text(json.dumps({
        "id":"module","status":"published","lessons":[{"id":"test-001","slug":"lesson"}]}))
    meta = {"id":"test-001","slug":"lesson","module":"module","title":"Synthetic learning fixture",
            "language":"en","status":"draft","version":1,"sources":["source"]}
    (lesson / "metadata.json").write_text(json.dumps(meta))
    raw = b"# Investing\n\n## Risk\n\n- Prices can fall.\n"
    refs = b'[{"id":"source","title":"Synthetic reference","url":"https://www.investor.gov/"}]'
    (lesson / "lesson.md").write_bytes(raw)
    (lesson / "sources.json").write_bytes(refs)
    (lesson / "approval.json").write_text(json.dumps({"status":"approved","version":1,
        "lesson_sha256":digest(raw),"sources_sha256":digest(refs)}))
    engine = Ingestor(lambda text: len(text.split()), "test")
    with pytest.raises(IngestionError, match="not_published"):
        engine.lesson(tmp_path, "subject", "module", "lesson")
    (lesson / "metadata.json").write_text(json.dumps({**meta,"status":"published"}))
    result = engine.lesson(tmp_path, "subject", "module", "lesson")
    assert result.document.learn.references[0].id == "source"
    assert result.chunks[0].section == ("Investing", "Risk")
    (lesson / "lesson.md").write_bytes(raw + b"Changed.")
    with pytest.raises(IngestionError, match="not_approved"):
        engine.lesson(tmp_path, "subject", "module", "lesson")


@pytest.mark.parametrize(("data","error"), [(b"", "empty_document"), (b"not html", "invalid_html_signature"),
                                         (b"<html><script>nothing</script></html>", "empty_document_after_cleaning")])
def test_html_invalid_content(data, error):
    with pytest.raises(IngestionError, match=error):
        ingest_html(data)


def test_repository_learn_fixture_requires_explicit_opt_in():
    root = Path(__file__).parent / "fixtures" / "document_ingestion"
    engine = Ingestor(lambda text: len(text.split()), "test")
    with pytest.raises(IngestionError, match="synthetic_fixture"):
        engine.lesson(root, "demo", "foundations", "risk")
    result = engine.lesson(root, "demo", "foundations", "risk", allow_fixture=True)
    assert result.document.learn.fixture is True
    assert result.chunks[0].section == ("Risk and diversification", "A demonstration")


def test_pdf_image_only_detection_without_ocr():
    writer = PdfWriter()
    page = writer.add_blank_page(350, 350)
    image = DecodedStreamObject()
    image[NameObject("/Subtype")] = NameObject("/Image")
    image.set_data(b"synthetic")
    page[NameObject("/Resources")] = DictionaryObject({NameObject("/XObject"): DictionaryObject({
        NameObject("/Scan"): writer._add_object(image)})})
    buffer = BytesIO()
    writer.write(buffer)
    with pytest.raises(IngestionError, match="pdf_no_text_possible_scan"):
        Ingestor(len, "test").external(buffer.getvalue(), _pdf_origin(), processing_authorized=True)
