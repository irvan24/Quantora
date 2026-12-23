from typing import TypedDict
from langgraph.graph import StateGraph, START, END

class ResearchState(TypedDict):
    question: str
    plan: list[str]
    evidence: list[str]
    report: str

# construire les nodes
def planner(state: ResearchState):
    print("Planning...")

    return {
        "plan": [
            "Analyze revenue",
            "Analyze profitability",
            "Analyze risks"
        ]
    }


def researcher(state: ResearchState):
    print("Researching...")

    return {
        "evidence": [
            f"Research result for: {task}"
            for task in state["plan"][:2]
        ]
    }

# fonction de decission
def check_evidence(state: ResearchState):
    if len(state["evidence"]) >= 3:
        return "sufficient"

    return "insufficient"

# cree des nodes
def generate_report(state: ResearchState):
    print("Generating report...")

    return {
        "report": "\n".join(state["evidence"])
    }


def additional_research(state: ResearchState):
    print("Additional research...")

    return {
        "evidence": state["evidence"] + [
            "Additional financial evidence"
        ]
    }

# conditional nodes
builder = StateGraph(ResearchState)

builder.add_node("planner", planner)
builder.add_node("researcher", researcher)
builder.add_node("generate_report", generate_report)
builder.add_node("additional_research", additional_research)

builder.add_edge(START, "planner")
builder.add_edge("planner", "researcher")

builder.add_conditional_edges(
    "researcher",
    check_evidence,
    {
        "sufficient": "generate_report",
        "insufficient": "additional_research"
    }
)

builder.add_edge("additional_research", "generate_report")
builder.add_edge("generate_report", END)

graph = builder.compile()

# executer le graph
result = graph.invoke({
    "question": "Analyze NVIDIA",
    "plan": [],
    "evidence": [],
    "report": ""
})

print(result)