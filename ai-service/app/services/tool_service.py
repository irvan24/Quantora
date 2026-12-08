"""Allowlisted execution for model-requested calculator calls."""

import json
import re
from time import monotonic

from langchain_core.messages import ToolMessage
from langchain_core.utils.function_calling import convert_to_openai_tool

from app.tools.calculator import (
    calculate_cagr, calculate_compound_growth, calculate_percentage_change,
    calculate_percentage_growth, calculate_roi,
)


class ToolService:
    def __init__(self):
        self.tools = {tool.name: tool for tool in (
            calculate_percentage_growth, calculate_percentage_change,
            calculate_compound_growth, calculate_cagr, calculate_roi,
        )}
        self.schemas = [convert_to_openai_tool(tool) for tool in self.tools.values()]

    async def execute(self, call, seen, metrics):
        started = monotonic()
        name = call["name"]
        tool = self.tools.get(name)
        try:
            if tool is None:
                result = {"error": "unknown_tool"}
            elif not isinstance(call["args"], dict) or set(call["args"]) != set(tool.args):
                result = {"error": "invalid_arguments"}
            elif any(type(value) not in (str, int, float)
                     or (isinstance(value, str) and (len(value) > 64 or not re.fullmatch(
                         r"[+-]?(?:\d+(?:\.\d*)?|\.\d+)(?:[eE][+-]?\d{1,2})?", value
                     ))) for value in call["args"].values()):
                result = {"error": "invalid_arguments"}
            else:
                args = tool.args_schema.model_validate(call["args"]).model_dump()
                signature = name, tuple(sorted(args.items()))
                if signature in seen:
                    result = {"error": "duplicate_call"}
                else:
                    seen.add(signature)
                    result = await tool.ainvoke(args)
        except (ValueError, ArithmeticError, TypeError):
            result = {"error": "invalid_arguments"}
        except Exception:
            result = {"error": "execution_failed"}
        metrics.tool_events.append({"name": name if tool else "unknown", "status": result.get("error", "ok"),
                                    "duration_ms": round((monotonic() - started) * 1000, 2)})
        return ToolMessage(json.dumps(result, ensure_ascii=False), name=name, tool_call_id=call["id"],
                           status="error" if "error" in result else "success"), result
