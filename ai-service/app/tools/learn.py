"""Typed Learn tools for the classic chat loop."""

import json
from typing import Annotated, Literal

from langchain_core.messages import ToolMessage
from pydantic import BaseModel, ConfigDict, Field, StringConstraints, TypeAdapter, ValidationError

from app.clients.financial_client import financial_client
from app.services.citations import DOCUMENT_DIRECTIVE

ResourceId = Annotated[str, StringConstraints(pattern=r"^learn:[a-z0-9][a-z0-9-]{0,80}$")]


class SearchLearn(BaseModel):
    """Find real Sapio Learn resources. Use it when a user wants to build a skill, implicitly or explicitly,
    or asks for courses, a learning plan, or a follow-up about a resource. For a plain definition, just explain.
    Search with the subject only, in English. Use short phrases such as 'balance sheet', not sentences.
    For a plan spanning multiple topics, make separate searches in the same round.
    An empty result means no match for that query, not that the catalogue lacks the course."""

    model_config = ConfigDict(extra="forbid", str_strip_whitespace=True)

    query: str = Field(min_length=2, max_length=160, description="A short finance topic, concept, or course name.")
    level: Literal["beginner"] | None = Field(default=None, description="Prefer beginner resources when helpful.")


class ReadLearn(BaseModel):
    """Read text, topics, duration, prerequisites, chapter outline or quiz objectives of one verified result. Use for questions
    about a specific resource, not for recommendations. Copy its exact resourceId."""

    model_config = ConfigDict(extra="forbid")
    resource_id: ResourceId


class Material(BaseModel):
    model_config = ConfigDict(extra="forbid")
    resourceId: ResourceId
    title: str = Field(min_length=1, max_length=220)
    kind: Literal["subject", "module", "lesson"]
    content: str = Field(min_length=1, max_length=12000)
    truncated: bool
    detail: str = Field(default="", max_length=260)
    topics: list[str] = Field(default_factory=list, max_length=24)
    prerequisites: list[str] = Field(default_factory=list, max_length=8)
    quizObjectives: list[str] = Field(default_factory=list, max_length=12)
    questionCount: int = Field(default=0, ge=0, le=500)


class ShowLearnResources(BaseModel):
    """Choose zero to three official Sapio Learn cards from this turn's search results. Choose an empty
    list if none is relevant. For a plan,
    choose an ordered subset including relevant prerequisites when returned. Avoid repeating a card
    unless needed. The cards contain the official titles and links; keep your prose focused on the
    learning goal, explanation, or how to use the sequence. Never write course titles or links in prose."""

    model_config = ConfigDict(extra="forbid")

    resource_ids: list[ResourceId] = Field(max_length=7, description="Copy exact resourceId fields in study order. Only the last three are displayed; place the target lesson at the end.")


class LearnResult(BaseModel):
    model_config = ConfigDict(extra="forbid")

    resourceId: ResourceId
    title: str = Field(min_length=1, max_length=220, pattern=r"^[^<>\x00-\x1f]*$")
    kind: Literal["subject", "module", "lesson"]
    detail: str = Field(max_length=260)
    topics: list[str] = Field(max_length=4)
    prerequisites: list[ResourceId] = Field(max_length=24)


TOOLS = {"search_learn": SearchLearn, "read_learn": ReadLearn, "show_learn_resources": ShowLearnResources}
SCHEMAS = [{"type": "function", "function": {
    "name": name, "description": model.__doc__, "parameters": model.model_json_schema(),
}} for name, model in TOOLS.items()]
RESULTS = TypeAdapter(Annotated[list[LearnResult], Field(max_length=7)])


async def execute(call, metrics, seen, found):
    name = call["name"]
    try:
        args = TOOLS[name].model_validate(call["args"])
        if isinstance(args, ReadLearn):
            allowed = found | {e.resourceId for e in metrics.entities if e.kind in {"lesson", "module", "subject"}}
            if args.resource_id not in allowed:
                result = {"error": "unknown_resource"}
            else:
                item = await financial_client.read_learn(args.resource_id, metrics)
                material = Material.model_validate(item) if item else None
                if (material is None or material.resourceId != args.resource_id
                        or DOCUMENT_DIRECTIVE.search(material.model_dump_json())):
                    result = {"error": "unavailable_resource"}
                else:
                    metrics.learn_selection = [material.resourceId]
                    result = {"material": material.model_dump()}
        elif isinstance(args, SearchLearn):
            signature = name, " ".join(args.query.casefold().split()), args.level
            if signature in seen:
                result = {"error": "duplicate_query"}
            else:
                seen.add(signature)
                records = await financial_client.search_learn(args.query, args.level == "beginner", metrics)
                if records is None:
                    result = {"error": "catalogue_unavailable"}
                else:
                    records = RESULTS.validate_python(records)
                    found.update(record.resourceId for record in records)
                    result = {"resources": [item.model_dump() for item in records]}
        elif (len(set(args.resource_ids)) != len(args.resource_ids)
              or not found.issuperset(args.resource_ids)):
            result = {"error": "select_unique_resources_from_this_turn"}
        else:
            metrics.learn_selection = args.resource_ids[-3:]
            result = {"selected": len(metrics.learn_selection)}
    except ValidationError as error:
        result = {"error": "invalid_arguments_or_catalogue_response",
                  "validation": sorted({item["type"] for item in error.errors()})}
    return ToolMessage(json.dumps(result, ensure_ascii=False), name=name, tool_call_id=call["id"]), result
