from dataclasses import dataclass
from functools import cached_property
from threading import Lock

from huggingface_hub import hf_hub_download
from tokenizers import Tokenizer

from app.core.config import Settings
from app.prompts.chats import SYSTEM_PROMPT
from app.schemas.chat import ChatMessage

TOKENIZER_REPO = "Qwen/Qwen3-8B"
TOKENIZER_REVISION = "b968826d9c46dd6066d109eabc6255188de91218"


class ContextBudgetError(Exception):
    pass


@dataclass(frozen=True)
class PreparedContext:
    messages: list[ChatMessage]
    estimated_prompt_tokens: int


class ContextService:
    def __init__(self, settings: Settings):
        self.prompt_budget = (
            settings.llm_context_window - settings.llm_max_output_tokens - settings.llm_context_safety_tokens
        )
        self._tokenizer_lock = Lock()

    @cached_property
    def tokenizer(self) -> Tokenizer:
        path = hf_hub_download(TOKENIZER_REPO, "tokenizer.json", revision=TOKENIZER_REVISION)
        return Tokenizer.from_file(path)

    def prepare(self, messages: list[ChatMessage], *, reasoning: bool | None, reserved_tokens: int = 0, system_suffix: str = "") -> PreparedContext:
        user_starts = [index for index, message in enumerate(messages) if message.role == "user"]
        if not user_starts:
            raise ContextBudgetError("At least one user message is required")

        latest = user_starts[-1]
        with self._tokenizer_lock:
            tokenizer = self.tokenizer

        def count(candidate: list[ChatMessage]) -> int:
            prompt = self.format_prompt(candidate, reasoning=reasoning, system_suffix=system_suffix)
            return len(tokenizer.encode(prompt, add_special_tokens=False).ids)

        budget = self.prompt_budget - reserved_tokens
        latest_tokens = count(messages[latest:latest + 1])
        if latest_tokens > budget:
            raise ContextBudgetError("The latest user message exceeds the model context budget. Shorten it and try again.")

        selected = messages[latest:]
        tokens = latest_tokens if len(selected) == 1 else count(selected)
        if tokens > budget:
            raise ContextBudgetError("The latest conversation turn exceeds the model context budget.")

        # A turn starts at a user message. Keep a contiguous suffix of whole turns.
        for start in reversed(user_starts[:-1]):
            candidate = messages[start:]
            size = count(candidate)
            if size > budget:
                break
            selected, tokens = candidate, size
        return PreparedContext(selected, tokens)

    @staticmethod
    def format_prompt(messages: list[ChatMessage], *, reasoning: bool | None, system_suffix: str = "") -> str:
        # Mirror the Ollama qwen3 chat template for system/user/assistant text.
        # Ollama defaults to thinking when the client omits the option.
        latest_user = max(i for i, message in enumerate(messages) if message.role == "user")
        chunks = [f"<|im_start|>system\n{SYSTEM_PROMPT}{system_suffix}<|im_end|>\n"]
        for index, message in enumerate(messages):
            last = index == len(messages) - 1
            suffix = ""
            if index == latest_user:
                suffix = " /no_think" if reasoning is False else " /think"
            end = "" if last and message.role == "assistant" else "<|im_end|>\n"
            chunks.append(f"<|im_start|>{message.role}\n{message.content}{suffix}{end}")
        if messages[-1].role != "assistant":
            chunks.append("<|im_start|>assistant\n")
            if reasoning is False:
                chunks.append("<think>\n\n</think>\n\n")
        return "".join(chunks)
