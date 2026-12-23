"""Inspect a local ingestion result without configuring the chat service."""
import argparse
import json
from pathlib import Path
import sys

from pydantic import ValidationError
from tokenizers import Tokenizer

from app.ingestion.models import Config, Document, Origin
from app.ingestion.parsers import IngestionError
from app.ingestion.service import Ingestor, digest, read_local


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--root", type=Path, default=Path.cwd())
    defaults = Config()
    config_fields = ("target", "overlap", "max_bytes", "max_pages", "max_characters", "max_blocks")
    for field in config_fields:
        parser.add_argument("--" + field.replace("_", "-"), type=int, default=getattr(defaults, field))
    parser.add_argument("--tokenizer", help="Root-relative local tokenizer.json. Default: existing pinned Qwen tokenizer.")
    parser.add_argument("--previous", help="Root-relative JSON metadata from a previous run")
    parser.add_argument("--include-text", action="store_true", help="Emit chunks and parsed blocks for authorized inspection")
    actions = parser.add_subparsers(dest="action", required=True)
    file = actions.add_parser("file")
    file.add_argument("path")
    file.add_argument("origin", help="Root-relative JSON matching the Origin schema")
    file.add_argument("--authorized", action="store_true", help="Confirm permission for local processing")
    file.add_argument("--issuer-id")
    lesson = actions.add_parser("lesson")
    lesson.add_argument("--allow-fixture", action="store_true")
    for field in ("subject", "module", "slug"):
        lesson.add_argument(field)
    args = parser.parse_args()
    try:
        config = Config(**{field: getattr(args, field) for field in config_fields})
        if args.tokenizer:
            raw = read_local(args.root, args.tokenizer, 32_000_000)
            tokenizer = Tokenizer.from_str(raw.decode())
            tokenizer_id = "sha256:" + digest(raw)
        else:
            from app.core.config import settings
            from app.services.context_service import ContextService, TOKENIZER_REPO, TOKENIZER_REVISION
            tokenizer = ContextService(settings).tokenizer
            tokenizer_id = f"{TOKENIZER_REPO}@{TOKENIZER_REVISION}"
        ingestor = Ingestor(lambda text: len(tokenizer.encode(text, add_special_tokens=False).ids), tokenizer_id, config)
        previous = None
        if args.previous:
            prior = json.loads(read_local(args.root, args.previous, 128_000))
            previous = Document.model_validate(prior.get("document", prior))
        if args.action == "file":
            if not args.authorized:
                raise IngestionError("local_processing_authorization_required")
            origin = Origin.model_validate_json(read_local(args.root, args.origin, 128_000))
            suffixes = {"html": {".htm", ".html"}, "pdf": {".pdf"}}
            if Path(args.path).suffix.lower() not in suffixes.get(origin.format, set()):
                raise IngestionError("unsupported_file_extension")
            result = ingestor.external(read_local(args.root, args.path, config.max_bytes), origin,
                                        processing_authorized=True, issuer_id=args.issuer_id, previous=previous)
        else:
            result = ingestor.lesson(args.root, args.subject, args.module, args.slug, allow_fixture=args.allow_fixture, previous=previous)
        exclude = None if args.include_text else {"blocks": True, "chunks": {"__all__": {"text"}}}
        print(result.model_dump_json(exclude=exclude, exclude_none=True, indent=2))
    except IngestionError as exc:
        print(json.dumps({"error": str(exc)}), file=sys.stderr)
        return 2
    except (ValidationError, TypeError, KeyError, ValueError):
        print('{"error":"invalid_ingestion_metadata_or_configuration"}', file=sys.stderr)
        return 2
    return 0


if __name__ == "__main__":
    sys.exit(main())
