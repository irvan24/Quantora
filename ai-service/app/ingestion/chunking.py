"""Section-aware chunking with an injected token counter."""
from collections import Counter
import re
from typing import Callable

from app.ingestion.models import Block, Config


def _prefix(text, budget, count):
    left, right = 0, min(len(text), max(1, budget * 4))
    while count(text[:right]) <= budget:
        if right == len(text):
            return right
        left, right = right, min(len(text), right * 2)
    while left < right:
        middle = (left + right + 1) // 2
        if count(text[:middle]) <= budget:
            left = middle
        else:
            right = middle - 1
    return left


def _parts(text, budget, overlap, count, body_count):
    start, previous_end = 0, 0
    while start < len(text):
        end = start + _prefix(text[start:], budget, count)
        if end <= previous_end:
            start = previous_end
            end = start + _prefix(text[start:], budget, count)
        if end <= start:
            return
        if end < len(text):
            bounded = text[start:end]
            for pattern in (r"\n\n", r"(?<=[.!?;])\s+", r"\s+"):
                matches = list(re.finditer(pattern, bounded))
                if matches and start + matches[-1].end() > max(previous_end, start + len(bounded) // 2):
                    end = start + matches[-1].end()
                    break
        piece = text[start:end].strip()
        if piece:
            yield piece, body_count(text[start:min(end, previous_end)].strip()) if start < previous_end else 0
        if end == len(text):
            break
        previous_end = end
        # Prefer word boundaries and never overlap beyond the requested token ceiling.
        boundary = end
        for match in reversed(list(re.finditer(r"\s+", text[start:end]))):
            candidate = start + match.end()
            if body_count(text[candidate:end].strip()) > overlap:
                break
            boundary = candidate
        start = boundary


def _table_parts(block, budget, count, warnings):
    if count(block.text) <= budget:
        yield block.text, 0
        return
    warnings["oversized_table"] += 1
    header_rows = {cell.row for cell in block.cells if cell.column_header}
    if not header_rows or header_rows != set(range(min(header_rows), max(header_rows) + 1)):
        warnings["oversized_table_no_reliable_headers"] += 1
        return
    stop = max(header_rows) + 1
    body_cells = [cell for cell in block.cells if cell.row >= stop]
    if (not body_cells or any(cell.rowspan != 1 for cell in body_cells)
            or any(cell.row + cell.rowspan > stop for cell in block.cells if cell.row < stop)):
        warnings["oversized_table_spanning_rows"] += 1
        return
    headers, rows = [], []
    for line in block.text.splitlines():
        match = re.match(r"^Row (\d+): ", line)
        (headers if not match or int(match[1]) <= stop else rows).append(line)
    header = "\n".join(headers)
    window = header
    for row in rows:
        if count(header + "\n" + row) > budget:
            warnings["oversized_table_row_rejected"] += 1
            continue
        if count(window + "\n" + row) > budget:
            yield window, 0
            window = header
        window += "\n" + row
    if window != header:
        yield window, 0


def split(blocks: list[Block], config: Config, count: Callable[[str], int], warnings: Counter):
    group = []
    previous = None

    def flush():
        if not group:
            return
        first = group[0]
        if first.kind in {"table", "unverified_layout"}:
            if first.kind == "table":
                prefix = " > ".join(first.section)
                combine = lambda text: f"{prefix}\n\n{text}" if prefix else text
                for text, overlap in _table_parts(first, config.target, lambda text: count(combine(text)), warnings):
                    yield first, combine(text), overlap
            else:
                warnings["unverified_block_excluded"] += 1
            return
        text = "\n\n".join(block.text for block in group)
        prefix = " > ".join(first.section)
        combine = lambda body: f"{prefix}\n\n{body}" if prefix else body
        if prefix and count(combine("x")) >= config.target:
            warnings["oversized_section_label"] += 1
            combine = lambda body: body
        if count(combine(text)) > config.target:
            warnings["oversized_text_group"] += 1
        for part, overlap in _parts(text, config.target, config.overlap, count=lambda body: count(combine(body)), body_count=count):
            # Overlap covers body tokens. The repeated hierarchy is separate.
            yield first, combine(part), overlap

    for block in blocks:
        key = (block.kind, block.section, block.page, block.locator)
        if group and (previous != key or block.kind in {"table", "unverified_layout"}):
            yield from flush()
            group.clear()
        group.append(block)
        previous = key
    yield from flush()
