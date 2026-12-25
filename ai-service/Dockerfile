# syntax=docker/dockerfile:1

FROM python:3.13-slim-trixie
WORKDIR /app

ENV PYTHONDONTWRITEBYTECODE=1 \
    PYTHONUNBUFFERED=1 \
    PIP_DISABLE_PIP_VERSION_CHECK=1 \
    HF_HOME=/models/huggingface \
    PORT=18000

RUN apt-get update \
    && apt-get install -y --no-install-recommends curl \
    && rm -rf /var/lib/apt/lists/* \
    && useradd --system --uid 10001 --create-home sapio \
    && mkdir -p /models/huggingface \
    && chown -R sapio:sapio /models /app

COPY requirements.txt ./
RUN pip install --no-cache-dir -r requirements.txt

COPY app app
COPY docker-entrypoint.sh /app/docker-entrypoint.sh
RUN python - <<'PY'
from huggingface_hub import hf_hub_download
hf_hub_download("Qwen/Qwen3-8B", "tokenizer.json", revision="b968826d9c46dd6066d109eabc6255188de91218")
PY
RUN chmod +x /app/docker-entrypoint.sh && chown -R sapio:sapio /app /models

USER sapio
EXPOSE 18000
HEALTHCHECK --interval=30s --timeout=5s --start-period=60s --retries=3 \
    CMD curl -fsS "http://127.0.0.1:${PORT}/health" || exit 1
ENTRYPOINT ["/app/docker-entrypoint.sh"]
