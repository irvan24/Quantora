from langchain_ollama import OllamaEmbeddings
from math import sqrt

embeddings = OllamaEmbeddings(
    model="qwen3-embedding:0.6b",
    base_url="http://localhost:11434"
)

documents = [
    "Apple faces risks related to supply chain disruptions.",
    "Apple's revenue increased during the fiscal year.",
    "Microsoft is expanding its cloud infrastructure.",
    "Diversification helps reduce portfolio risk.",
    "Apple is exposed to foreign exchange fluctuations."
]

query = "Quels sont les risques financiers d'Apple ?"

query_vector = embeddings.embed_query(
    "Instruct: Retrieve relevant financial passages "
    "that answer the user's question.\n"
    f"Query: {query}"
)

document_vectors = embeddings.embed_documents(documents)


def cosine_similarity(a, b):
    dot_product = sum(x * y for x, y in zip(a, b))
    norm_a = sqrt(sum(x * x for x in a))
    norm_b = sqrt(sum(y * y for y in b))

    return dot_product / (norm_a * norm_b)


results = []

for document, vector in zip(documents, document_vectors):
    score = cosine_similarity(query_vector, vector)
    results.append((document, score))

results.sort(key=lambda item: item[1], reverse=True)

for document, score in results:
    print(f"{score:.4f} | {document}")