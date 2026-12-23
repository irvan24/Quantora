"""Bounded deterministic financial calculators. Rates are percentage points."""

from decimal import Decimal, ROUND_HALF_EVEN, localcontext
from typing import Annotated

from langchain_core.tools import tool
from pydantic import Field

Money = Annotated[Decimal, Field(ge=-10**12, le=10**12, decimal_places=8, allow_inf_nan=False)]
Rate = Annotated[Decimal, Field(ge=-100, le=1000, decimal_places=8, allow_inf_nan=False)]
Years = Annotated[Decimal, Field(ge=Decimal("0.01"), le=100, decimal_places=4, allow_inf_nan=False)]


def _result(value, unit, inputs, assumption):
    if not value.is_finite() or abs(value) > 10**18:
        raise ValueError("Result outside calculator range")
    rounded = value.quantize(Decimal("0.0001") if unit == "%" else Decimal("0.01"), rounding=ROUND_HALF_EVEN)
    return {"value": format(rounded, "f"), "unit": unit,
            "inputs": {name: str(number) for name, number in inputs.items()}, "assumptions": assumption}


def _difference(initial, final):
    if initial <= 0:
        raise ValueError("A positive initial value is required")
    return (final - initial) / initial * 100


@tool
def calculate_percentage_growth(amount: Money, percentage: Rate) -> dict:
    """Return a final amount after one percentage increase/decrease. 12 means 12%. Use for a known base and rate, not to infer the rate between two values."""
    with localcontext(prec=50):
        return _result(amount * (1 + percentage / 100), "amount", locals(),
                       "One hypothetical change; same unit as input.")


@tool
def calculate_percentage_change(initial_value: Money, final_value: Money) -> dict:
    """Find the total percentage change from a positive initial value to a final value. Use for two observations, not for annualization or investment ROI."""
    with localcontext(prec=50):
        return _result(_difference(initial_value, final_value), "%", locals(),
                       "Relative to the positive initial value; no annualization.")


@tool
def calculate_compound_growth(initial_amount: Money, annual_rate: Rate, years: Years) -> dict:
    """Project a nonnegative amount compounded at a fixed hypothetical annual rate. 12 means 12%. Years may be fractional. Use for known rate, not inferred CAGR."""
    with localcontext(prec=50):
        if initial_amount < 0:
            raise ValueError("Initial amount must be nonnegative")
        return _result(initial_amount * (1 + annual_rate / 100) ** years, "amount", locals(),
                       "Annual compounding, fixed hypothetical rate, no additional cash flows.")


@tool
def calculate_cagr(initial_value: Money, final_value: Money, years: Years) -> dict:
    """Infer an equivalent annual percentage growth rate over positive years from a positive starting value and nonnegative ending value. Not total percentage change."""
    with localcontext(prec=50):
        if initial_value <= 0 or final_value < 0:
            raise ValueError("CAGR requires positive initial and nonnegative final values")
        return _result(((final_value / initial_value) ** (1 / years) - 1) * 100, "%", locals(),
                       "Equivalent annual rate with no intermediate cash flows.")


@tool
def calculate_roi(initial_investment: Money, final_net_value: Money) -> dict:
    """Compute total investment ROI from positive initial cost and ending net value after costs. Do not pass profit as final_net_value; do not annualize."""
    with localcontext(prec=50):
        return _result(_difference(initial_investment, final_net_value), "%", locals(),
                       "Ending net value includes costs; no annualization.")


@tool
def calculate_difference(initial_value: Money, final_value: Money) -> dict:
    """Subtract the initial value from the final value in the same unit and scale. For two percentage rates, returns a difference in percentage points."""
    with localcontext(prec=50):
        return _result(final_value - initial_value, "amount", locals(),
                       "Absolute difference in the original unit; no currency conversion or scaling.")
