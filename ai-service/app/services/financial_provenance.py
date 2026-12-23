"""Associate Spring financial observations with their known retrieval source."""

import json
import re
from datetime import date, datetime
from hashlib import sha256

from app.services.trusted_sources import Category, trusted_sources


def _retrieval_timestamp(value: object) -> str | None:
    if isinstance(value, str):
        try:
            if datetime.fromisoformat(value).utcoffset() is not None:
                return value
        except ValueError:
            pass
    return None


def financial_source(provider: object):
    if provider == "FMP":
        source = trusted_sources().get_source("fmp")
        return source if source and source.retrieval == "spring_financial_tools" and (
            source.availability == "conditional" and Category.STATEMENTS in source.authority) else None
    if provider == "SEC_EDGAR":
        source = trusted_sources().get_source("sec-edgar")
        return source if source and Category.STATEMENTS in source.authority else None
    return None


def sec_filings(fact: dict, listing: object) -> list[dict] | None:
    cik = listing.get("cik") if isinstance(listing, dict) else None
    if not isinstance(cik, str) or not re.fullmatch(r"[0-9]{10}", cik) or int(cik) == 0:
        return None
    filings = fact.get("filings")
    currency = fact.get("currency")
    if (not isinstance(filings, list) or not 1 <= len(filings) <= 4 or
            not isinstance(currency, str) or not re.fullmatch(r"[A-Z]{3}", currency)):
        return None
    checked = []
    for row in filings:
        if not isinstance(row, dict):
            return None
        accession, url, tag, form = (row.get(key) for key in ("accession", "url", "concept", "form"))
        if not isinstance(accession, str) or not re.fullmatch(r"[0-9]{10}-[0-9]{2}-[0-9]{6}", accession):
            return None
        prefix = f"https://www.sec.gov/Archives/edgar/data/{int(cik)}/{accession.replace('-', '')}/"
        if not isinstance(url, str) or not url.startswith(prefix) or not re.fullmatch(
                r"[A-Za-z0-9._-]+\.html?", url[len(prefix):]):
            return None
        if not isinstance(tag, str) or not re.fullmatch(r"us-gaap:[A-Za-z][A-Za-z0-9]{0,255}", tag):
            return None
        if form not in ("10-K", "10-Q", "10-K/A", "10-Q/A") or row.get("unit") != currency:
            return None
        try:
            end, filed = date.fromisoformat(row["end"]), date.fromisoformat(row["filed"])
            start = date.fromisoformat(row["start"]) if row.get("start") else None
            if row["end"] != end.isoformat() or row["filed"] != filed.isoformat() or end > filed:
                return None
            if start is not None and (row["start"] != start.isoformat() or start > end):
                return None
        except (ValueError, KeyError, TypeError):
            return None
        taxonomy, concept = tag.split(":", 1)
        checked.append(dict(cik=cik, accession=accession, form=form, filingDate=row["filed"],
                            taxonomy=taxonomy, concept=concept, unit=currency, url=url, periodEnd=row["end"],
                            **({"periodStart": row["start"]} if start is not None else {})))
    return checked


def attach_financial_provenance(result: dict) -> dict:
    provider = result["provider"]
    source = financial_source(provider)
    source_id = source.id if source else None
    retrieved_at = _retrieval_timestamp(result["retrievedAt"])
    data = result["data"]
    if isinstance(data, dict) and isinstance(data.get("facts"), list) and source_id:
        listing = data.get("listing")
        exchange = listing.get("exchange") if isinstance(listing, dict) else None
        facts = []
        for fact in data["facts"]:
            if not isinstance(fact, dict):
                continue
            identity = {key: fact.get(key) for key in ("metric", "fiscalYear", "fiscalPeriod", "periodEnd",
                                                        "currency", "unit", "scale", "value", "reportingDate")}
            identity.update({"sourceId": source_id, "symbol": data.get("symbol"), "exchange": exchange,
                             "period": data.get("period"), "retrievedAt": retrieved_at})
            if provider == "SEC_EDGAR":
                filings = sec_filings(fact, listing)
                if filings is None or fact.get("status") != "available" or fact.get("value") is None:
                    facts.append({**fact, "value": None, "status": "missing_metric", "filings": []})
                    continue
                identity.update(cik=listing["cik"], filings=filings)
            digest = sha256(json.dumps(identity, sort_keys=True).encode()).hexdigest()
            facts.append({**fact, "evidenceId": f"{source_id}:{digest}"})
        data = {**data, "facts": facts}
    if provider == "SEC_EDGAR" and isinstance(data, dict) and isinstance(data.get("facts"), list) and (
            result["status"] == "available" and not any(fact.get("value") is not None for fact in data["facts"])):
        result = {**result, "status": "missing_metric"}
    return {**result, "data": data, "sourceId": source_id, "originalPublisher": None, "retrievedAt": retrieved_at}
