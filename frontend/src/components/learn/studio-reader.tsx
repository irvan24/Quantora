"use client";

import Link from "next/link";
import { usePathname } from "next/navigation";
import { useAuth } from "@/components/auth/auth-provider";
import { readSession } from "@/lib/auth";
import { platformContextFor, stagePlatformQuestion } from "@/lib/sapio-platform";
import { ArrowLeft, ArrowRight, BookOpen, Check, Circle, PanelLeft } from "lucide-react";
import { type ReactNode, useEffect, useId, useRef, useState, useSyncExternalStore } from "react";
import Markdown from "react-markdown";
import remarkGfm from "remark-gfm";
import { modulePath, studioLessonPath, type LearnModule, type StudioLesson, type Term } from "@/lib/studio-types";
import { saveLearnProgress, submitLearnQuiz, useLearnProgress, useLearnQuizAttempts } from "@/lib/use-learn-progress";
import styles from "./compounding-reader.module.css";

const desktop = "(min-width: 760px)";
function subscribeToWidth(update: () => void) {
  const breakpoint = window.matchMedia(desktop);
  breakpoint.addEventListener("change", update);
  return () => breakpoint.removeEventListener("change", update);
}

function GlossaryTerm({ term, children }: { term: Term; children: ReactNode }) {
  const id = useId();
  const [position, setPosition] = useState({ top: 0, left: 0 });

  return (
    <>
      <button type="button" className={styles.term} popoverTarget={id}
        onClick={(event) => {
          const anchor = event.currentTarget.getBoundingClientRect();
          setPosition({ top: Math.min(anchor.bottom + 8, window.innerHeight - 190),
            left: Math.max(12, Math.min(anchor.left, window.innerWidth - 318)) });
        }}>{children}</button>
      <span className={styles.popover} id={id} popover="auto" style={position}>
        <strong>{term.displayName}</strong>
        <span>{term.definition}</span>
        {term.example && <small>{term.example}</small>}
      </span>
    </>
  );
}

export function StudioReader({ module, lesson, previousPath, nextPath, preview, supplemental }: {
  module: LearnModule; lesson: StudioLesson; previousPath?: string; nextPath?: string;
  preview: boolean; supplemental: boolean;
}) {
  const { summary, terms, questions } = lesson;
  // Keep the reviewed sources in Markdown, but show them only once in the reader.
  const sourceUrls = new Set(lesson.sources.map(({ url }) => url));
  const markdown = lesson.markdown
    .replace(/^## What you['\u2019]ll learn[ \t]*\r?\n(?:^(?!##[ \t]).*(?:\r?\n|$))*/gim, "")
    .replace(/\s*\[C\d+\]/g, "")
    .replace(/^## Sources[ \t]*\r?\n(?:^(?!##[ \t]).*(?:\r?\n|$))*/m, (section) => {
      const links = [...section.matchAll(/\]\((https?:\/\/[^\s)]+)\)/g)];
      return links.length && links.every(([, url]) => sourceUrls.has(url)) ? "" : section;
    });
  const { user } = useAuth();
  const pathname = usePathname();
  const index = module.lessons.findIndex(({ id }) => id === summary.id);
  const query = useLearnProgress(true);
  const saved = query.data?.find(({ lessonId }) => lessonId === summary.id);
  const accountId = user?.id;
  const ready = !!query.data && accountId !== undefined;
  const wide = useSyncExternalStore(subscribeToWidth, () => window.matchMedia(desktop).matches, () => false);
  const [sidebarOverride, setSidebarOverride] = useState<boolean | null>(null);
  const [quiz, setQuiz] = useState(false);
  const attempts = useLearnQuizAttempts(quiz ? summary.id : null);
  const [answers, setAnswers] = useState<Record<string, string>>({});
  const [submitted, setSubmitted] = useState(false);
  const [attemptSaved, setAttemptSaved] = useState(false);
  const attempt = useRef<string | null>(null);
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState("");
  const [position, setPosition] = useState(0);
  const article = useRef<HTMLElement>(null);
  const bar = useRef<HTMLDivElement>(null);
  const quizHeading = useRef<HTMLHeadingElement>(null);
  const restored = useRef(false);
  const latest = useRef(0);
  const checkpoint = useRef(0);
  const queue = useRef<Promise<unknown>>(Promise.resolve());
  const sidebar = sidebarOverride ?? wide;
  const score = questions.filter((question) => answers[question.id] === question.correctOptionId).length;

  useEffect(() => {
    if (quiz) {
      quizHeading.current?.focus();
      return;
    }
    const content = article.current;
    if (!content || !ready) return;
    const workspace = content.closest<HTMLElement>("#sapio-content");
    const scrollTarget = workspace ?? window;
    const getScrollTop = () => workspace?.scrollTop ?? window.scrollY;
    const measure = () => {
      const bounds = content.getBoundingClientRect();
      const viewportTop = workspace?.getBoundingClientRect().top ?? 0;
      const viewportHeight = workspace?.clientHeight ?? window.innerHeight;
      const scrollTop = getScrollTop();
      const start = bounds.top - viewportTop + scrollTop - (bar.current?.offsetHeight ?? 0);
      return { start, distance: Math.max(1, bounds.bottom - viewportTop + scrollTop - viewportHeight - start) };
    };
    if (!restored.current) {
      restored.current = true;
      if (saved && !saved.completed && saved.position > 0) {
        const { start, distance } = measure();
        scrollTarget.scrollTo(0, start + saved.position * distance / 100);
      }
    }
    if (!saved) {
      queue.current = queue.current.then(async () => {
        if (readSession()?.user.id === accountId) await saveLearnProgress(summary.id, 0, false);
      }).catch(() => {
        setError("Reading position could not be saved.");
      });
    }
    let timer: ReturnType<typeof setTimeout>;
    let active = true;
    const persist = () => {
      const value = latest.current;
      if (value === checkpoint.current) return;
      checkpoint.current = value;
      queue.current = queue.current.then(async () => {
        if (readSession()?.user.id === accountId) await saveLearnProgress(summary.id, value, false);
      }).catch(() => {
        if (checkpoint.current === value) checkpoint.current = -1;
        if (active) setError("Reading position could not be saved.");
      });
    };
    const update = () => {
      const { start, distance } = measure();
      const value = Math.round(Math.min(1, Math.max(0, (getScrollTop() - start) / distance)) * 100);
      latest.current = value;
      setPosition(value);
    };
    const onScroll = () => {
      update();
      clearTimeout(timer);
      timer = setTimeout(persist, 400);
    };
    const observer = new ResizeObserver(update);
    observer.observe(content);
    scrollTarget.addEventListener("scroll", onScroll, { passive: true });
    window.addEventListener("resize", update);
    update();
    checkpoint.current = latest.current;
    return () => {
      active = false;
      clearTimeout(timer);
      observer.disconnect();
      scrollTarget.removeEventListener("scroll", onScroll);
      window.removeEventListener("resize", update);
      persist();
    };
  }, [accountId, quiz, ready, saved, summary.id]);

  async function complete() {
    setSaving(true);
    setError("");
    try {
      await queue.current;
      if (readSession()?.user.id !== accountId) return;
      const result = quiz && attempt.current
        ? await submitLearnQuiz(summary.id, attempt.current, score, questions.length)
        : await saveLearnProgress(summary.id, 100, true);
      if (quiz) {
        setAttemptSaved(true);
        attempts.reload();
      }
      query.setData((items) => [result, ...(items ?? []).filter(({ lessonId }) => lessonId !== result.lessonId)]);
    } catch {
      setError("Completion could not be saved. Please try again.");
    } finally {
      setSaving(false);
    }
  }

  return (
    <div className={styles.reader}>
      <div className={styles.top} ref={bar}>
        <nav className={styles.nav} aria-label="Lesson controls">
          <Link href={modulePath(module)}><ArrowLeft size={17} aria-hidden="true" /> <span>{module.title}</span></Link>
          <span className={styles.position}>{supplemental ? "Supplemental" : `Lesson ${index + 1} of ${module.lessons.length}`}</span>
          {!preview && <Link href="/sapio-ai" className="shrink-0 text-link" onNavigate={() => {
            if (user) stagePlatformQuestion(user.id, "", platformContextFor(pathname));
          }}>Ask Sapio</Link>}
          <button type="button" aria-label="Lesson sidebar" aria-controls="lesson-sidebar" aria-expanded={sidebar}
            onClick={() => setSidebarOverride(!sidebar)}><PanelLeft size={18} aria-hidden="true" /></button>
        </nav>
        <progress value={quiz ? 100 : position} max={100} aria-label="Reading progress" />
      </div>
      <div className={styles.layout} data-sidebar={sidebar}>
        <aside className={styles.sidebar} id="lesson-sidebar" hidden={!sidebar} aria-label="Module lessons">
          <h2>{module.title}</h2>
          {query.data && <p>{module.lessons.filter(({ id }) => query.data?.some(({ lessonId, completed }) => id === lessonId && completed)).length} of {module.lessons.length} lessons completed</p>}
          <ol>{module.lessons.map((item) => {
            const done = query.data?.some(({ lessonId, completed }) => completed && lessonId === item.id);
            const Icon = done ? Check : Circle;
            return <li key={item.id}>
              <Link className={item.id === summary.id ? styles.current : undefined}
                aria-current={item.id === summary.id ? "page" : undefined} href={studioLessonPath(module, item)}>
                <Icon size={14} aria-hidden="true" /> {done && <span className={styles.sr}>Completed, </span>}{item.title}
              </Link>
            </li>;
          })}</ol>
          {!!terms.length && <details className={styles.sidebarGlossary}>
            <summary><BookOpen size={16} aria-hidden="true" /> Glossary</summary>
            <dl>{terms.map((term) => <div key={term.id}><dt>{term.displayName}</dt><dd>{term.definition}</dd></div>)}</dl>
          </details>}
        </aside>

        <div>
          {query.error && <p role="alert">Progress unavailable. <button onClick={query.reload}>Retry</button></p>}
          {error && <p role="alert">{error}</p>}
          {quiz ? (
            <section className={styles.article} aria-labelledby="lesson-quiz">
              <h1 id="lesson-quiz" ref={quizHeading} tabIndex={-1}>{summary.title} quiz</h1>
              {!submitted && attempts.data?.[0] && <p>Last score: {attempts.data[0].score} of {attempts.data[0].questionCount} correct</p>}
              <form onSubmit={(event) => {
                event.preventDefault();
                if (questions.every(({ id }) => !!answers[id])) {
                  setSubmitted(true);
                  attempt.current ??= crypto.randomUUID();
                  if (ready) void complete();
                }
              }}>
                {questions.map((question) => (
                  <fieldset key={question.id} className={styles.learningCard}>
                    <legend>{question.prompt}</legend>
                    {question.options.map((option) => (
                      <label key={option.id} className={styles.quizOption}>
                        <input type="radio" name={question.id} value={option.id} required disabled={submitted}
                          checked={answers[question.id] === option.id}
                          onChange={() => setAnswers((current) => ({ ...current, [question.id]: option.id }))} /> {option.text}
                      </label>
                    ))}
                    {submitted && <p><strong>{answers[question.id] === question.correctOptionId ? "Correct. " : "Correct answer: " + question.options.find(({ id }) => id === question.correctOptionId)?.text + ". "}</strong>{question.explanation}</p>}
                  </fieldset>
                ))}
                {!submitted && <button className={styles.primary} type="submit" disabled={!ready || saving}>Check answers</button>}
              </form>
              {submitted && <>
                <p role="status">{score} of {questions.length} correct{saving ? " · Saving…" : saved?.completed ? " · Lesson completed" : ""}</p>
                {!saving && !attemptSaved && <button className={styles.primary} disabled={!ready} onClick={() => void complete()}>Save attempt</button>}
                <button className={styles.primary} type="button" disabled={saving} onClick={() => { setAnswers({}); setSubmitted(false); setAttemptSaved(false); attempt.current = null; }}>Try again</button>
              </>}
              <footer className={styles.footer}>
                <button type="button" onClick={() => setQuiz(false)}>Back to lesson</button>
                {submitted && attemptSaved && (nextPath
                  ? <Link href={nextPath}>Next lesson <ArrowRight size={16} aria-hidden="true" /></Link>
                  : <Link href={modulePath(module)}>Back to module</Link>)}
              </footer>
            </section>
          ) : (
            <article className={styles.article} ref={article}>
              <header>
                <p className={styles.meta}>{supplemental ? "Supplemental" : `Lesson ${String(index + 1).padStart(2, "0")}`}</p>
                <h1>{summary.title}</h1>
              </header>
              <Markdown remarkPlugins={[remarkGfm]} components={{
                strong({ children }) {
                  const value = typeof children === "string" ? children.toLowerCase() : "";
                  const term = terms.find(({ displayName }) => displayName.toLowerCase() === value);
                  return term ? <GlossaryTerm term={term}>{children}</GlossaryTerm> : <strong>{children}</strong>;
                },
                img({ src }) {
                  const spec = typeof src === "string" && lesson.visuals[src.replace("./visual/", "")];
                  return spec ? <span className={styles.visualNote} data-visual-id={spec.id} data-visual-type={spec.type}
                    data-visual-purpose={spec.purpose} data-visual-description={spec.description}>Planned visual · {spec.type}</span> : null;
                },
              }}>{markdown}</Markdown>
              {!!lesson.sources.length && <details className={styles.sources}>
                <summary>Sources &amp; references</summary>
                <ul>{lesson.sources.map((source) => <li key={source.id}><a href={source.url}>{source.publisher} · {source.title}</a></li>)}</ul>
              </details>}
              <footer className={styles.footer}>
                {previousPath ? <Link href={previousPath}><ArrowLeft size={16} aria-hidden="true" /> Previous lesson</Link> : <span />}
                {nextPath && <Link href={nextPath}>Next lesson <ArrowRight size={16} aria-hidden="true" /></Link>}
                {!!questions.length
                  ? <button className={styles.primary} type="button" onClick={() => setQuiz(true)}>Take quiz <ArrowRight size={16} aria-hidden="true" /></button>
                  : <button className={styles.primary} type="button" disabled={saving || !ready || saved?.completed} onClick={() => void complete()}>{saved?.completed ? "Completed" : "Complete lesson"}</button>}
              </footer>
            </article>
          )}
        </div>
      </div>
    </div>
  );
}
