#!/bin/sh
set -eu

# Production image already contains the tokenizer. Never download reranker weights here.
python - <<'PY'
from huggingface_hub import hf_hub_download
from app.services.context_service import TOKENIZER_REPO, TOKENIZER_REVISION

hf_hub_download(TOKENIZER_REPO, "tokenizer.json", revision=TOKENIZER_REVISION, local_files_only=True)
PY

exec uvicorn app.main:app --host 0.0.0.0 --port "${PORT:-18000}" --workers 1
