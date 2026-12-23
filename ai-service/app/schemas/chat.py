from typing import Annotated, Literal
from datetime import date, datetime
from decimal import Decimal

from pydantic import BaseModel, ConfigDict, Field, field_validator


class ChatMessage(BaseModel):
    role: Literal["user", "assistant"]
    content: str = Field(max_length=100_000)

    @field_validator("content")
    @classmethod
    def validate_content(cls, content: str) -> str:
        if not content.strip() or "\x00" in content:
            raise ValueError("Message content must not be blank")
        return content


class PlatformReference(BaseModel):
    model_config = ConfigDict(extra="forbid")
    section: Literal["Learn", "Research", "Company Details", "Financial Statements", "Valuation",
                     "Owned thesis workspace", "Business", "Thesis Builder", "Home", "Watchlist",
                     "Journal", "Plan", "Settings", "Portfolio", "Unavailable"]
    exchange: str | None = Field(default=None, pattern=r"^[A-Za-z0-9 .&-]{1,24}$")
    symbol: str | None = Field(default=None, pattern=r"^[A-Z0-9][A-Z0-9.-]{0,19}$")
    detail: str | None = Field(default=None, max_length=220, pattern=r"^[^<>\x00-\x1f]*$")


class PlatformCapability(BaseModel):
    id: str = Field(pattern=r"^[a-z0-9][a-z0-9-]{0,40}$")
    title: str = Field(min_length=1, max_length=80, pattern=r"^[^<>\x00-\x1f]*$")
    description: str = Field(max_length=180, pattern=r"^[^<>\x00-\x1f]*$")
    available: bool
    listingRequired: bool


class LearnEvidence(BaseModel):
    resourceId: str = Field(pattern=r"^learn:[a-z0-9][a-z0-9-]{0,80}$")
    title: str = Field(min_length=1, max_length=220, pattern=r"^[^<>\x00-\x1f]*$")
    topics: list[str] = Field(max_length=3)


class PublicRecord(BaseModel):
    model_config = ConfigDict(extra="forbid", allow_inf_nan=False)


Ticker = Annotated[str, Field(pattern=r"^[A-Z0-9][A-Z0-9.-]{0,19}$")]


Observation = Annotated[Decimal, Field(max_digits=40, decimal_places=12)]
FactName = Annotated[str, Field(pattern=r"^[a-zA-Z]{2,36}$")]


class FiscalYear(PublicRecord):
    fiscalYear: int = Field(ge=1900, le=2200)
    periodEnd: date
    filings: list[Annotated[str, Field(max_length=100, pattern=r"^[a-zA-Z0-9 /.-]+$")]] = Field(min_length=1, max_length=24)
    amounts: dict[FactName, Observation] = Field(max_length=12)
    percentages: dict[FactName, Observation] = Field(max_length=8)


class Series(PublicRecord):
    symbol: Ticker
    name: str = Field(max_length=250)
    exchange: str | None = None
    currency: str = Field(pattern=r"^[A-Z]{3}$")
    source: Literal["SEC EDGAR"]
    retrievedAt: datetime
    fiscalYears: list[FiscalYear] = Field(min_length=1, max_length=5)


class Filing(PublicRecord):
    cik: str
    accession: str = Field(pattern=r"^[0-9-]{10,24}$")
    reportingPeriod: date
    filedOn: date
    sourceUrl: str = Field(max_length=500)


class Disclosure(PublicRecord):
    status: str = Field(max_length=32)
    filing: Filing | None = None
    retrievedAt: datetime | None = None
    stale: bool
    excerpts: list[Annotated[str, Field(max_length=350)]] = Field(max_length=4)


class PublicFinancials(PublicRecord):
    series: list[Series] = Field(default_factory=list, max_length=2)
    businessSymbol: Ticker | None = None
    business: Disclosure | None = None


class Entity(PublicRecord):
    kind: Literal["subject", "module", "lesson", "feature", "listing", "saved", "document", "filing", "issuer"]
    title: str = Field(min_length=1, max_length=250)
    description: str = Field(max_length=1000)
    symbol: Ticker | None = None
    exchange: str | None = Field(default=None, max_length=24)
    resourceId: str | None = Field(default=None, pattern=r"^(?:learn:[a-z0-9][a-z0-9-]{0,80}|document:[0-9a-f]{64})$")
    exact: bool = False

    @field_validator("title")
    @classmethod
    def validate_filing_label(cls, value, info):
        if info.data.get("kind") == "filing" and len(value.split(" · ")) != 3:
            raise ValueError("Invalid filing label")
        return value

    def label(self):
        return self.model_dump(exclude_none=True, exclude={"resourceId"})


class PriorEvidence(BaseModel):
    evidenceId: str = Field(max_length=96)
    role: str | None = None
    citationNumber: int | None = Field(default=None, ge=1, le=15)
    sourceId: str | None = None
    sourceName: str | None = None
    provider: str | None = None
    type: str | None = None
    title: str = Field(max_length=384)
    url: str | None = None
    section: str | None = None
    documentIdentifier: str | None = None
    snapshot: str | None = Field(default=None, max_length=400)


class ChatRequest(BaseModel):
    entities: list[Entity] = Field(default_factory=list, max_length=12)
    public_financials: PublicFinancials | None = None
    messages: list[ChatMessage] = Field(min_length=1, max_length=200)

    @field_validator("messages")
    @classmethod
    def latest_question(cls, messages):
        if messages[-1].role != "user":
            raise ValueError("The last message must be a user question")
        return messages

    platform_reference: PlatformReference | None = None
    learn_available: bool | None = None
    platform_capabilities: list[PlatformCapability] = Field(default_factory=list, max_length=24)
    learn_evidence: list[LearnEvidence] = Field(default_factory=list, max_length=3)
    prior_evidence: list[PriorEvidence] = Field(default_factory=list, max_length=8)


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
    learn_selection: list[str] | None = None
    restricted: bool | None = None
