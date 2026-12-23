from fastapi.testclient import TestClient
from pydantic import SecretStr

from app.core.config import settings
from app.main import app
from app.routers import chat as chat_router
from unittest.mock import AsyncMock


def test_loopback_without_a_service_key_is_rejected_outside_pytest(monkeypatch):
    monkeypatch.setattr(settings, "sapio_chat_service_key", None)
    monkeypatch.delenv("PYTEST_CURRENT_TEST", raising=False)
    generate = AsyncMock()
    monkeypatch.setattr(chat_router.chat_service, "generate_response", generate)
    with TestClient(app, client=("127.0.0.1", 50000)) as client:
        response = client.post("/chat", json={"messages": [{"role": "user", "content": "What is a bond?"}]})
    assert response.status_code == 403
    generate.assert_not_called()


def test_configured_key_is_required_even_on_loopback(monkeypatch):
    monkeypatch.setattr(settings, "sapio_chat_service_key", SecretStr("x" * 36))
    generate = AsyncMock()
    monkeypatch.setattr(chat_router.chat_service, "generate_response", generate)
    with TestClient(app, client=("127.0.0.1", 50000)) as client:
        denied = client.post("/chat", json={"messages": [{"role": "user", "content": "What is a bond?"}]})
    assert denied.status_code == 403
    generate.assert_not_called()
