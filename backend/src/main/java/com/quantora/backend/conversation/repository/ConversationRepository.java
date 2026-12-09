package com.quantora.backend.conversation.repository;

import com.quantora.backend.conversation.entity.Conversation;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import java.util.Optional;
import java.util.UUID;

public interface ConversationRepository extends JpaRepository<Conversation, UUID> {

    Page<Conversation> findAllByUserId(Long userId, Pageable pageable);

    Page<Conversation> findAllByUserIdAndTitleContainingIgnoreCase(Long userId, String title, Pageable pageable);

    Optional<Conversation> findByIdAndUserId(UUID id, Long userId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<Conversation> findForUpdateByIdAndUserId(UUID id, Long userId);

    @Modifying
    @Query("delete from Conversation conversation where conversation.user.id = :userId")
    void deleteOwnedConversations(Long userId);
}
