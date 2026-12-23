from app.services.identifiers import listing_symbol
from app.tools.financial_data import CompanyProfile, SearchCompany
from app.tools.filings import Query


def test_listing_symbol_strips_prefixes_and_rejects_names():
    assert listing_symbol("$brk.b") == "BRK.B"
    assert listing_symbol("nasdaq:msft") == "MSFT"
    assert listing_symbol(" NYSE:IBM ") == "IBM"
    assert listing_symbol("ticker:CAT") == "CAT"
    assert listing_symbol("Home Depot") is None
    assert listing_symbol("") is None


def test_tool_schemas_accept_decorated_tickers():
    assert Query(symbol="$MCD", form="10K").symbol == "MCD"
    assert CompanyProfile(symbol="nasdaq:ibm").symbol == "IBM"
    assert SearchCompany(query="$CAT").query == "CAT"
