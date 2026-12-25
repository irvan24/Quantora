"""Typed financial read contracts. The runtime injects the attempt grant."""

from typing import Annotated, Literal

from pydantic import BaseModel, ConfigDict, Field, StringConstraints, field_validator

from app.services.identifiers import listing_symbol

Exchange = Annotated[str, StringConstraints(strip_whitespace=True, min_length=1, max_length=24)]
Symbol = Annotated[str, StringConstraints(strip_whitespace=True, to_upper=True, pattern=r"^[A-Za-z0-9][A-Za-z0-9.\-]{0,19}$")]


class SearchCompany(BaseModel):
    """Find listing candidates by company name or ticker. Ask which listing when ambiguous."""

    model_config = ConfigDict(extra="forbid")
    query: Annotated[str, StringConstraints(strip_whitespace=True, min_length=2, max_length=64)]
    exchange: Exchange | None = None
    limit: int = Field(default=5, ge=1, le=5, strict=True)

    @field_validator("query", mode="before")
    @classmethod
    def canonical_query(cls, value):
        return listing_symbol(value) or value


class CompanyProfile(BaseModel):
    """Read identity and available metadata for an exact listing symbol. Missing fields are unavailable."""

    model_config = ConfigDict(extra="forbid")
    symbol: Symbol
    exchange: Exchange | None = None

    @field_validator("symbol", mode="before")
    @classmethod
    def canonical_symbol(cls, value):
        if (symbol := listing_symbol(value)) is None:
            raise ValueError("invalid listing symbol")
        return symbol


class FinancialStatements(CompanyProfile):
    """Read one financial metric in annual FY or quarterly Q1–Q4 periods. Values use original currency units. Unsupported or missing observations are unavailable."""

    period: Literal["annual", "quarterly"]
    metric: Literal["revenue", "operating_income", "net_income", "total_assets", "total_liabilities",
                    "operating_cash_flow", "capital_expenditure"]
    fiscal_year: int | None = Field(default=None, ge=1900, le=2200, strict=True,
                                    serialization_alias="fiscalYear")
    limit: int = Field(default=3, ge=1, le=3, strict=True)

    @field_validator("fiscal_year", mode="before")
    @classmethod
    def normalize_year(cls, value):
        # Ollama may serialize the integer year as a string in a tool call.
        if isinstance(value, str) and len(value) == 4 and value.isascii() and value.isdecimal():
            return int(value)
        return value


FINANCIAL_TOOLS = {
    "search_company": SearchCompany,
    "get_company_profile": CompanyProfile,
    "get_financial_statements": FinancialStatements,
}
