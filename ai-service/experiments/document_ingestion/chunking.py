from langchain_text_splitters import RecursiveCharacterTextSplitter

text = """
Apple designs and sells electronic devices.
The company operates in multiple international markets.

Apple faces strong competition from other technology companies.
Supply chain disruptions may affect production.

The company invests heavily in research and development.
Innovation remains an important part of its business strategy.
"""

splitter = RecursiveCharacterTextSplitter(
    chunk_size=80,
    chunk_overlap=30
)

chunks = splitter.split_text(text)

for index, chunk in enumerate(chunks):
    print(f"Chunk {index + 1}:")
    print(chunk)
    print("--------------------")