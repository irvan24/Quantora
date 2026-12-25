"""Local acquisition, eligibility, provenance and deterministic versioning."""
import hashlib
import json
import os
import re
import stat
from datetime import UTC, datetime
from pathlib import Path
from statistics import mean, median
from time import perf_counter
from typing import Callable
from urllib.parse import urlsplit, urlunsplit

from app.ingestion.chunking import split
from app.ingestion.models import Chunk, Config, Document, Learn, LearnReference, Origin, Result
from app.ingestion.parsers import IngestionError, drop_sec_noise, markup, pdf
from app.services.trusted_sources import trusted_sources
from app.tools.web_search import public_url

SLUG = re.compile(r"[a-z0-9][a-z0-9-]{0,80}")


def digest(value: bytes) -> str:
    return hashlib.sha256(value).hexdigest()


def fingerprint(value) -> str:
    return digest(json.dumps(value, ensure_ascii=False, sort_keys=True).encode())


def read_local(root: Path, relative: str, max_bytes: int) -> bytes:
    path = Path(relative)
    if path.is_absolute() or not path.parts or ".." in path.parts:
        raise IngestionError("unsafe_path")
    # Open each component relative to its already verified parent, without following symlinks.
    flags = os.O_RDONLY | os.O_NOFOLLOW
    try:
        root_fd = os.open(root, flags | os.O_DIRECTORY)
        try:
            for part in path.parts[:-1]:
                child_fd = os.open(part, flags | os.O_DIRECTORY, dir_fd=root_fd)
                os.close(root_fd)
                root_fd = child_fd
            fd = os.open(path.parts[-1], flags | os.O_NONBLOCK, dir_fd=root_fd)
            with os.fdopen(fd, "rb") as stream:
                info = os.fstat(stream.fileno())
                if not stat.S_ISREG(info.st_mode):
                    raise IngestionError("unsafe_path")
                if info.st_size > max_bytes:
                    raise IngestionError("input_size_limit")
                data = stream.read(max_bytes + 1)
        finally:
            os.close(root_fd)
    except OSError as exc:
        raise IngestionError("local_file_unavailable_or_unsafe") from exc
    if len(data) > max_bytes:
        raise IngestionError("input_size_limit")
    return data


def _read_json(root, path):
    try:
        return json.loads(read_local(root, path, 128_000))
    except (ValueError, UnicodeError) as exc:
        if isinstance(exc, IngestionError):
            raise
        raise IngestionError("invalid_editorial_metadata") from exc


def _canonical(origin, issuer_id):
    url = origin.original_url
    registry = trusted_sources()
    source = registry.resolve_source_from_url(url, issuer_id=issuer_id) if url else None
    if source is None or source.id != origin.source_id or source.retrieval not in {"reference", "verified_issuer"}:
        raise IngestionError("source_not_eligible")
    recognized = public_url(url)
    if recognized:
        return recognized[0]
    # Investor Relations and other registered sources may be authorized for local processing.
    # No path or URL is fetched by this module.
    parts = urlsplit(url)
    if parts.query or not re.fullmatch(r"/[a-zA-Z0-9/_.~+-]*", parts.path or "/") or any(
            item in {".", ".."} for item in parts.path.split("/")) or parts.path.startswith("//"):
        raise IngestionError("source_url_not_canonicalizable")
    return urlunsplit(("https", parts.hostname, parts.path or "/", "", ""))


class Ingestor:
    def __init__(self, count_tokens: Callable[[str], int], tokenizer_id: str, config: Config = Config()):
        if not tokenizer_id.strip():
            raise ValueError("A reproducible tokenizer ID is required")
        self.count = count_tokens
        self.config = config
        self.config_id = fingerprint({"version": 1, "tokenizer": tokenizer_id, **config.model_dump()})

    def external(self, data: bytes, origin: Origin, *, processing_authorized: bool = False,
                 issuer_id: str | None = None, previous: Document | None = None):
        start = perf_counter()
        if not processing_authorized or origin.format == "learn":
            raise IngestionError("local_processing_authorization_required")
        url = _canonical(origin, issuer_id)
        if origin.source_id == "sec-edgar":
            filing = re.fullmatch(r"/[Aa]rchives/edgar/data/(\d{1,10})/(\d{18})/[^/]+", urlsplit(url).path)
            if not filing or re.search(r"-index\.html?$", url, re.I):
                raise IngestionError("sec_primary_document_required")
            cik, accession = filing.groups()
            if (origin.cik and int(origin.cik) != int(cik)) or (origin.accession and origin.accession != accession):
                raise IngestionError("sec_identity_mismatch")
            origin = origin.model_copy(update={"cik": cik, "accession": accession})
        return self._ingest(data, origin, url, None, previous, start)

    def lesson(self, root: Path, subject: str, module: str, lesson: str, *, allow_fixture: bool = False, previous: Document | None = None):
        start = perf_counter()
        if not all(SLUG.fullmatch(item) for item in (subject, module, lesson)):
            raise IngestionError("unsafe_lesson_identifier")
        subject_path = f"courses/{subject}"
        module_path = f"{subject_path}/{module}"
        lesson_path = f"{module_path}/{lesson}"
        course = _read_json(root, f"{subject_path}/subject.json")
        manifest = _read_json(root, f"{module_path}/module.json")
        meta = _read_json(root, f"{lesson_path}/metadata.json")
        if (not all(isinstance(item, dict) and item.get("status") == "published" for item in (course, manifest, meta))
                or course.get("id") != subject or manifest.get("id") != module
                or meta.get("slug") != lesson or meta.get("module") != module
                or not any(isinstance(item, dict) and item.get("id") == meta.get("id") and item.get("slug") == lesson
                           for item in manifest.get("lessons", ()))):
            raise IngestionError("lesson_not_published_or_unlinked")
        raw = read_local(root, f"{lesson_path}/lesson.md", self.config.max_bytes)
        refs_raw = read_local(root, f"{lesson_path}/sources.json", 128_000)
        approval = _read_json(root, f"{lesson_path}/approval.json")
        version = meta.get("version")
        if (not isinstance(approval, dict) or type(version) is not int
                or approval.get("status") != "approved" or approval.get("version") != version
                or approval.get("lesson_sha256") != digest(raw) or approval.get("sources_sha256") != digest(refs_raw)
                or not trusted_sources().is_source_available("sapios-learn", publication_status="published",
                    editorial_approved=True, content_version=version)):
            raise IngestionError("lesson_not_approved_for_revision")
        fixture = approval.get("fixture") is True
        if fixture and not allow_fixture:
            raise IngestionError("synthetic_fixture_requires_explicit_opt_in")
        references = tuple(LearnReference(**{k: row[k] for k in LearnReference.model_fields if k in row})
                           for row in json.loads(refs_raw))
        if {ref.id for ref in references} != set(meta.get("sources", ())):
            raise IngestionError("lesson_source_manifest_mismatch")
        learn = Learn(subject=subject, module=module, lesson=meta["id"], version=version,
                      publication_status="published", approval_status="approved", fixture=fixture, references=references)
        origin = Origin(format="learn", title=meta["title"], source_id="sapios-learn", language=meta.get("language"))
        return self._ingest(raw, origin, None, learn, previous, start)

    def _ingest(self, data, origin, url, learn, previous, start):
        if not data.strip():
            raise IngestionError("empty_document")
        if len(data) > self.config.max_bytes:
            raise IngestionError("input_size_limit")
        parse_start = perf_counter()
        if origin.format == "pdf":
            blocks, warnings, phase_times = pdf(data, self.config)
            parser, version = "pypdf", "pypdf-7.4.0/1"
        else:
            try:
                raw = data.decode("utf-8-sig")
            except UnicodeError as exc:
                raise IngestionError("unsupported_text_encoding") from exc
            if origin.format == "html" and not re.search(r"<(?:!doctype\s+html|html|head|body|div|p|article|main|section|h[1-6]|table)\b", raw, re.I):
                raise IngestionError("invalid_html_signature")
            blocks, warnings, phase_times = markup(raw, learn=learn is not None, sec=origin.source_id == "sec-edgar", limit=self.config)
            parser, version = ("markdown-it+beautifulsoup", "markdown-it-4.3.0/bs4-4.15.0/1") if learn else (
                "beautifulsoup", "bs4-4.15.0/1")
        parsed = perf_counter()
        if origin.source_id == "sec-edgar":
            blocks, dropped = drop_sec_noise(blocks)
            warnings.update(dropped)
        if not blocks:
            raise IngestionError("empty_document_after_cleaning")
        if sum(len(block.text) for block in blocks) > self.config.max_characters:
            raise IngestionError("character_limit")
        raw_hash = digest(data)
        content_hash = fingerprint([block.model_dump() for block in blocks])
        document_id = fingerprint([origin.source_id, learn.lesson if learn else url])
        metadata = origin.model_dump(mode="json", exclude={"retrieved_at", "original_url"})
        document_version = fingerprint([document_id, content_hash, version, self.config_id,
                                        metadata, learn.model_dump() if learn else None])
        status = "new"
        if previous is not None:
            if previous.id != document_id:
                if previous.content_hash != content_hash and previous.raw_hash != raw_hash:
                    raise IngestionError("previous_document_identity_mismatch")
                status = "duplicate"
            elif previous.version == document_version:
                status = "unchanged"
            elif ((previous.parser_version != version or previous.config_version != self.config_id)
                  and previous.raw_hash == raw_hash and previous.learn == learn
                  and previous.origin.model_dump(mode="json", exclude={"retrieved_at", "original_url"}) == metadata):
                status = "reconfigured"
            else:
                status = "updated"
        document = Document(id=document_id, version=document_version, content_hash=content_hash, raw_hash=raw_hash,
                 parser=parser, parser_version=version, config_version=self.config_id, origin=origin, canonical_url=url,
                 learn=learn, ingested_at=datetime.now(UTC))
        chunks = []
        seen_chunks = set()
        for block, text, overlap in split(blocks, self.config, self.count, warnings):
            count = self.count(text)
            if not 0 < count <= self.config.target:
                warnings["chunk_rejected_size"] += 1
                continue
            content = digest(text.encode())
            if origin.source_id == "sec-edgar" and content in seen_chunks:
                warnings["duplicate_chunk_skipped"] += 1
                continue
            seen_chunks.add(content)
            index = len(chunks)
            chunks.append(Chunk(id=fingerprint([document_version, index, content]), document_id=document_id,
                                document_version=document_version, index=index, text=text, content_hash=content,
                                token_count=count, overlap_tokens=overlap, kind=block.kind, section=block.section,
                                page=block.page, locator=block.locator, source_id=origin.source_id, canonical_url=url))
        counts = [chunk.token_count for chunk in chunks]
        finished = perf_counter()
        diagnostics = dict(format=origin.format, parser=parser, bytes=len(data), blocks=len(blocks),
                           sections=len({block.section for block in blocks if block.section}), chunks=len(counts),
                           tokens={"min": min(counts), "mean": round(mean(counts), 2), "median": median(counts),
                                   "max": max(counts)} if counts else None,
                           target_tokens=self.config.target, target_overlap=self.config.overlap,
                           actual_overlap_tokens=sum(chunk.overlap_tokens for chunk in chunks),
                           duplicate_chunk_texts=len(chunks)-len({chunk.content_hash for chunk in chunks}),
                           parse_and_clean_ms=round((parsed-parse_start)*1000, 2),
                           chunk_ms=round((finished-parsed)*1000, 2), total_ms=round((finished-start)*1000, 2),
                           warnings=dict(warnings), **phase_times)
        if not chunks:
            diagnostics["warnings"]["no_retrieval_ready_chunks"] = 1
        return Result(document=document, blocks=tuple(blocks), chunks=tuple(chunks), status=status,
                      previous_version=previous.version if previous else None, diagnostics=diagnostics)
