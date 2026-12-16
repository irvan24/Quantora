package com.quantora.backend.research;

import com.quantora.backend.conversation.client.FastApiClient;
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
    private final String key;
    private final boolean enabled;
    private final Semaphore slots;
    private final ExecutorService workers = Executors.newVirtualThreadPerTaskExecutor();

    ResearchExecution(ResearchRuns runs, FastApiClient ai,
                      @Value("${SAPIO_DEEP_RESEARCH_ENABLED:false}") boolean enabled,
                      @Value("${SAPIO_DEEP_RESEARCH_SERVICE_KEY:}") String key,
                      @Value("${SAPIO_DEEP_RESEARCH_MAX_RUNS:2}") int maxRuns) {
        this.runs = runs;
        this.ai = ai;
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
        if (!runs.heartbeat(run)) return;
        long started = System.nanoTime();
        String outcome = "interrupted";
        try (var stream = ai.openResearch(run.id(), run.attemptId(), run.userId(), run.question(), run.deadline(), key)) {
            var answer = new StringBuilder();
            long heartbeat = started;
            while (run.deadline().isAfter(java.time.Instant.now())) {
                if (System.nanoTime() - heartbeat >= TimeUnit.SECONDS.toNanos(2)) {
                    if (!runs.heartbeat(run)) return;
                    heartbeat = System.nanoTime();
                }
                var item = stream.poll(TimeUnit.SECONDS.toNanos(1));
                if (item instanceof FastApiClient.Progress progress) runs.progress(run, progress.name(), progress.data());
                else if (item instanceof FastApiClient.Delta delta) {
                    if (answer.length() + delta.text().length() > 8000) {
                        runs.stop(run, false);
                        outcome = "failed";
                        return;
                    }
                    answer.append(delta.text());
                } else if (item instanceof FastApiClient.ResearchDone done) {
                    runs.complete(run, done.status(), answer.toString(), done.citations());
                    outcome = done.status();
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
            }
        } finally {
            LOG.info("Research runId={} attemptId={} outcome={} durationMs={}", run.id(), run.attemptId(),
                     outcome, TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started));
        }
    }

    @PreDestroy
    void close() {
        workers.shutdownNow();
    }
}
