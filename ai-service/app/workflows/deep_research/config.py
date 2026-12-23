from functools import cached_property

from pydantic import Field, SecretStr
from pydantic_settings import BaseSettings, SettingsConfigDict


class ResearchSettings(BaseSettings):
    model_config = SettingsConfigDict(env_prefix="SAPIO_DEEP_RESEARCH_", env_file=".env", extra="ignore")

    enabled: bool = False
    web_enabled: bool = False
    service_key: SecretStr | None = None
    checkpoint_dsn: SecretStr | None = None
    max_tasks: int = Field(6, ge=1, le=6)
    max_iterations: int = Field(2, ge=1, le=3)
    max_llm_calls: int = Field(3, ge=1, le=3)
    max_input_tokens: int = Field(14000, ge=1000, le=24000)
    max_output_tokens: int = Field(2600, ge=100, le=4096)
    max_financial_calls: int = Field(5, ge=0, le=5)
    max_document_calls: int = Field(3, ge=0, le=3)
    max_search_calls: int = Field(2, ge=0, le=2)
    max_extract_calls: int = Field(1, ge=0, le=1)
    max_calculator_calls: int = Field(2, ge=0, le=4)
    max_concurrency: int = Field(2, ge=1, le=3)
    max_runs: int = Field(2, ge=1, le=4)
    max_seconds: int = Field(150, ge=15, le=240)
    max_context_tokens: int = Field(3800, ge=512, le=6400)
    max_cost_microusd: int = Field(3000, ge=0, le=20000)
    financial_cost_microusd: int = Field(0, ge=0, le=10000)

    @cached_property
    def limits(self) -> dict[str, int]:
        return {
            "tasks": self.max_tasks, "llm": self.max_llm_calls, "input_tokens": self.max_input_tokens,
            "output_tokens": self.max_output_tokens, "financial": self.max_financial_calls,
            "document": self.max_document_calls, "web": self.max_search_calls, "extract": self.max_extract_calls,
            "calculator": self.max_calculator_calls, "passage_checks": 6, "estimated_microusd": self.max_cost_microusd,
        }


research_settings = ResearchSettings()
