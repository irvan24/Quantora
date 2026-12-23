import { LoaderCircle } from "lucide-react";
import type { useSapioResearch } from "./use-sapio-research";

const statusLabels = {
  running: "Researching", interrupted: "Interrupted", completed: "Complete",
  partial: "Partial report", abstained: "Insufficient evidence", failed: "Failed", cancelled: "Cancelled",
};
const phases = { verification: "Checking evidence", synthesis: "Preparing the report", recovery: "Recovering the run" };
const taskLabels = {
  pending: "Planned", running: "In progress", completed: "Complete", failed: "Failed", unavailable: "Unavailable",
};
const actions = "rounded-lg px-2 py-1 text-sm font-medium text-link hover:bg-panel focus-visible:outline-2 focus-visible:outline-link disabled:opacity-50";

export function SapioResearchProgress({ research }: { research: ReturnType<typeof useSapioResearch> }) {
  const { run, progress, busy, problem } = research;
  if (!run) return null;
  const tasks = Object.values(progress.tasks);
  return (
    <section aria-label="Deep Research progress" className="space-y-3 rounded-xl border border-edge bg-card p-4 text-sm">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <h2 className="font-semibold text-foreground">Deep Research</h2>
        <span role="status" className="flex items-center gap-2 text-secondary">
          {run.status === "running" && <LoaderCircle size={15} className="text-link motion-safe:animate-spin" aria-hidden="true" />}
          {run.status === "running" && progress.phase ? phases[progress.phase] : statusLabels[run.status]}
        </span>
      </div>
      {tasks.length > 0 && (
        <ul aria-label="Research tasks" className="divide-y divide-edge">
          {tasks.map(task => (
            <li key={task.taskId} className="flex justify-between gap-4 py-2">
              <span className="min-w-0 break-words text-secondary">{task.label}</span>
              <span className="shrink-0 text-muted">{taskLabels[task.status]}</span>
            </li>
          ))}
        </ul>
      )}
      {progress.sources.length > 0 && (
        <details className="text-secondary">
          <summary className="cursor-pointer">Sources consulted ({progress.sources.length})</summary>
          <ul className="mt-2 list-disc space-y-1 pl-5 text-muted">
            {progress.sources.map(title => <li key={title} className="break-words">{title}</li>)}
          </ul>
        </details>
      )}
      {problem && <p role="alert" className="text-secondary">{problem}</p>}
      <div className="flex flex-wrap gap-2">
        {run.status === "running" && (
          <button type="button" className={actions} disabled={busy} onClick={() => void research.act("cancel")}>Cancel research</button>
        )}
        {run.canResume && (
          <button type="button" className={actions} disabled={busy} onClick={() => void research.act("resume")}>Resume research</button>
        )}
        {problem && run.status === "running" && (
          <button type="button" className={actions} onClick={research.reconnect}>Reconnect</button>
        )}
      </div>
    </section>
  );
}
