"""Small JSON-safe checkpoint state. Access grants stay in runtime context."""

from typing import Annotated, Literal, NotRequired, TypedDict

from pydantic import BaseModel, ConfigDict, Field, StringConstraints

from app.services.trusted_sources import Category
from app.tools.web_search import Region

ShortText = Annotated[str, StringConstraints(strip_whitespace=True, min_length=1, max_length=240)]
Metric = Literal["revenue", "operating_income", "net_income", "total_assets", "total_liabilities",
                 "operating_cash_flow", "capital_expenditure"]
Capability = Literal["financial", "document", "web", "extract"]
Status = Literal["running", "completed", "partial", "abstained", "failed", "cancelled"]


class ProposedTask(BaseModel):
    model_config = ConfigDict(extra="forbid", strict=True)
    kind: Literal["financial", "document", "web"]
    query: ShortText
    expected: ShortText
    entity: ShortText | None = None
    metric: Metric | None = None
    year: int | None = Field(default=None, ge=1900, le=2200)
    period: Literal["annual", "quarterly"] = "annual"
    change: bool = False
    category: Category | None = None


class Plan(BaseModel):
    model_config = ConfigDict(extra="forbid", strict=True)
    decision: Literal["research", "clarify", "decline"]
    objective: ShortText
    jurisdiction: Region | None = None
    tasks: list[ProposedTask] = Field(max_length=6)


class ClaimReview(BaseModel):
    model_config = ConfigDict(extra="forbid", strict=True)
    supported: list[int] = Field(max_length=12)
    advisory: bool


class Task(TypedDict):
    id: str
    kind: Capability
    query: str
    expected: str
    entity: NotRequired[str]
    ticker: NotRequired[str]
    exchange: NotRequired[str]
    metric: NotRequired[Metric]
    year: NotRequired[int]
    period: NotRequired[str]
    change: NotRequired[bool]
    category: NotRequired[str]
    jurisdiction: NotRequired[str]
    evidence_id: NotRequired[str]
    supersedes: NotRequired[str]


class TaskResult(TypedDict):
    state: Literal["completed", "failed", "unavailable"]
    count: int


class Evidence(TypedDict):
    id: str
    kind: Literal["financial", "document", "web", "calculation"]
    task_ids: list[str]
    text: str
    sources: dict[str, dict]
    priority: int
    dimensions: NotRequired[list[str]]
    value: NotRequired[str]
    discovered: NotRequired[dict]


def merge_results(left: dict[str, TaskResult], right: dict[str, TaskResult]) -> dict[str, TaskResult]:
    rank = {"unavailable": 0, "failed": 1, "completed": 2}
    merged = dict(left)
    for key, candidate in right.items():
        existing = merged.get(key)
        if existing is None or (rank[candidate["state"]], candidate["count"]) > (rank[existing["state"]], existing["count"]):
            merged[key] = candidate
    return dict(sorted(merged.items()))


def merge_evidence(left: dict[str, Evidence], right: dict[str, Evidence]) -> dict[str, Evidence]:
    merged = dict(left)
    for key, item in right.items():
        existing = merged.get(key)
        if existing is None:
            merged[key] = item
            continue
        winner = min((existing, item), key=lambda entry: (entry["priority"], entry["text"], tuple(sorted(entry["sources"]))))
        merged[key] = {**winner, "task_ids": sorted(set(existing["task_ids"]) | set(item["task_ids"]))}
    return dict(sorted(merged.items()))


class ResearchState(TypedDict, total=False):
    run_id: str
    question: str
    objective: str
    jurisdiction: str | None
    tasks: list[Task]
    pending: list[Task]
    results: Annotated[dict[str, TaskResult], merge_results]
    evidence: Annotated[dict[str, Evidence], merge_evidence]
    iteration: int
    missing: list[str]
    contradictions: list[str]
    budget: dict[str, int]
    status: Status
    report: str
    citations: list[dict]
    limitations: list[str]


class WorkItem(TypedDict):
    task: Task
    discovered: dict | None
