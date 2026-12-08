from types import SimpleNamespace

import pytest

from app.core.config import Settings
from app.prompts.chats import SYSTEM_PROMPT
from app.schemas.chat import ChatMessage
from app.services import context_service
from app.services.context_service import ContextBudgetError, ContextService


class CharacterTokenizer:
    """Deterministic counter for testing budgeting without downloads."""

    def encode(self, prompt, *, add_special_tokens):
        assert not add_special_tokens
        return SimpleNamespace(ids=range(len(prompt)))


def message(role, content):
    return ChatMessage(role=role, content=content)


def test_counts_full_prompt_and_drops_whole_old_turn_at_boundary():
    old = [message("user", "old"), message("assistant", "a" * 100)]
    recent = [message("user", "recent"), message("assistant", "recent reply")]
    latest = [message("user", "latest")]
    prompt = ContextService.format_prompt(recent + latest, reasoning=False)
    assert prompt == (
        f"<|im_start|>system\n{SYSTEM_PROMPT}<|im_end|>\n"
        "<|im_start|>user\nrecent<|im_end|>\n"
        "<|im_start|>assistant\nrecent reply<|im_end|>\n"
        "<|im_start|>user\nlatest /no_think<|im_end|>\n"
        "<|im_start|>assistant\n<think>\n\n</think>\n\n"
    )
    service = ContextService(Settings(llm_context_window=len(prompt) + 32, llm_max_output_tokens=24,
                                      llm_context_safety_tokens=8))
    service.tokenizer = CharacterTokenizer()
    prepared = service.prepare(old + recent + latest, reasoning=False)
    assert prepared.messages == recent + latest
    assert prepared.estimated_prompt_tokens == len(prompt)


def test_rejects_latest_user_one_token_over_budget():
    messages = [message("user", "preserve this verbatim")]
    prompt = ContextService.format_prompt(messages, reasoning=None)
    assert prompt.endswith("preserve this verbatim /think<|im_end|>\n<|im_start|>assistant\n")
    service = ContextService(Settings(llm_context_window=len(prompt) + 8, llm_max_output_tokens=8,
                                      llm_context_safety_tokens=1))
    service.tokenizer = CharacterTokenizer()
    with pytest.raises(ContextBudgetError, match="latest user message"):
        service.prepare(messages, reasoning=None)


def test_tokenizer_is_loaded_once(monkeypatch):
    downloads = []
    tokenizer = CharacterTokenizer()

    def download(*args, **kwargs):
        downloads.append((args, kwargs))
        return "tokenizer.json"

    monkeypatch.setattr(context_service, "hf_hub_download", download)
    monkeypatch.setattr(context_service, "Tokenizer", SimpleNamespace(from_file=lambda _: tokenizer))
    service = ContextService(Settings(llm_context_window=len(SYSTEM_PROMPT) + 2048))
    for _ in range(2):
        service.prepare([message("user", "hello")], reasoning=False)
    assert downloads == [(("Qwen/Qwen3-8B", "tokenizer.json"), {"revision": context_service.TOKENIZER_REVISION})]
