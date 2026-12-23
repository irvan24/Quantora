package com.quantora.backend.research.controller;

import com.quantora.backend.auth.security.CurrentUserId;
import com.quantora.backend.research.dto.ResearchProgressRequest;
import com.quantora.backend.research.dto.ResearchProgressResponse;
import com.quantora.backend.research.service.CompanyVisitService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/research/progress")
public class ResearchProgressController {

    private final CompanyVisitService companyVisitService;

    public ResearchProgressController(CompanyVisitService companyVisitService) {
        this.companyVisitService = companyVisitService;
    }

    @GetMapping("/{symbol}")
    public ResearchProgressResponse get(@CurrentUserId Long userId, @PathVariable String symbol) {
        return companyVisitService.progress(userId, symbol);
    }

    @PutMapping("/{symbol}")
    public ResearchProgressResponse save(
            @CurrentUserId Long userId,
            @PathVariable String symbol,
            @Valid @RequestBody ResearchProgressRequest request
    ) {
        return companyVisitService.saveProgress(userId, symbol, request.reviewedAreas());
    }
}
