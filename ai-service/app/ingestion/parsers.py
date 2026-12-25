"""Convert parsed markup and PDF pages into located blocks."""
import re
from collections import Counter
from io import BytesIO
from time import perf_counter

from bs4 import BeautifulSoup, NavigableString, Tag
from markdown_it import MarkdownIt
from pypdf import PdfReader
from pypdf.errors import PdfReadError

from app.ingestion.models import Block, Cell, Config


class IngestionError(ValueError):
    """A stable category suitable for diagnostics without document contents."""


def clean(text: str) -> str:
    return " ".join(text.split())


def _table(node, context, warnings, *, sec):
    rows = [row for row in node.find_all("tr") if row.find_parent("table") is node]
    if len(rows) > 5000:
        warnings["table_complexity_limit"] += 1
        return None
    cells = []
    occupied = set()
    for r, row in enumerate(rows):
        col = 0
        tags = row.find_all(["td", "th"], recursive=False)
        column_headers = row.find_parent("thead") is not None or (
            len(tags) > 1 and all(tag.name == "th" and tag.get("scope") != "row" for tag in tags))
        for tag in tags:
            while (r, col) in occupied:
                col += 1
            try:
                down, across = (int(tag.get(attr, 1)) for attr in ("rowspan", "colspan"))
                if not 1 <= down <= len(rows) - r or not 1 <= across <= 64:
                    raise ValueError
            except ValueError:
                warnings["table_invalid_span"] += 1
                return None
            if len(cells) >= 5000 or col + across > 128:
                warnings["table_complexity_limit"] += 1
                return None
            coordinates = {(y, x) for y in range(r, r + down) for x in range(col, col + across)}
            if occupied & coordinates:
                warnings["table_overlapping_spans"] += 1
                return None
            occupied.update(coordinates)
            cells.append(Cell(text=clean(tag.get_text()), row=r, column=col, rowspan=down, colspan=across,
                              header=tag.name == "th" or column_headers,
                              column_header=column_headers or tag.get("scope") in {"col", "colgroup"}))
            col += across
    if not cells or node.find("table"):
        warnings["table_unresolved"] += 1
        return None
    if not any(cell.column_header for cell in cells):
        warnings["table_headers_not_semantic"] += 1
        if sec:
            # SEC filings often put period headers in ordinary td cells, including
            # dates such as "September 26, 2026" rather than a bare year.
            year_cell = re.compile(
                r"^(?:(?:January|February|March|April|May|June|July|August|September|"
                r"October|November|December|Jan|Feb|Mar|Apr|Jun|Jul|Aug|Sep|Sept|Oct|Nov|Dec)"
                r"\.?\s+\d{1,2},?\s*)?(?:19|20)\d{2}$",
                re.I,
            )
            amount_like = re.compile(r"^[$€£]?\(?-?\d[\d,]*(?:\.\d+)?\)?%?$|^[—–-]$")
            meaningful_rows = sorted({cell.row for cell in cells if cell.text})
            inferred_rows = set()
            for index, row in enumerate(meaningful_rows[:8]):
                labels = [cell.text for cell in cells if cell.row == row and cell.text]
                dated = [value for value in labels if year_cell.fullmatch(value)]
                years = {re.search(r"(?:19|20)\d{2}", value).group(0) for value in dated}
                others = [value for value in labels if value not in dated]
                if len(years) >= 2 and not any(amount_like.fullmatch(value.replace(" ", "")) for value in others):
                    inferred_rows.add(row)
                    break
                if (len(dated) == 1 and not others and index + 1 < len(meaningful_rows)):
                    nxt = meaningful_rows[index + 1]
                    next_labels = [cell.text for cell in cells if cell.row == nxt and cell.text]
                    if (len(next_labels) >= 2
                            and not any(year_cell.fullmatch(value) or amount_like.fullmatch(value.replace(" ", ""))
                                        for value in next_labels)):
                        inferred_rows.update({row, nxt})
                        break
            if not inferred_rows:
                for row in meaningful_rows[:3]:
                    labels = [cell.text for cell in cells if cell.row == row and cell.text]
                    if (len(labels) >= 3
                            and not any(year_cell.fullmatch(value) or amount_like.fullmatch(value.replace(" ", ""))
                                        or len(value) > 80 for value in labels)):
                        inferred_rows.add(row)
                        break
            if inferred_rows:
                cells = [cell.model_copy(update={"header": True, "column_header": True})
                         if cell.row in inferred_rows else cell for cell in cells]
                warnings["sec_year_header_inferred"] += 1
    caption = node.find("caption", recursive=False)
    label = clean(caption.get_text()) if caption else context
    lines = ["Table context: " + label] if label else []
    grouped = {}
    for cell in cells:
        if cell.text:
            grouped.setdefault(cell.row, []).append(cell)
    for r, row in grouped.items():
        lines.append(f"Row {r + 1}: " + " | ".join(
                f'C{cell.column + 1}' + (f' (span {cell.rowspan}×{cell.colspan})' if (cell.rowspan, cell.colspan) != (1, 1) else "")
                + f': {cell.text}' for cell in row))
    return "\n".join(lines), label, tuple(cells)


COVER = re.compile(
    r"united states\s+securities and exchange commission|commission file number|"
    r"exact name of registrant|indicate by check mark|irs employer identification|"
    r"securities registered pursuant to section 12|annual report pursuant to section 13|"
    r"transition report pursuant to section 13|table of contents|large accelerated filer",
    re.I,
)
TOC_SECTION = re.compile(r"table of contents|^index$", re.I)
INDEX_TABLE = re.compile(r"^(?:index|form 10-k index|table of contents)$", re.I)
ITEM_TOC = re.compile(r"(?:item\s+\d+[a-z]?\.?\s+[A-Za-z].{0,80}){3,}", re.I)
ITEM_SECTION = re.compile(r"(?:^|\b)(?:Part [IVX]+|Item \d+)", re.I)
PAGE_LABEL = re.compile(r".+ Form (?:10-[KQ]|8-K|20-F|DEF 14A) \| \d+$", re.I)


def drop_sec_noise(blocks: list[Block]) -> tuple[list[Block], Counter]:
    """Remove SEC covers, tables of contents and exact duplicate narrative blocks."""
    warnings = Counter()
    kept = []
    seen = set()
    started = False
    has_items = any(ITEM_SECTION.search(" ".join(block.section)) for block in blocks)
    for block in blocks:
        heading = " ".join(block.section)
        sample = block.text[:500]
        if PAGE_LABEL.fullmatch(block.text.strip()):
            warnings["sec_page_label_skipped"] += 1
            continue
        if (TOC_SECTION.search(heading)
                or (block.kind == "table" and INDEX_TABLE.fullmatch((block.caption or "").strip()))
                or (block.kind != "table" and ITEM_TOC.search(block.text) and len(block.text) < 2500)):
            warnings["sec_toc_skipped"] += 1
            continue
        if not started and has_items and not ITEM_SECTION.search(heading):
            if block.kind != "table" or COVER.search(sample):
                warnings["sec_cover_skipped"] += 1
                continue
        if not started and not has_items and COVER.search(sample):
            warnings["sec_cover_skipped"] += 1
            continue
        key = " ".join(block.text.split()).casefold()
        if block.kind != "table" and key in seen:
            warnings["duplicate_block_skipped"] += 1
            continue
        seen.add(key)
        if ITEM_SECTION.search(heading) or (block.section and not has_items):
            started = True
        kept.append(block)
    return kept, warnings


def markup(raw: str, *, learn: bool, sec: bool, limit: Config):
    started = perf_counter()
    if learn:
        raw = MarkdownIt("commonmark", {"html": False}).enable("table").render(raw)
    soup = BeautifulSoup(raw, "html.parser")
    parsed = perf_counter()
    warnings = Counter()
    for tag in soup.find_all(True):
        if not tag.name:
            continue
        style = (tag.get("style") or "").lower()
        identity = tag.get("id", "")
        site_footer = (tag.name == "footer" or tag.get("role") == "contentinfo") and not tag.find_parent(
            ["article", "main", "section"])
        if (tag.name in {"script", "style", "nav", "noscript", "iframe", "template", "ix:hidden", "ix:header"}
                or site_footer or tag.has_attr("hidden") or tag.get("aria-hidden") == "true"
                or tag.get("role") == "navigation"
                or re.search(r"display\s*:\s*none|visibility\s*:\s*hidden", style)
                or re.fullmatch(r"(?:onetrust-banner-sdk|cookie-banner|cookie-consent)", identity, re.I)):
            tag.decompose()
    cleaned = perf_counter()
    headings = []
    blocks = []
    last_text = None
    ids = set()
    root = soup.body or soup
    stack = [(iter(root.children), None)]
    pending = []
    pending_anchor = None
    block_tags = {"div", "p", "section", "article", "aside", "main", "blockquote", "ul", "ol",
                  "li", "dl", "dt", "dd", "pre", "figure", "figcaption", "header", "address", "hr"}

    def add(text, kind, anchor, **kwargs):
        if text:
            blocks.append(Block(text=text, kind=kind, section=tuple(title for _, title, _ in headings),
                                locator=anchor or (headings[-1][2] if headings else None), **kwargs))
            if len(blocks) > limit.max_blocks:
                raise IngestionError("block_limit")

    def flush():
        nonlocal last_text
        text = clean("".join(pending))
        pending.clear()
        if text:
            if text == last_text and re.fullmatch(r".+ Form 10-[KQ] \| \d+", text):
                warnings["duplicate_page_label"] += 1
            else:
                add(text, "text", pending_anchor)
                last_text = text

    while stack:
        children, inherited = stack[-1]
        child = next(children, None)
        if child is None:
            flush()
            stack.pop()
            continue
        if isinstance(child, NavigableString):
            if type(child) is NavigableString:
                if not pending:
                    pending_anchor = inherited
                pending.append(str(child))
            continue
        if not isinstance(child, Tag):
            continue
        anchor = child.get("id") or child.get("name")
        if not isinstance(anchor, str) or not re.fullmatch(r"[a-zA-Z0-9_.:-]{1,180}", anchor) or anchor in ids:
            anchor = inherited
        else:
            ids.add(anchor)
        name = child.name
        if name == "br":
            pending.append("\n")
            continue
        heading = re.fullmatch(r"h([1-6])", name)
        is_block = name in block_tags or bool(heading)
        if not (is_block or name == "table"):
            if child.find(["table", "p", "div", "h1", "h2", "h3", "ul", "ol"]):
                flush()
                stack.append((iter(child.children), anchor))
                continue
            text = child.get_text()
            if not pending:
                pending_anchor = anchor
            pending.append(text)
            continue
        flush()
        text = clean(child.get_text()) if name in {"div", "p", "li"} or heading else ""
        sec_item = (re.match(r"^(Part [IVX]+\b|Item \d+[A-Z]?\.?(?:\s+|$))", text, re.I)
                    if sec and 5 <= len(text) <= 165 and name in {"div", "p"} else None)
        if heading or sec_item:
            if sec_item and child.find("a", href=re.compile(r"^#")):
                warnings["toc_link_skipped"] += 1
                continue
            level = int(heading[1]) if heading else 1 if text.lower().startswith("part ") else 2
            headings = [(n, title, loc) for n, title, loc in headings if n < level]
            if text:
                headings.append((level, text, anchor))
                last_text = None
        elif name == "table":
            table = _table(child, last_text if last_text and len(last_text) < 280 else None, warnings, sec=sec)
            if table is None:
                # Keep the original reading order available for inspection, outside retrieval.
                add(clean(child.get_text(" ")), "unverified_layout", anchor)
            else:
                table_text, caption, cells = table
                add(table_text, "table", anchor, caption=caption, cells=cells)
        elif name == "li" and not child.find(["ul", "ol", "table"]):
            add(text, "list", anchor)
        else:
            stack.append((iter(child.children), anchor))
    return blocks, warnings, {"parse_ms": round((parsed - started) * 1000, 2),
                              "clean_ms": round((cleaned - parsed) * 1000, 2),
                              "structure_ms": round((perf_counter() - cleaned) * 1000, 2)}


def pdf(data: bytes, limit: Config):
    if not data.startswith(b"%PDF-"):
        raise IngestionError("invalid_pdf_signature")
    warnings = Counter()
    blocks = []
    total = 0
    started = perf_counter()
    cleaning = 0.0
    try:
        reader = PdfReader(BytesIO(data), strict=False)
        if reader.is_encrypted:
            raise IngestionError("encrypted_pdf")
        if len(reader.pages) > limit.max_pages:
            raise IngestionError("page_limit")
        for index, page in enumerate(reader.pages, 1):
            text = page.extract_text(extraction_mode="layout") or ""
            total += len(text)
            if total > limit.max_characters:
                raise IngestionError("character_limit")
            if not text.strip():
                resources = page.get("/Resources")
                objects = resources.get_object().get("/XObject") if resources else None
                image = objects and any(item.get_object().get("/Subtype") in {"/Image", "/Form"}
                                        for item in objects.get_object().values())
                warnings["page_no_text_possible_scan" if image else "empty_pdf_page"] += 1
                continue
            clean_started = perf_counter()
            for part in re.split(r"\n[ \t]*\n", text):
                if not part.strip():
                    continue
                # A page layout cannot establish the relationship between financial cells.
                rows = part.splitlines()
                table_like = any(re.search(r" {2,}[-(]?\d[\d.,%)]* {2,}[-(]?\d", row) for row in rows)
                table_like |= sum(bool(re.fullmatch(r"[-+]?\d+(?:[.,]\d+)?%?", row.strip())) for row in rows) >= 3
                if table_like:
                    warnings["pdf_table_layout_unverified"] += 1
                blocks.append(Block(kind="unverified_layout" if table_like else "pdf_text",
                                    text=part.strip(), page=index, locator=f"page={index}"))
                if len(blocks) > limit.max_blocks:
                    raise IngestionError("block_limit")
            cleaning += perf_counter() - clean_started
    except IngestionError:
        raise
    except (PdfReadError, TypeError, KeyError, ValueError, RecursionError, NotImplementedError, OSError) as exc:
        raise IngestionError("pdf_extraction_failed") from exc
    if not blocks:
        raise IngestionError("pdf_no_text_possible_scan" if warnings["page_no_text_possible_scan"] else "empty_pdf")
    return blocks, warnings, {"parse_ms": round((perf_counter() - started - cleaning) * 1000, 2),
                              "clean_ms": round(cleaning * 1000, 2)}
