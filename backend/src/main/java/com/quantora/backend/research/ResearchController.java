package com.quantora.backend.research;

import com.quantora.backend.auth.security.CurrentUserId;
import com.quantora.backend.common.exception.NotFoundException;
import com.quantora.backend.conversation.dto.MessageResponse;
import com.quantora.backend.conversation.repository.MessageRepository;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Semaphore;
import java.util.concurrent.atomic.AtomicBoolean;

@RestController
@RequestMapping("/api/research")
public class ResearchController {
    private final ResearchRuns runs;
    private final ResearchExecution execution;
    private final MessageRepository messages;
    private final ObjectMapper json;
    private final Semaphore observers = new Semaphore(32);

    ResearchController(ResearchRuns runs, ResearchExecution execution, MessageRepository messages, ObjectMapper json) {
        this.runs = runs;
        this.execution = execution;
        this.messages = messages;
        this.json = json;
    }

    @GetMapping("/capabilities")
    public Map<String, Boolean> capabilities(@CurrentUserId Long owner) {
        return Map.of("enabled", execution.enabled());
    }

    @PostMapping
    @ResponseStatus(HttpStatus.ACCEPTED)
    public ResearchRuns.View start(@CurrentUserId Long owner, @RequestBody @Valid ResearchRuns.Start request) {
        requireEnabled();
        var claim = runs.start(owner, request);
        execution.launch(claim);
        return ResearchRuns.view(runs.owned(owner, claim.run().id()));
    }

    @GetMapping("/{id}")
    public ResearchRuns.View status(@CurrentUserId Long owner, @PathVariable UUID id) {
        requireEnabled();
        return ResearchRuns.view(runs.owned(owner, id));
    }

    @GetMapping("/conversation/{id}")
    public ResponseEntity<ResearchRuns.View> latest(@CurrentUserId Long owner, @PathVariable UUID id) {
        requireEnabled();
        var result = runs.latest(owner, id);
        return result == null ? ResponseEntity.noContent().build() : ResponseEntity.ok(result);
    }

    @GetMapping("/{id}/report")
    public MessageResponse report(@CurrentUserId Long owner, @PathVariable UUID id) {
        requireEnabled();
        var run = runs.owned(owner, id);
        if (run.assistantMessageId() == null) throw new NotFoundException("Research report not found");
        return messages.findByIdAndConversationIdAndConversationUserId(run.assistantMessageId(), run.conversationId(), owner)
                .map(m -> MessageResponse.from(m, json)).orElseThrow(() -> new NotFoundException("Research report not found"));
    }

    @PostMapping("/{id}/cancel")
    public ResearchRuns.View cancel(@CurrentUserId Long owner, @PathVariable UUID id) {
        requireEnabled();
        return runs.cancel(owner, id);
    }

    @PostMapping("/{id}/resume")
    public ResearchRuns.View resume(@CurrentUserId Long owner, @PathVariable UUID id) {
        requireEnabled();
        var claim = runs.resume(owner, id);
        execution.launch(claim);
        return ResearchRuns.view(runs.owned(owner, id));
    }

    @GetMapping(value = "/{id}/events", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter events(@CurrentUserId Long owner, @PathVariable UUID id,
                             @RequestHeader(value = "Last-Event-ID", defaultValue = "0") long last,
                             @RequestParam(defaultValue = "0") long after,
                             HttpServletResponse response) {
        requireEnabled();
        runs.owned(owner, id);
        if (last < 0 || after < 0) throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        if (!observers.tryAcquire()) throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS);
        response.setHeader("Cache-Control", "no-store");
        response.setHeader("X-Accel-Buffering", "no");
        var emitter = new SseEmitter(32_000L);
        var stopped = new AtomicBoolean();
        emitter.onCompletion(() -> stopped.set(true));
        emitter.onTimeout(() -> stopped.set(true));
        emitter.onError(error -> stopped.set(true));
        Thread.ofVirtual().name("sapio-research-observer").start(() -> {
            try {
                observe(owner, id, Math.max(last, after), emitter, stopped);
            } catch (IOException | RuntimeException ignored) {
                // Closing an observer does not cancel the user's research.
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
            } finally {
                observers.release();
                emitter.complete();
            }
        });
        return emitter;
    }

    private void observe(Long owner, UUID id, long cursor, SseEmitter emitter, AtomicBoolean stopped)
            throws IOException, InterruptedException {
        long end = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(28);
        int ticks = 0;
        while (!stopped.get() && System.nanoTime() < end) {
            for (var event : runs.after(owner, id, cursor)) {
                emitter.send(SseEmitter.event().id(Long.toString(event.id())).name(event.kind())
                             .data(event.payload(), MediaType.APPLICATION_JSON));
                cursor = event.id();
            }
            var view = ResearchRuns.view(runs.owned(owner, id));
            if (!"running".equals(view.status())) {
                emitter.send(SseEmitter.event().name("status").data(Map.of("version", 1, "run", view),
                                                                   MediaType.APPLICATION_JSON));
                return;
            }
            if (ticks++ % 10 == 0) emitter.send(SseEmitter.event().comment("keepalive"));
            Thread.sleep(700);
        }
    }

    private void requireEnabled() {
        if (!execution.enabled()) throw new NotFoundException("Research runs are unavailable");
    }
}
