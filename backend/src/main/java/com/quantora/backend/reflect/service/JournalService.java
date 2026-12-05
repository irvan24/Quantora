package com.quantora.backend.reflect.service;

import org.springframework.transaction.annotation.Propagation;
import org.springframework.context.event.EventListener;
import com.quantora.backend.user.event.AccountDeletedEvent;
import org.springframework.data.domain.Pageable;
import com.quantora.backend.common.web.PageResponse;
import com.quantora.backend.common.exception.NotFoundException;
import com.quantora.backend.reflect.dto.JournalEntryRequest;
import com.quantora.backend.reflect.dto.JournalEntryResponse;
import com.quantora.backend.reflect.entity.JournalEntry;
import com.quantora.backend.reflect.repository.JournalEntryRepository;
import com.quantora.backend.user.entity.User;
import com.quantora.backend.user.service.ActiveUsers;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
public class JournalService {

    private final JournalEntryRepository journalEntryRepository;
    private final ActiveUsers activeUsers;

    public JournalService(JournalEntryRepository journalEntryRepository, ActiveUsers activeUsers) {
        this.journalEntryRepository = journalEntryRepository;
        this.activeUsers = activeUsers;
    }

    @Transactional(readOnly = true)
    public PageResponse<JournalEntryResponse> list(Long userId, Pageable pageable) {
        activeUsers.require(userId);
        return PageResponse.of(journalEntryRepository.findAllByUserId(userId, pageable), JournalEntryResponse::from);
    }

    @Transactional
    public JournalEntryResponse create(Long userId, JournalEntryRequest request) {
        User user = activeUsers.require(userId);
        JournalEntry entry = JournalEntry.builder()
                .user(user)
                .body(request.body())
                .build();
        return JournalEntryResponse.from(journalEntryRepository.save(entry));
    }

    @Transactional
    public void delete(Long userId, Long entryId) {
        activeUsers.require(userId);
        JournalEntry entry = journalEntryRepository.findByIdAndUserId(entryId, userId)
                .orElseThrow(() -> new NotFoundException("Journal entry not found"));
        journalEntryRepository.delete(entry);
    }

    @EventListener
    @Transactional(propagation = Propagation.MANDATORY)
    public void onAccountDeleted(AccountDeletedEvent event) {
        journalEntryRepository.deleteAllByUserId(event.userId());
    }
}
