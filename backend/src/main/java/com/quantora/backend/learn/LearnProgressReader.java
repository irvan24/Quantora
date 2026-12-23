package com.quantora.backend.learn;

import com.quantora.backend.learn.LearnProgressController.Progress;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
public class LearnProgressReader {
    private final JdbcClient jdbc;

    public LearnProgressReader(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public List<LearnProgressController.Attempt> attempts(Long userId, String lessonId) {
        return jdbc.sql("""
                SELECT attempt_id, lesson_id, score, question_count, submitted_at
                FROM learn_quiz_attempt WHERE user_id = :userId AND lesson_id = :lessonId
                ORDER BY submitted_at DESC LIMIT 50
                """).param("userId", userId).param("lessonId", lessonId).query(LearnProgressController.Attempt.class).list();
    }

    public record Quiz(String lessonId, int score, int questionCount, java.time.OffsetDateTime submittedAt) {}

    public List<Quiz> recentQuizzes(Long userId) {
        return jdbc.sql("""
                SELECT lesson_id, score, question_count, submitted_at FROM learn_quiz_attempt
                WHERE user_id = :userId ORDER BY submitted_at DESC LIMIT 50
                """).param("userId", userId).query(Quiz.class).list();
    }

    public List<Progress> list(Long userId) {
        return jdbc.sql("""
                SELECT lesson_id, position, completed, updated_at, completed_at
                FROM learn_progress WHERE user_id = :userId ORDER BY updated_at DESC
                """).param("userId", userId).query(Progress.class).list();
    }
}
