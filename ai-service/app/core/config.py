from typing import Literal

from pydantic import Field, SecretStr, model_validator
from pydantic_settings import BaseSettings, SettingsConfigDict


class Settings(BaseSettings):
    llm_provider: Literal["bedrock", "deepinfra"] = "bedrock"
    deepinfra_model: Literal["deepseek-ai/DeepSeek-V4.1-Flash-1214"] = "deepseek-ai/DeepSeek-V4.1-Flash-1214"
    deepinfra_api_key: SecretStr | None = Field(default=None, exclude=True, repr=False)
    deepinfra_reasoning_effort: Literal["none", "low", "medium", "high"] = "none"
    sapio_public_demo: bool = False
    sapio_runtime: Literal["local", "production"] = "production"
    sapio_citation_diagnostic: bool = False
    llm_model: str = Field(default="eu.amazon.nova-lite-v1:0", min_length=1)
    bedrock_region: str = Field(default="eu-west-3", min_length=1)
    bedrock_aws_profile: str | None = None
    sapio_chat_service_key: SecretStr | None = Field(default=None, exclude=True, repr=False)
    ollama_eval_model: str = "qwen3:8b"
    llm_temperature: float = 0.3
    llm_timeout_seconds: float = Field(default=60.0, gt=0, allow_inf_nan=False)
    llm_stream_max_seconds: float = Field(default=300.0, gt=0, allow_inf_nan=False)
    llm_context_window: int = Field(default=8192, gt=0)
    llm_max_output_tokens: int = Field(default=1024, gt=0)
    llm_context_safety_tokens: int = Field(default=256, ge=0)
    ollama_base_url: str = "http://localhost:11434"

    llm_max_tool_rounds: int = Field(default=3, ge=1, le=10)
    llm_max_tool_calls: int = Field(default=5, ge=1, le=20)

    embedding_provider: Literal["ollama", "deepinfra"] = "ollama"
    embedding_model: str = Field(default="qwen3-embedding:0.6b", min_length=1)
    embedding_base_url: str | None = None  # Falls back to ollama_base_url.
    embedding_dimensions: int = Field(default=1024, ge=1)
    embedding_timeout_seconds: float = Field(default=30.0, gt=0, allow_inf_nan=False)
    embedding_batch_size: int = Field(default=16, ge=1, le=128)
    embedding_max_input_tokens: int = Field(default=8192, ge=64, le=32768)
    embedding_max_input_bytes: int = Field(default=65536, ge=256)
    embedding_model_revision: str | None = None
    deepinfra_embedding_model: Literal["Qwen/Qwen3-Embedding-0.6B"] = "Qwen/Qwen3-Embedding-0.6B"
    deepinfra_embedding_revision: str = "deepinfra-qwen3-embedding-0.6b-1024-v1"

    reranker_provider: Literal["local", "deepinfra"] = "local"
    reranker_model_path: str = "Qwen/Qwen3-Reranker-0.6B"
    reranker_device: str = "cpu"
    reranker_batch_size: int = Field(default=4, ge=1, le=20)
    reranker_timeout_seconds: float = Field(default=30.0, gt=0, allow_inf_nan=False)
    reranker_max_concurrency: int = Field(default=1, ge=1, le=4)
    deepinfra_reranker_model: Literal["Qwen/Qwen3-Reranker-0.6B"] = "Qwen/Qwen3-Reranker-0.6B"
    sapio_external_document_processing: bool = False

    financial_api_base_url: str | None = None
    sapio_financial_service_key: SecretStr | None = Field(default=None, exclude=True, repr=False)
    financial_api_timeout_seconds: float = Field(default=15.0, gt=0, le=30)

    sapio_document_search_enabled: bool = False
    sapio_document_reranking_enabled: bool = False
    rag_storage_base_url: str | None = None
    sapio_rag_storage_service_key: SecretStr | None = Field(default=None, exclude=True, repr=False)

    parallel_web_enabled: bool = False
    parallel_api_key: SecretStr | None = Field(default=None, exclude=True, repr=False)
    parallel_timeout_seconds: float = Field(default=12.0, gt=0, le=60)

    langsmith_tracing: bool = False
    langsmith_endpoint: str = "https://api.smith.langchain.com"
    langsmith_agent_id: str = "sapio-ai"
    langsmith_agent_environment: str = "local"
    langsmith_api_key: SecretStr | None = Field(default=None, exclude=True, repr=False)

    @model_validator(mode="after")
    def validate_context_budget(self):
        if self.sapio_citation_diagnostic and self.sapio_runtime != "local":
            raise ValueError("Citation diagnostics are local-only")
        if self.llm_provider == "deepinfra" and not self.sapio_public_demo:
            raise ValueError("DeepInfra must run in an isolated SAPIO_PUBLIC_DEMO deployment")
        if self.sapio_public_demo and (not self.sapio_chat_service_key or self.langsmith_tracing):
            raise ValueError("Public demo requires interservice authentication and disabled external tracing")
        if (self.embedding_provider == "deepinfra" or self.reranker_provider == "deepinfra") and (
                self.deepinfra_api_key is None or not self.deepinfra_api_key.get_secret_value().strip()):
            raise ValueError("DEEPINFRA_API_KEY is required for DeepInfra embeddings or reranking")
        if self.embedding_provider == "deepinfra" and self.embedding_dimensions != 1024:
            raise ValueError("DeepInfra Qwen3 embeddings must stay at 1024 dimensions")
        if self.embedding_provider == "deepinfra" and not (self.embedding_model_revision or "").strip():
            self.embedding_model_revision = self.deepinfra_embedding_revision
        if (self.sapio_public_demo and self.sapio_runtime == "production"
                and self.sapio_document_search_enabled):
            if self.embedding_provider != "deepinfra":
                raise ValueError("Public demo production must use DeepInfra embeddings")
            if self.sapio_document_reranking_enabled and self.reranker_provider != "deepinfra":
                raise ValueError("Public demo production must use DeepInfra reranking")
        if self.sapio_chat_service_key is not None:
            value = self.sapio_chat_service_key.get_secret_value()
            if not (32 <= len(value) <= 256 and all("!" <= char <= "~" for char in value)):
                raise ValueError("SAPIO_CHAT_SERVICE_KEY requires 32–256 visible ASCII characters")
        if self.llm_provider == "deepinfra":
            # Nova-era defaults leave too little room for tool results and synthesis.
            if self.llm_context_window < 32768:
                self.llm_context_window = 32768
            if self.llm_max_output_tokens < 2048:
                self.llm_max_output_tokens = 2048
            if self.llm_max_tool_rounds < 5:
                self.llm_max_tool_rounds = 5
            if self.llm_max_tool_calls < 8:
                self.llm_max_tool_calls = 8
        if self.llm_max_output_tokens + self.llm_context_safety_tokens >= self.llm_context_window:
            raise ValueError("The context window must leave room for the prompt")
        return self

    model_config = SettingsConfigDict(
        env_file=".env",
        env_file_encoding="utf-8", hide_input_in_errors=True, extra="ignore"
    )


settings = Settings()
