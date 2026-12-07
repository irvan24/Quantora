from pydantic import Field
from pydantic_settings import BaseSettings, SettingsConfigDict


class Settings(BaseSettings):
    llm_model: str = "qwen3:8b"
    llm_temperature: float = 0.3
    llm_timeout_seconds: float = Field(default=60.0, gt=0, allow_inf_nan=False)
    llm_stream_max_seconds: float = Field(default=300.0, gt=0, allow_inf_nan=False)
    llm_context_window: int = 8192
    llm_max_output_tokens: int = 1024
    ollama_base_url: str = "http://localhost:11434"

    model_config = SettingsConfigDict(
        env_file=".env",
        env_file_encoding="utf-8"
    )


settings = Settings()
