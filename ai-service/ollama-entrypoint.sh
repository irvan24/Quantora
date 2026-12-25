#!/bin/sh
set -eu

ollama serve &
pid=$!

i=0
until ollama list >/dev/null 2>&1; do
  i=$((i + 1))
  if [ "$i" -gt 60 ]; then
    echo "Ollama did not start" >&2
    exit 1
  fi
  sleep 1
done

# Current Sapio embedding model. Do not substitute another checkpoint.
ollama pull qwen3-embedding:0.6b
wait "$pid"
