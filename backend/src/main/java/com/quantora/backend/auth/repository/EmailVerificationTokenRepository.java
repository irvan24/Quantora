package com.quantora.backend.auth.repository;

import com.quantora.backend.auth.entity.EmailVerificationToken;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.Optional;

public interface EmailVerificationTokenRepository extends JpaRepository<EmailVerificationToken, Long> {

    Optional<EmailVerificationToken> findByTokenHash(String tokenHash);

    Optional<EmailVerificationToken> findFirstByUser_IdOrderByCreatedAtDesc(Long userId);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            UPDATE EmailVerificationToken t
            SET t.used = true
            WHERE t.user.id = :userId AND t.used = false
            """)
    int invalidateActiveForUser(@Param("userId") Long userId);

    void deleteByUser_Id(Long userId);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            UPDATE EmailVerificationToken t
            SET t.used = true
            WHERE t.tokenHash = :tokenHash AND t.used = false AND t.expiresAt > :now
            """)
    int consumeIfValid(@Param("tokenHash") String tokenHash, @Param("now") LocalDateTime now);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            DELETE FROM EmailVerificationToken t
            WHERE t.expiresAt < :now OR (t.used = true AND t.createdAt < :usedBefore)
            """)
    int deleteExpiredOrUsed(@Param("now") LocalDateTime now, @Param("usedBefore") LocalDateTime usedBefore);
}
