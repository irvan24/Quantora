package com.quantora.backend.reflect.controller;

import com.quantora.backend.auth.security.CurrentUserId;
import com.quantora.backend.reflect.dto.ThesisDraftRequest;
import com.quantora.backend.reflect.dto.ThesisDraftResponse;
import com.quantora.backend.reflect.service.ThesisDraftService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/thesis-drafts")
public class ThesisDraftController {

    private final ThesisDraftService draftService;

    public ThesisDraftController(ThesisDraftService draftService) {
        this.draftService = draftService;
    }

    /** 204 when there is no draft: "nothing saved yet" is the normal case, not an error. */
    @GetMapping("/{symbol}")
    public ResponseEntity<ThesisDraftResponse> get(@CurrentUserId Long userId, @PathVariable String symbol) {
        return draftService.get(userId, symbol)
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.noContent().build());
    }

    @PutMapping("/{symbol}")
    public ThesisDraftResponse save(
            @CurrentUserId Long userId,
            @PathVariable String symbol,
            @Valid @RequestBody ThesisDraftRequest request
    ) {
        return draftService.save(userId, symbol, request.content());
    }

    @DeleteMapping("/{symbol}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void discard(@CurrentUserId Long userId, @PathVariable String symbol) {
        draftService.discard(userId, symbol);
    }
}
