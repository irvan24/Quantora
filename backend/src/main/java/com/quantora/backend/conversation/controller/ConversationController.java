package com.quantora.backend.conversation.controller;

import com.quantora.backend.auth.security.CurrentUserId;
import com.quantora.backend.common.exception.BadRequestException;
import com.quantora.backend.common.web.PageRequests;
import com.quantora.backend.common.web.PageResponse;
import com.quantora.backend.conversation.dto.ConversationResponse;
import com.quantora.backend.conversation.dto.ConversationTitleRequest;
import com.quantora.backend.conversation.dto.EvidenceResponse;
import com.quantora.backend.conversation.dto.MessageResponse;
import com.quantora.backend.conversation.dto.SubmitMessageRequest;
import com.quantora.backend.conversation.entity.Conversation;
import com.quantora.backend.conversation.service.ConversationEvidenceService;
import com.quantora.backend.conversation.service.ConversationService;
import com.quantora.backend.conversation.service.ConversationStreamingService;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/conversations")
public class ConversationController {

    private static final Sort RECENT_FIRST = Sort.by(Sort.Order.desc("updatedAt"), Sort.Order.desc("id"));
    private static final Sort CHRONOLOGICAL = Sort.by("sequenceNumber");

    private final ConversationService conversations;

    private final ConversationStreamingService streaming;
    private final ConversationEvidenceService evidence;

    public ConversationController(ConversationService conversations, ConversationStreamingService streaming,
                                  ConversationEvidenceService evidence) {
        this.conversations = conversations;
        this.streaming = streaming;
        this.evidence = evidence;
    }

    @PostMapping(value = "/messages/stream", consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public void stream(@CurrentUserId Long userId, @Valid @RequestBody SubmitMessageRequest request,
                       @RequestParam(defaultValue = "false") boolean activity,
                       HttpServletResponse response) {
        streaming.stream(userId, request, response, activity);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ConversationResponse create(@CurrentUserId Long userId, @Valid @RequestBody ConversationTitleRequest request) {
        return conversations.create(userId, request);
    }

    @GetMapping
    public PageResponse<ConversationResponse> list(
            @CurrentUserId Long userId,
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size,
            @RequestParam(required = false) String q
    ) {
        if (q != null && q.strip().length() > Conversation.MAX_TITLE_LENGTH) {
            throw new BadRequestException("Search must be at most 160 characters");
        }
        return conversations.list(userId, q, pageRequest(page, size, RECENT_FIRST));
    }

    @GetMapping("/{conversationId}")
    public ConversationResponse get(@CurrentUserId Long userId, @PathVariable UUID conversationId) {
        return conversations.get(userId, conversationId);
    }

    @PatchMapping("/{conversationId}")
    public ConversationResponse rename(
            @CurrentUserId Long userId,
            @PathVariable UUID conversationId,
            @Valid @RequestBody ConversationTitleRequest request
    ) {
        return conversations.rename(userId, conversationId, request);
    }

    @DeleteMapping("/{conversationId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@CurrentUserId Long userId, @PathVariable UUID conversationId) {
        conversations.delete(userId, conversationId);
    }

    @GetMapping("/{conversationId}/messages")
    public PageResponse<MessageResponse> messages(
            @CurrentUserId Long userId,
            @PathVariable UUID conversationId,
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size
    ) {
        return conversations.listMessages(userId, conversationId, pageRequest(page, size, CHRONOLOGICAL));
    }

    @GetMapping("/{conversationId}/messages/{messageId}/evidence")
    public List<EvidenceResponse> evidence(
            @CurrentUserId Long userId,
            @PathVariable UUID conversationId,
            @PathVariable UUID messageId
    ) {
        return evidence.list(userId, conversationId, messageId);
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public Map<String, String> invalidParameter(MethodArgumentTypeMismatchException exception) {
        return Map.of("message", "Invalid " + exception.getName());
    }

    private static Pageable pageRequest(Integer page, Integer size, Sort sort) {
        int pageNumber = page == null ? 0 : page;
        int pageSize = size == null ? PageRequests.DEFAULT_SIZE : size;
        if (pageNumber < 0 || pageSize < 1 || pageSize > PageRequests.MAX_SIZE
                || (long) pageNumber * pageSize > Integer.MAX_VALUE) {
            throw new BadRequestException("Invalid pagination");
        }
        return PageRequests.of(pageNumber, pageSize, sort);
    }
}
