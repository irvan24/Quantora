package com.quantora.backend.reflect.controller;

import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.data.domain.Sort;
import com.quantora.backend.common.web.PageResponse;
import com.quantora.backend.common.web.PageRequests;
import com.quantora.backend.auth.security.CurrentUserId;
import com.quantora.backend.reflect.dto.ThesisRequest;
import com.quantora.backend.reflect.dto.ThesisResponse;
import com.quantora.backend.reflect.dto.ThesisSummaryResponse;
import com.quantora.backend.reflect.service.ThesisService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/theses")
public class ThesisController {

    private static final Sort NEWEST_FIRST = Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id"));

    private final ThesisService thesisService;

    public ThesisController(ThesisService thesisService) {
        this.thesisService = thesisService;
    }

    @GetMapping
    public PageResponse<ThesisResponse> list(
            @CurrentUserId Long userId,
            @RequestParam(required = false) String symbol,
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size
    ) {
        return thesisService.list(userId, symbol, PageRequests.of(page, size, NEWEST_FIRST));
    }

    @GetMapping("/summary")
    public ThesisSummaryResponse summary(@CurrentUserId Long userId) {
        return new ThesisSummaryResponse(thesisService.count(userId), thesisService.countNeedingReview(userId));
    }

    @GetMapping("/{id}")
    public ThesisResponse get(
            @CurrentUserId Long userId,
            @PathVariable Long id
    ) {
        return thesisService.get(userId, id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ThesisResponse create(
            @CurrentUserId Long userId,
            @Valid @RequestBody ThesisRequest request
    ) {
        return thesisService.create(userId, request);
    }

    @PutMapping("/{id}")
    public ThesisResponse update(
            @CurrentUserId Long userId,
            @PathVariable Long id,
            @Valid @RequestBody ThesisRequest request
    ) {
        return thesisService.update(userId, id, request);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@CurrentUserId Long userId, @PathVariable Long id) {
        thesisService.delete(userId, id);
    }

}
