"""Immutable contracts for local document ingestion."""
from datetime import date, datetime
from typing import Literal

from pydantic import AwareDatetime, BaseModel, ConfigDict, Field, model_validator


class Record(BaseModel):
    model_config = ConfigDict(frozen=True, extra="forbid")


class Origin(Record):
    format: Literal["html", "pdf", "learn"]
    title: str = Field(min_length=1, max_length=400)
    source_id: str = Field(pattern=r"^[a-z][a-z0-9-]{0,62}$")
    original_url: str | None = Field(default=None, max_length=384)
    publisher: str | None = None
    company: str | None = None
    ticker: str | None = None
    exchange: str | None = None
    cik: str | None = Field(default=None, pattern=r"^[0-9]{1,10}$")
    accession: str | None = Field(default=None, pattern=r"^[0-9]{18}$")
    filing_form: Literal["10-K", "10-Q", "8-K", "20-F", "DEF 14A",
                         "10-K/A", "10-Q/A", "8-K/A", "20-F/A"] | None = None
    fiscal_year: int | None = Field(default=None, ge=1900, le=2200)
    fiscal_period: str | None = None
    publication_date: date | None = None
    retrieved_at: AwareDatetime | None = None
    language: str | None = Field(default=None, pattern=r"^[a-z]{2}(?:-[A-Z]{2})?$")


class Config(Record):
    target: int = Field(default=512, ge=32, le=4096)
    overlap: int = Field(default=64, ge=0, le=1024)
    max_bytes: int = Field(default=8_000_000, ge=1, le=32_000_000)
    max_pages: int = Field(default=250, ge=1, le=1000)
    max_characters: int = Field(default=3_000_000, ge=1, le=10_000_000)
    max_blocks: int = Field(default=30_000, ge=1, le=100_000)

    @model_validator(mode="after")
    def check_overlap(self):
        if self.overlap >= self.target:
            raise ValueError("overlap must be smaller than target")
        return self


class Learn(Record):
    subject: str
    module: str
    lesson: str
    version: int = Field(ge=1)
    publication_status: Literal["published"]
    approval_status: Literal["approved"]
    fixture: bool = False
    references: tuple["LearnReference", ...]


class LearnReference(Record):
    id: str
    title: str
    url: str
    publisher: str | None = None
    locator: str | None = None


class Cell(Record):
    text: str
    row: int
    column: int
    rowspan: int = 1
    colspan: int = 1
    header: bool = False
    column_header: bool = False


class Block(Record):
    kind: Literal["text", "list", "table", "pdf_text", "unverified_layout"]
    text: str = Field(min_length=1)
    section: tuple[str, ...] = ()
    page: int | None = Field(default=None, ge=1)
    locator: str | None = None
    caption: str | None = None
    cells: tuple[Cell, ...] = ()


class Document(Record):
    id: str
    version: str
    content_hash: str
    raw_hash: str
    parser: str
    parser_version: str
    config_version: str
    origin: Origin
    canonical_url: str | None
    learn: Learn | None = None
    ingested_at: datetime


class Chunk(Record):
    id: str
    document_id: str
    document_version: str
    index: int = Field(ge=0)
    text: str = Field(min_length=1)
    content_hash: str
    token_count: int = Field(gt=0)
    overlap_tokens: int = Field(ge=0)
    kind: Literal["text", "list", "table", "pdf_text"]
    section: tuple[str, ...]
    page: int | None
    locator: str | None
    source_id: str
    canonical_url: str | None


class Result(Record):
    document: Document
    blocks: tuple[Block, ...]
    chunks: tuple[Chunk, ...]
    status: Literal["new", "unchanged", "duplicate", "updated", "reconfigured"]
    previous_version: str | None
    diagnostics: dict
