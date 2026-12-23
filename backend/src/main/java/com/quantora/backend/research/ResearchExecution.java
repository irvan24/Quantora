package com.quantora.backend.research;

import com.quantora.backend.conversation.client.FastApiClient;
import com.quantora.backend.usage.UsageQuotaService;
import jakarta.annotation.PreDestroy;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;

@Service
class ResearchExecution {
    private static final org.slf4j.Logger LOG = LoggerFactory.getLogger(ResearchExecution.class);
    private final ResearchRuns runs;
    private final FastApiClient ai;
    private final UsageQuotaService quotas;
    private final String key;
    private final boolean enabled;
    private final Semaphore slots;
    private final ExecutorService workers = Executors.newVirtualThreadPerTaskExecutor();

    ResearchExecution(ResearchRuns runs, FastApiClient ai, UsageQuotaService quotas,
                      @Value("${SAPIO_DEEP_RESEARCH_ENABLED:false}") boolean enabled,
                      @Value("${SAPIO_DEEP_RESEARCH_SERVICE_KEY:}") String key,
                      @Value("${SAPIO_DEEP_RESEARCH_MAX_RUNS:2}") int maxRuns) {
        this.runs = runs;
        this.ai = ai;
        this.quotas = quotas;
        this.enabled = enabled;
        this.key = key;
        this.slots = new Semaphore(Math.clamp(maxRuns, 1, 4));
        if (enabled && key.getBytes(java.nio.charset.StandardCharsets.UTF_8).length < 32) {
            throw new IllegalStateException("Configure the Deep Research internal service key");
        }
    }

    boolean enabled() {
        return enabled;
    }

    void launch(ResearchRuns.Claim claim) {
        if (!claim.launch()) return;
        if (!slots.tryAcquire()) {
            runs.stop(claim.run(), true);
            return;
        }
        try {
            workers.execute(() -> {
                try {
                    execute(claim.run());
                } finally {
                    slots.release();
                }
            });
        } catch (RuntimeException ex) {
            slots.release();
            runs.stop(claim.run(), true);
        }
    }

    private void execute(ResearchRuns.Run run) {
        if (!runs.heartbeat(run)) {
            runs.stop(run, true);
            return;
        }
        long started = System.nanoTime();
        String outcome = "interrupted";
        var paid = quotas.paidTools(run.userId());
        var tools = new java.util.ArrayList<com.quantora.backend.conversation.dto.PublicTools.Tool>();
        try (var stream = ai.openResearch(run.id(), run.attemptId(), run.userId(), run.question(), run.deadline(), key,
                paid.documents(), paid.webSearch(), paid.webRemaining())) {
            var answer = new StringBuilder();
            long heartbeat = started;
            while (run.deadline().isAfter(java.time.Instant.now())) {
                if (System.nanoTime() - heartbeat >= TimeUnit.SECONDS.toNanos(2)) {
                    if (!runs.heartbeat(run)) {
                        runs.stop(run, true);
                        recordResearchTools(run, tools);
                        return;
                    }
                    heartbeat = System.nanoTime();
                }
                var item = stream.poll(TimeUnit.SECONDS.toNanos(1));
                if (item instanceof FastApiClient.Progress progress) {
                    runs.progress(run, progress.name(), progress.data());
                    recordResearchTask(tools, progress);
                }
                else if (item instanceof FastApiClient.Delta delta) {
                    if (answer.length() + delta.text().length() > 8000) {
                        runs.stop(run, false);
                        outcome = "failed";
                        return;
                    }
                    answer.append(delta.text());
                } else if (item instanceof FastApiClient.ResearchDone done) {
                    if (runs.complete(run, done.status(), answer.toString(), done.citations())) {
                        outcome = done.status();
                    } else {
                        runs.stop(run, true);
                        outcome = "interrupted";
                    }
                    return;
                } else if (item instanceof FastApiClient.Failure failure) {
                    runs.stop(run, failure.problem().retryable());
                    return;
                }
            }
            runs.stop(run, false);
            outcome = "failed";
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt(); // Another instance can reclaim the stale lease.
            try {
                runs.stop(run, true);
            } catch (RuntimeException ignored) {
                quotas.releaseSlot(run.userId(), "research:" + run.clientMessageId());
            }
        } catch (com.quantora.backend.common.exception.BadRequestException ex) {
            runs.stop(run, false);
            outcome = "failed";
        } catch (RuntimeException ex) {
            // A lost write or crash leaves the checkpoint and a stale lease for a bounded recovery.
            LOG.warn("Research attempt interrupted runId={} attemptId={}", run.id(), run.attemptId());
            try {
                runs.stop(run, true);
            } catch (RuntimeException ignored) {
                // PostgreSQL may be unavailable. The persisted lease will expire.
                quotas.releaseSlot(run.userId(), "research:" + run.clientMessageId());
            }
        } finally {
            recordResearchTools(run, tools);
            LOG.info("Research runId={} attemptId={} outcome={} durationMs={}", run.id(), run.attemptId(),
                     outcome, TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started));
        }
    }

    private static void recordResearchTask(java.util.List<com.quantora.backend.conversation.dto.PublicTools.Tool> tools,
                                           FastApiClient.Progress progress) {
        if (!"task_started".equals(progress.name())) {
            return;
        }
        String kind = progress.data().path("kind").asString("");
        String name = switch (kind) {
            case "web" -> "web_search";
            case "extract" -> "web_extract";
            case "document" -> "search_documents";
            default -> null;
        };
        if (name != null) {
            tools.add(new com.quantora.backend.conversation.dto.PublicTools.Tool(name, "ok"));
        }
    }

    private void recordResearchTools(ResearchRuns.Run run,
                                     java.util.List<com.quantora.backend.conversation.dto.PublicTools.Tool> tools) {
        if (tools.isEmpty()) {
            return;
        }
        try {
            int searches = 0;
            int documents = 0;
            for (var tool : tools) {
                if ("web_search".equals(tool.name()) || "web_extract".equals(tool.name())) {
                    searches++;
                } else if ("search_documents".equals(tool.name())) {
                    documents++;
                }
            }
            quotas.recordPaidTools(run.userId(), run.id() + ":" + run.attemptId(), searches, documents);
        } catch (RuntimeException ex) {
            LOG.warn("Research tool usage could not be recorded runId={}", run.id());
        }
    }

    @PreDestroy
    void close() {
        workers.shutdownNow();
    }
}
