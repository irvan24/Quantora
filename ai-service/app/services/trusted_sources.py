"""Static source policy. Classification performs no retrieval."""

import re
from datetime import date
from enum import StrEnum
from functools import lru_cache
from pathlib import Path
from typing import Annotated, Literal
from urllib.parse import urlsplit

from pydantic import BaseModel, ConfigDict, Field, StringConstraints, model_validator


class Category(StrEnum):
    STATEMENTS = "company_financial_statements"
    DISCLOSURES = "company_disclosures"
    MARKET_DATA = "financial_market_data"
    MACRO = "macroeconomics"
    MONETARY_POLICY = "monetary_policy"
    ACCOUNTING = "accounting_standards"
    REGULATION = "financial_regulation"
    TAX = "taxation"
    EDUCATION = "financial_education"
    NEWS = "financial_news"


class Authority(StrEnum):
    PRIMARY = "primary"
    STRUCTURED = "structured_provider"
    SECONDARY = "secondary"
    EDUCATIONAL = "educational"


Identifier = Annotated[str, StringConstraints(pattern=r"^[a-z][a-z0-9-]{0,62}$")]
NonEmpty = Annotated[str, StringConstraints(strip_whitespace=True, min_length=1)]
Jurisdiction = Literal["global", "US", "EU", "FR"]
HOST = re.compile(r"(?:[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?\.)+[a-z](?:[a-z0-9-]{0,61}[a-z0-9])?", re.ASCII)


def _hostname(url: str) -> str | None:
    if len(url) > 4096 or "\\" in url or any(c.isspace() or ord(c) < 32 or ord(c) == 127 for c in url):
        return None
    try:
        parts = urlsplit(url)
        host = parts.hostname
        if parts.scheme == "https" and host and parts.netloc.isascii() and parts.netloc.lower() == host and HOST.fullmatch(host):
            return host
    except ValueError:
        pass
    return None


class RegistryModel(BaseModel):
    model_config = ConfigDict(extra="forbid", frozen=True)


class EvidenceRule(RegistryModel):
    required: tuple[NonEmpty, ...] = Field(min_length=1)
    freshness: NonEmpty


class IssuerHost(RegistryModel):
    issuer_id: Identifier
    host: NonEmpty
    verified_on: date


class Source(RegistryModel):
    id: Identifier
    name: NonEmpty
    website: str | None
    hosts: tuple[NonEmpty, ...]
    jurisdiction: Jurisdiction
    languages: tuple[Annotated[str, StringConstraints(pattern=r"^[a-z]{2}$")], ...] = Field(min_length=1)
    authority: dict[Category, Authority] = Field(min_length=1)
    retrieval: Literal["reference", "spring_financial_tools", "verified_issuer", "published_content"]
    availability: Literal["registered", "conditional", "disabled"]
    usage_constraints: NonEmpty
    limitations: NonEmpty
    attribution: NonEmpty
    operational_first: tuple[Category, ...] = ()
    verified_on: date | None
    web_retrieval: bool = False
    issuer_hosts: tuple[IssuerHost, ...] = ()

    @model_validator(mode="after")
    def check_configuration(self):
        if not set(self.operational_first) <= self.authority.keys() or (
                self.operational_first and self.retrieval != "spring_financial_tools"):
            raise ValueError("Operational priority requires an integrated category")
        if self.retrieval in {"verified_issuer", "published_content"}:
            if self.hosts or self.website:
                raise ValueError("This source requires resource-level verification")
        elif not self.website or _hostname(self.website) not in self.hosts or self.verified_on is None:
            raise ValueError("Source website must match a verified allowed host")
        if self.issuer_hosts and self.retrieval != "verified_issuer":
            raise ValueError("Issuer domains are only valid for Investor Relations")
        return self


class RegistryData(RegistryModel):
    version: Literal[1]
    evidence_rules: dict[Category, EvidenceRule]
    sources: tuple[Source, ...] = Field(min_length=1)

    @model_validator(mode="after")
    def require_all_evidence_rules(self):
        if self.evidence_rules.keys() != set(Category):
            raise ValueError("Every category requires an evidence rule")
        return self


class TrustedSources:
    def __init__(self, path: Path):
        data = RegistryData.model_validate_json(path.read_text(encoding="utf-8"))
        self.version = data.version
        self._rules = data.evidence_rules
        self._sources: dict[str, Source] = {}
        self._hosts: dict[str, Source] = {}
        self._issuers: dict[str, IssuerHost] = {}
        for source in data.sources:
            if source.id in self._sources:
                raise ValueError("Duplicate source ID")
            self._sources[source.id] = source
            for host in (*source.hosts, *(item.host for item in source.issuer_hosts)):
                if not HOST.fullmatch(host) or host in self._hosts:
                    raise ValueError("Invalid or duplicate allowed host")
                self._hosts[host] = source
            self._issuers.update((item.host, item) for item in source.issuer_hosts)

    def get_source(self, source_id: str) -> Source | None:
        source = self._sources.get(source_id)
        return source.model_copy(deep=True) if source else None

    def get_evidence_rule(self, category: Category) -> EvidenceRule:
        return self._rules[category]

    def get_sources_by_category(self, category: Category) -> tuple[Source, ...]:
        return tuple(source.model_copy(deep=True) for source in self._sources.values() if category in source.authority)

    def resolve_source_from_url(self, url: str, *, issuer_id: str | None = None) -> Source | None:
        host = _hostname(url)
        if not host:
            return None
        issuer = self._issuers.get(host)
        if issuer and issuer.issuer_id != issuer_id:
            return None
        source = self._hosts.get(host)
        return source.model_copy(deep=True) if source and source.availability != "disabled" else None

    def validate_source_url(self, url: str, *, source_id: str | None = None, issuer_id: str | None = None) -> bool:
        source = self.resolve_source_from_url(url, issuer_id=issuer_id)
        return bool(source and (source_id is None or source.id == source_id))

    def get_preferred_sources(self, category: Category, jurisdiction: Jurisdiction | None = None,
                              *, operational: bool = False) -> tuple[Source, ...]:
        ranks = tuple(Authority)
        candidates = (source for source in self.get_sources_by_category(category)
                      if source.availability != "disabled"
                      and (jurisdiction is None or source.jurisdiction in {jurisdiction, "global"}))
        return tuple(sorted(candidates, key=lambda source: (
            not (operational and category in source.operational_first),
            ranks.index(source.authority[category]),
            source.jurisdiction != jurisdiction if jurisdiction else False,
        )))

    def is_source_available(self, source_id: str, *, financial_enabled: bool = False,
                            publication_status: str | None = None, editorial_approved: bool = False,
                            content_version: int | None = None) -> bool:
        source = self._sources.get(source_id)
        if source is None or source.availability != "conditional":
            return False
        if source.retrieval == "spring_financial_tools":
            return financial_enabled
        if source.retrieval == "published_content":
            return publication_status == "published" and editorial_approved and bool(content_version and content_version > 0)
        return False

    def get_source_usage_constraints(self, source_id: str) -> str | None:
        source = self._sources.get(source_id)
        return source.usage_constraints if source else None


@lru_cache(maxsize=1)
def trusted_sources() -> TrustedSources:
    return TrustedSources(Path(__file__).resolve().parents[1] / "data" / "trusted_sources.json")
