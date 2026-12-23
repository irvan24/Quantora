import asyncio
from langchain_ollama import ChatOllama
from app.prompts.chat import SYSTEM_PROMPT
from langchain_core.prompts import ChatPromptTemplate


async def main():
    llm = ChatOllama(
        model="qwen3:8b",
        temperature=0.3
    )

    prompt = ChatPromptTemplate.from_messages([
        ("system", SYSTEM_PROMPT),
        ("human", "{question}")
    ])

    chain = prompt | llm

    response = await chain.ainvoke({
        "question": "Explique-moi ce qu'est un ETF."
    })

    print(response.content)
    print(type(response))
    print(response.response_metadata)


if __name__ == "__main__":
    asyncio.run(main())