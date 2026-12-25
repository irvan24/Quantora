package com.quantora.backend.user.repository;

import com.quantora.backend.user.entity.User;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface UserRepository extends JpaRepository<User, Long> {

    Optional<User> findByEmailIgnoreCase(String email);

    boolean existsByEmailIgnoreCase(String email);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<User> findForUpdateByIdAndDeletedAtIsNull(Long id);

    @Query("""
            SELECT u FROM User u
            WHERE u.anonymous = true
              AND u.deletedAt IS NULL
              AND COALESCE(u.lastSeenAt, u.createdAt) < :cutoff
            """)
    List<User> findInactiveAnonymous(@Param("cutoff") LocalDateTime cutoff);
}
