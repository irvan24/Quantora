package com.quantora.backend.learn;

import com.quantora.backend.auth.security.CurrentUserId;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/learn/progress")
public class LearnProgressController {
    private final JdbcClient jdbc;

    public LearnProgressController(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @GetMapping
    public List<Progress> list(@CurrentUserId Long userId) {
        return jdbc.sql("""
                SELECT lesson_id, position, completed, updated_at, completed_at
                FROM learn_progress WHERE user_id = :userId ORDER BY updated_at DESC
                """).param("userId", userId).query(Progress.class).list();
    }

    @PutMapping
    public Progress save(@CurrentUserId Long userId, @Valid @RequestBody Update update) {
        return jdbc.sql("""
                INSERT INTO learn_progress (user_id, lesson_id, position, completed, completed_at)
                VALUES (:userId, :lessonId, :position, :completed, CASE WHEN :completed THEN now() END)
                ON CONFLICT (user_id, lesson_id) DO UPDATE SET
                    position = EXCLUDED.position,
                    completed = learn_progress.completed OR EXCLUDED.completed,
                    completed_at = COALESCE(learn_progress.completed_at, EXCLUDED.completed_at),
                    updated_at = now()
                RETURNING lesson_id, position, completed, updated_at, completed_at
                """)
                .param("userId", userId)
                .param("lessonId", update.lessonId())
                .param("position", update.position())
                .param("completed", update.completed())
                .query(Progress.class).single();
    }

    @GetMapping("/quiz/{lessonId}")
    public List<Attempt> attempts(@CurrentUserId Long userId, @PathVariable String lessonId) {
        return jdbc.sql("""
                SELECT attempt_id, lesson_id, score, question_count, submitted_at
                FROM learn_quiz_attempt WHERE user_id = :userId AND lesson_id = :lessonId
                ORDER BY submitted_at DESC LIMIT 50
                """).param("userId", userId).param("lessonId", lessonId).query(Attempt.class).list();
    }

    @PostMapping("/quiz")
    @Transactional
    public Progress submitQuiz(@CurrentUserId Long userId, @Valid @RequestBody QuizSubmission submission) {
        if (submission.score() > submission.questionCount()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Score exceeds question count");
        }
        int inserted = jdbc.sql("""
                INSERT INTO learn_quiz_attempt (user_id, attempt_id, lesson_id, score, question_count)
                VALUES (:userId, :attempt, :lessonId, :score, :questionCount)
                ON CONFLICT (user_id, attempt_id) DO NOTHING
                """).param("userId", userId).param("attempt", submission.attemptId())
                .param("lessonId", submission.lessonId()).param("score", submission.score())
                .param("questionCount", submission.questionCount()).update();
        if (inserted > 0) {
            return jdbc.sql("""
                    INSERT INTO learn_progress (user_id, lesson_id, position, completed, completed_at)
                    VALUES (:userId, :lessonId, 0, TRUE, now())
                    ON CONFLICT (user_id, lesson_id) DO UPDATE SET
                        completed = TRUE,
                        completed_at = COALESCE(learn_progress.completed_at, EXCLUDED.completed_at),
                        updated_at = now()
                    RETURNING lesson_id, position, completed, updated_at, completed_at
                    """).param("userId", userId).param("lessonId", submission.lessonId())
                    .query(Progress.class).single();
        }
        return jdbc.sql("""
                SELECT p.lesson_id, p.position, p.completed, p.updated_at, p.completed_at
                FROM learn_progress p JOIN learn_quiz_attempt q
                ON p.user_id = q.user_id AND p.lesson_id = q.lesson_id
                WHERE p.user_id = :userId AND q.attempt_id = :attempt
                  AND q.lesson_id = :lessonId AND q.score = :score AND q.question_count = :questionCount
                """).param("userId", userId).param("attempt", submission.attemptId())
                .param("lessonId", submission.lessonId()).param("score", submission.score())
                .param("questionCount", submission.questionCount()).query(Progress.class).optional()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT, "Quiz attempt already exists"));
    }

    public record QuizSubmission(
            @NotNull UUID attemptId,
            @NotNull @Pattern(regexp = "[a-z0-9][a-z0-9-]{0,99}") String lessonId,
            @NotNull @Min(0) @Max(100) Integer score,
            @NotNull @Min(1) @Max(100) Integer questionCount
    ) {}

    public record Attempt(UUID attemptId, String lessonId, int score, int questionCount, OffsetDateTime submittedAt) {}

    public record Update(
            @NotNull @Pattern(regexp = "[a-z0-9][a-z0-9-]{0,99}") String lessonId,
            @NotNull @Min(0) @Max(100) Integer position,
            @NotNull Boolean completed
    ) {}

    public record Progress(String lessonId, int position, boolean completed, OffsetDateTime updatedAt, OffsetDateTime completedAt) {}
}
