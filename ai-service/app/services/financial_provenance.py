"""Associate Spring financial observations with their known retrieval source."""

import json
from datetime import datetime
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


def attach_financial_provenance(result: dict) -> dict:
    provider = result["provider"]
    source = trusted_sources().get_source("fmp") if provider == "FMP" else None
    source_id = source.id if source and source.retrieval == "spring_financial_tools" and (
        source.availability == "conditional" and Category.STATEMENTS in source.authority) else None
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
            digest = sha256(json.dumps(identity, sort_keys=True).encode()).hexdigest()
            facts.append({**fact, "evidenceId": f"{source_id}:{digest}"})
        data = {**data, "facts": facts}
    return {**result, "data": data, "sourceId": source_id, "originalPublisher": None, "retrievedAt": retrieved_at}
