from pathlib import Path

from app.ingestion.public_learn import published_lessons


def test_learn_indexer_lists_course_lessons_without_publishing_drafts(tmp_path: Path):
    lesson = tmp_path / "courses" / "foundations" / "intro" / "what-is-investing"
    lesson.mkdir(parents=True)
    (lesson / "metadata.json").write_text('{"status":"draft"}')
    assert published_lessons(tmp_path) == [("foundations", "intro", "what-is-investing")]
