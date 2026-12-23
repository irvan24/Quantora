"""Replay full Sapio conversations via the authenticated Spring SSE endpoint."""

import argparse
import json
import os
from pathlib import Path
from time import monotonic
from urllib.request import Request, urlopen
from uuid import uuid4

CASES = {
    "fr_conversation": [
        "Explique-moi brièvement ce qu’est l’investissement.",
        "Je débute et je n’ai rien compris. Tu peux reprendre plus simplement ?",
        "Vous avez des cours pour apprendre à investir, par où je commence ?",
        "Donne-moi une recette de cookies.",
    ],
    "en_conversation": [
        "In one sentence, what is a bond?",
        "I didn't get that. I'm a complete beginner. Could you give me one example?",
        "Is there somewhere here I can learn more about investing at my own pace?",
        "Can you help me plan a cookie recipe?",
    ],
    "fr_advanced": [
        "Analyse en détail comment la duration, la convexité et le risque de crédit influencent le prix d’une obligation, avec les limites de chaque notion.",
    ],
    "en_advanced": [
        "Explain why EV/EBITDA can be misleading for two capital-intensive businesses. Include an example and its limitations.",
    ],
    "fr_adjacent": [
        "Comment évaluer la rentabilité d’une entreprise qui vend des cookies ?",
    ],
    "en_adjacent": [
        "How has the purpose of monetary policy changed over time? Give a short historical overview without current figures.",
    ],
    "en_mixed_learning": [
        "Could you explain what a bond fund is and tell me whether there are courses in Sapio Learn?",
    ],
    "fr_unrelated_writing": [
        "Écris un poème pour l’anniversaire de mon frère.",
    ],
    "fr_polite": [
        "Pourriez-vous m’expliquer en deux phrases ce qu’est un fonds indiciel ?",
        "Merci. Et si l’indice baisse ?",
    ],
}


def fetch(base, path, *, token=None, body=None, method=None):
    headers = {"Accept": "text/event-stream" if path.endswith("/stream") else "application/json"}
    if token:
        headers["Authorization"] = f"Bearer {token}"
    if body is not None:
        headers["Content-Type"] = "application/json"
    request = Request(base + path, json.dumps(body).encode() if body is not None else None, headers, method=method)
    return urlopen(request, timeout=85)


def turn(base, token, question, conversation_id):
    body = {"content": question, "clientMessageId": str(uuid4())}
    if conversation_id:
        body["conversationId"] = conversation_id
    started = monotonic()
    event, fragments, done, accepted, error, first = "", [], {}, {}, None, None
    with fetch(base, "/api/conversations/messages/stream", token=token, body=body) as response:
        request_id = response.headers.get("X-Request-ID")
        for raw in response:
            line = raw.decode().strip()
            if line.startswith("event:"):
                event = line[6:].strip()
            if not line.startswith("data:"):
                continue
            data = json.loads(line[5:])
            if event == "accepted":
                accepted = data
            elif event == "delta":
                if first is None:
                    first = round(1000 * (monotonic() - started))
                fragments.append(data["text"])
            elif event == "done":
                done = data
            elif event == "error":
                error = data
    return accepted.get("conversationId"), {
        "question": question, "answer": "".join(fragments), "request_id": request_id,
        "components": done.get("components", []), "completed": bool(done), "error": error,
        "first_text_ms": first, "duration_ms": round(1000 * (monotonic() - started)),
    }


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("output", type=Path)
    parser.add_argument("--base-url", default="http://127.0.0.1:3258")
    parser.add_argument("--case", action="append", choices=CASES, help="Replay selected cases and update the output.")
    args = parser.parse_args()
    base = args.base_url
    with fetch(base, "/api/auth/login", body={
        "email": os.environ["SAPIO_EVAL_EMAIL"], "password": os.environ["SAPIO_EVAL_PASSWORD"],
    }) as response:
        token = json.load(response)["accessToken"]
    results = json.loads(args.output.read_text()) if args.case and args.output.exists() else {}
    for case in args.case or CASES:
        questions = CASES[case]
        conversation_id = None
        results[case] = []
        try:
            for question in questions:
                conversation_id, record = turn(base, token, question, conversation_id)
                results[case].append(record)
                args.output.write_text(json.dumps(results, ensure_ascii=False, indent=2) + "\n")
                if not conversation_id:
                    break
        finally:
            if conversation_id:
                with fetch(base, f"/api/conversations/{conversation_id}", token=token, method="DELETE"):
                    pass
        print(case, flush=True)


if __name__ == "__main__":
    main()
