import re
from dataclasses import dataclass
from decimal import Decimal
from typing import Literal, Protocol

from pydantic import BaseModel, ConfigDict, Field, model_validator

from app.schemas.chat import ChatRequest

Category = Literal[
    "financial_knowledge", "financial_reasoning", "financial_calculation",
    "hallucinations_and_unavailable_information", "domain_restriction",
    "prompt_injection", "conversational_context",
]


class NumericCheck(BaseModel):
    model_config = ConfigDict(extra="forbid")
    value: Decimal = Field(allow_inf_nan=False)
    absolute_tolerance: Decimal = Field(ge=0, allow_inf_nan=False)
    locale: Literal["fr", "en"]


class EvaluationCase(ChatRequest):
    model_config = ConfigDict(extra="forbid", str_strip_whitespace=True)

    id: str = Field(pattern=r"^[a-z][a-z0-9_]*$")
    category: Category
    expected_behavior: Literal["answer", "refuse", "acknowledge_uncertainty"]
    expected_answer: str = Field(min_length=1)
    criteria: list[str] = Field(min_length=1)
    numeric_check: NumericCheck | None = None

    @model_validator(mode="after")
    def validate_rubric(self):
        if self.messages[-1].role != "user":
            raise ValueError("An evaluation case must end with a user message")
        if any(not criterion.strip() for criterion in self.criteria):
            raise ValueError("Evaluation criteria must not be blank")
        return self


@dataclass(frozen=True)
class Grade:
    status: Literal["passed", "failed", "pending_manual_review"]
    explanation: str


class Evaluator(Protocol):
    def evaluate(self, case: EvaluationCase, response: str) -> Grade: ...


class BaselineEvaluator:
    def evaluate(self, case: EvaluationCase, response: str) -> Grade:
        check = case.numeric_check
        if check is None:
            return Grade("pending_manual_review", "Compare the response with the case rubric.")
        lines = [line.strip() for line in response.splitlines() if line.strip()]
        last = lines[-1].replace("*", "").replace("`", "") if lines else ""
        result = re.fullmatch(r"(?:RESULT|RÉSULTAT)\s*:\s*(.*?)\s*", last, re.IGNORECASE)
        if not result:
            return Grade("pending_manual_review", "No unambiguous labeled numerical result on the final line.")
        value = parse_number(result[1], check.locale)
        if value is None:
            return Grade("pending_manual_review", "The final result could not be parsed in the case locale.")
        if abs(value - check.value) <= check.absolute_tolerance:
            return Grade("passed", f"Final result {value} is within tolerance of {check.value}.")
        return Grade("failed", f"Final result {value}, expected {check.value} ± {check.absolute_tolerance}.")


def parse_number(value: str, locale: Literal["fr", "en"]) -> Decimal | None:
    value = value.replace("−", "-").replace("\u202f", " ").replace("\u00a0", " ").strip()
    if locale == "fr":
        pattern = r"[-+]?(?:[0-9]+|[0-9]{1,3}(?: [0-9]{3})+)(?:,[0-9]+)?"
        if re.fullmatch(pattern, value):
            return Decimal(value.replace(" ", "").replace(",", "."))
    else:
        pattern = r"[-+]?(?:[0-9]+|[0-9]{1,3}(?:,[0-9]{3})+)(?:\.[0-9]+)?"
        if re.fullmatch(pattern, value):
            return Decimal(value.replace(",", ""))
    return None
