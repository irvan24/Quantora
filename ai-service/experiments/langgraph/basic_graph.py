from typing import TypedDict
from langgraph.graph import StateGraph, START, END

# construire le state
class ResearchState(TypedDict):
    question: str
    plan: list[str]
    evidence: list[str]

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
            for task in state["plan"]
        ]
    }


# creer le graph
builder = StateGraph(ResearchState)

builder.add_node("planner", planner)
builder.add_node("researcher", researcher)

builder.add_edge(START, "planner")
builder.add_edge("planner", "researcher")
builder.add_edge("researcher", END)

graph = builder.compile()

# executer le graph

result = graph.invoke({
    "question": "Analyze NVIDIA",
    "plan": [],
    "evidence": []
})

print(result)