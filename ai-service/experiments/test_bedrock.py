import boto3

session = boto3.Session(
    profile_name="sapio-dev",
    region_name="eu-west-3"
)

client = session.client("bedrock-runtime")

response = client.converse(
    modelId="eu.anthropic.claude-haiku-5-5",
    messages=[
        {
            "role": "user",
            "content": [
                {"text": "Explain what an ETF is in two sentences."}
            ]
        }
    ],
    inferenceConfig={
        "maxTokens": 256
    }
)

print(response["output"]["message"]["content"])
print(response["usage"])
print(response["metrics"])