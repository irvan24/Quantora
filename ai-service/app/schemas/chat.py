from typing import Literal

from pydantic import BaseModel, Field, field_validator


class ChatMessage(BaseModel):
    role: Literal["user", "assistant"]
    content: str

    @field_validator("content")
    @classmethod
    def validate_content(cls, content: str) -> str:
        if not content.strip():
            raise ValueError("Message content must not be blank")
        return content


class PlatformReference(BaseModel):
    section: Literal["Learn", "Research", "Company Details", "Financial Statements", "Valuation", "Owned thesis workspace"]
    symbol: str | None = Field(default=None, pattern=r"^[A-Z0-9][A-Z0-9.-]{0,19}$")
    detail: str | None = Field(default=None, max_length=220, pattern=r"^[^<>\x00-\x1f]*$")


class ChatRequest(BaseModel):
    messages: list[ChatMessage] = Field(min_length=1)
    platform_reference: PlatformReference | None = None


class FinancialFiling(BaseModel):
    cik: str
    accession: str
    form: str
    filingDate: str
    taxonomy: str
    concept: str
    unit: str
    url: str
    periodStart: str | None = None
    periodEnd: str


class Observation(BaseModel):
    symbol: str | None = None
    metric: str | None = None
    reportingPeriod: str | None = None
    observationDate: str | None = None
    currency: str | None = None
    unit: str | None = None
    methodology: str | None = None
    filings: list[FinancialFiling] | None = None


class CitationPassage(BaseModel):
    evidenceId: str
    chunkId: str
    documentVersion: str
    section: str | None = None
    page: int | None = None


class Citation(BaseModel):
    number: int
    sourceId: str
    sourceName: str
    type: str
    provider: str
    title: str
    url: str | None = None
    publicationDate: str | None = None
    retrievedAt: str | None = None
    documentIdentifier: str | None = None
    originalPublisher: str | None = None
    observations: list[Observation] | None = None
    passages: list[CitationPassage] | None = None


class ChatResponse(BaseModel):
    response: str
    citations: list[Citation] | None = None
