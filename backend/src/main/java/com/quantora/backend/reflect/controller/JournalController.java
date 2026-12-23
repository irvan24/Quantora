package com.quantora.backend.reflect.controller;

import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.data.domain.Sort;
import com.quantora.backend.common.web.PageResponse;
import com.quantora.backend.common.web.PageRequests;
import com.quantora.backend.auth.security.CurrentUserId;
import com.quantora.backend.reflect.dto.JournalEntryRequest;
import com.quantora.backend.reflect.dto.JournalEntryResponse;
import com.quantora.backend.reflect.service.JournalService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/journal")
public class JournalController {

    private static final Sort NEWEST_FIRST = Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id"));

    private final JournalService journalService;

    public JournalController(JournalService journalService) {
        this.journalService = journalService;
    }

    @GetMapping
    public PageResponse<JournalEntryResponse> list(
            @CurrentUserId Long userId,
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size
    ) {
        return journalService.list(userId, PageRequests.of(page, size, NEWEST_FIRST));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public JournalEntryResponse create(
            @CurrentUserId Long userId,
            @Valid @RequestBody JournalEntryRequest request
    ) {
        return journalService.create(userId, request);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@CurrentUserId Long userId, @PathVariable Long id) {
        journalService.delete(userId, id);
    }
}
