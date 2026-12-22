import test from "node:test";
import assert from "node:assert/strict";
import { readFileSync, readdirSync } from "node:fs";

const root = new URL("../../content-studio/", import.meta.url);
const json = (relative) => JSON.parse(readFileSync(new URL(relative, root), "utf8"));
const read = (relative) => readFileSync(new URL(relative, root), "utf8");
const folders = (relative) => readdirSync(new URL(relative, root), { withFileTypes: true })
  .filter((entry) => entry.isDirectory()).map((entry) => entry.name);

test("the complete editorial curriculum resolves without duplicate IDs or broken quiz references", () => {
  const subjects = folders("courses/");
  const ids = new Set();
  const ledger = new Map();
  const prerequisites = [];
  const routes = new Map();
  assert.equal(subjects.length, 4);
  const subjectOrders = new Set();
  for (const subject of subjects) {
    const base = `courses/${subject}/`;
    const info = json(base + "subject.json");
    assert.equal(info.id, subject);
    assert.ok(!subjectOrders.has(info.order));
    subjectOrders.add(info.order);
    const orders = new Set();
    for (const moduleId of folders(base)) {
      const path = base + moduleId + "/";
      const manifest = json(path + "module.json");
      assert.equal(manifest.id, moduleId);
      assert.equal(manifest.level, subject);
      assert.equal(manifest.status, "draft");
      assert.ok(!orders.has(manifest.order ?? 1));
      orders.add(manifest.order ?? 1);
      assert.ok(read(path + manifest.overview).length);
      assert.equal(new Set(manifest.lessons.map((lesson) => lesson.slug)).size, manifest.lessons.length);
      for (const entry of manifest.lessons) {
        const lessonPath = path + entry.slug + "/";
        const meta = json(path + entry.metadata);
        assert.equal(meta.id, entry.id);
        assert.equal(meta.module, moduleId);
        assert.equal(meta.status, "draft");
        assert.ok(!ids.has(entry.id), entry.id);
        ids.add(entry.id);
        routes.set(entry.id, { meta, entry, path });
        prerequisites.push(...meta.prerequisites);
        const quiz = json(lessonPath + "quiz.json");
        assert.equal(quiz.lessonId, entry.id);
        assert.ok(quiz.questions.length >= 3 && quiz.questions.length <= 5, entry.id);
        assert.equal(new Set(quiz.questions.map((question) => question.id)).size, quiz.questions.length);
        for (const question of quiz.questions) {
          assert.ok(question.explanation.trim(), question.id);
          assert.equal(question.options.filter((option) => option.id === question.correctOptionId).length, 1, question.id);
        }
        const sources = json(lessonPath + "sources.json");
        assert.ok(sources.length && sources.every((source) => source.url.startsWith("https://")));
        for (const source of sources) ledger.set(`${entry.id}:${source.id}`, source);
        assert.ok(read(lessonPath + "lesson.md").startsWith("# "));
        assert.ok(read(lessonPath + "research.md").trim());
        assert.ok(read(lessonPath + "review.md").trim());
      }
    }
  }
  const beta = json("curriculum/beta-curriculum-manifest.json");
  assert.deepEqual(beta.counts, { "Investment Foundations": 9, "Financial Analysis": 10, Valuation: 7, "Investment Research": 8 });
  assert.equal(beta.supplementalRoutes.length, 17);
  const seen = new Set();
  const counts = {};
  const visualIds = new Set();
  for (const [index, unit] of [...beta.units, ...beta.supplementalRoutes].entries()) {
    const { meta, entry, path } = routes.get(unit.id);
    assert.equal(unit.slug, entry.slug);
    assert.equal(unit.moduleManifestPath, `content-studio/${path}module.json`);
    assert.equal(unit.metadataPath, `content-studio/${path}${entry.metadata}`);
    assert.ok(!seen.has(unit.id), unit.id);
    if ("sequence" in unit) {
      assert.equal(unit.sequence, index + 1);
      assert.equal(unit.revision, meta.version);
      assert.deepEqual(unit.existingPrerequisites, meta.prerequisites);
      assert.ok([...unit.existingPrerequisites, ...unit.recommendedBridgeReview].every((id) => seen.has(id)));
      counts[unit.discipline] = (counts[unit.discipline] ?? 0) + 1;
      const body = read(unit.path.replace(/^content-studio\//, ""));
      const specs = Array.from(body.matchAll(/<!-- VISUAL_PLACEHOLDER\n([\s\S]*?)-->/g), (match) => match[1]);
      assert.deepEqual(specs.map((spec) => /^id: (.+)$/m.exec(spec)?.[1]), meta.visualPlaceholders);
      for (const id of meta.visualPlaceholders) {
        assert.ok(!visualIds.has(id));
        visualIds.add(id);
      }
    }
    seen.add(unit.id);
  }
  assert.deepEqual(seen, ids);
  assert.deepEqual(counts, beta.counts);
  assert.equal(visualIds.size, 19);
  for (const id of prerequisites) assert.ok(ids.has(id), id);
  const glossary = json("glossary/terms.json").terms;
  const terms = new Map(glossary.map((term) => [term.id, term]));
  assert.equal(glossary.length, terms.size);
  for (const term of glossary) {
    assert.ok(term.relatedTerms.every((id) => terms.has(id)), term.id);
    for (const ref of term.sources) {
      assert.ok(ledger.get(`${ref.lessonId}:${ref.sourceId}`)?.claimIds.includes(ref.claimId), term.id);
    }
  }
  for (const subject of subjects) for (const moduleId of folders(`courses/${subject}/`)) {
    const base = `courses/${subject}/${moduleId}/`;
    for (const entry of json(base + "module.json").lessons) {
      assert.ok(json(base + entry.metadata).glossaryTerms.every((id) => terms.has(id)), entry.id);
    }
  }
});
