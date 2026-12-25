#!/bin/sh
set -eu

# Keep the current tokenizer, embedding client and optional reranker.
# Weights stay on the mounted cache; retrieval never downloads during a chat.
python - <<'PY'
from huggingface_hub import hf_hub_download, snapshot_download
from app.services.context_service import TOKENIZER_REPO, TOKENIZER_REVISION
from app.core.config import settings

hf_hub_download(TOKENIZER_REPO, "tokenizer.json", revision=TOKENIZER_REVISION)
if settings.sapio_document_reranking_enabled:
    snapshot_download(settings.reranker_model_path)
PY

exec uvicorn app.main:app --host 0.0.0.0 --port "${PORT:-18000}"
