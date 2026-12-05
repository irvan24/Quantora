package com.quantora.backend.portfolio.controller;

import com.quantora.backend.auth.security.CurrentUserId;
import com.quantora.backend.portfolio.dto.HoldingRequest;
import com.quantora.backend.portfolio.dto.HoldingResponse;
import com.quantora.backend.portfolio.dto.HoldingUpdateRequest;
import com.quantora.backend.portfolio.dto.PerformanceResponse;
import com.quantora.backend.portfolio.dto.PortfolioResponse;
import com.quantora.backend.portfolio.service.PortfolioService;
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

@RestController
@RequestMapping("/api/portfolio")
public class PortfolioController {

    private final PortfolioService portfolioService;

    public PortfolioController(PortfolioService portfolioService) {
        this.portfolioService = portfolioService;
    }

    @GetMapping
    public PortfolioResponse get(@CurrentUserId Long userId) {
        return portfolioService.get(userId);
    }

    @GetMapping("/performance")
    public PerformanceResponse performance(@CurrentUserId Long userId) {
        return portfolioService.performance(userId);
    }

    @PostMapping("/holdings")
    @ResponseStatus(HttpStatus.CREATED)
    public HoldingResponse add(
            @CurrentUserId Long userId,
            @Valid @RequestBody HoldingRequest request
    ) {
        return portfolioService.add(userId, request);
    }

    @PutMapping("/holdings/{id}")
    public HoldingResponse update(
            @CurrentUserId Long userId,
            @PathVariable Long id,
            @Valid @RequestBody HoldingUpdateRequest request
    ) {
        return portfolioService.update(userId, id, request);
    }

    @DeleteMapping("/holdings/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void remove(@CurrentUserId Long userId, @PathVariable Long id) {
        portfolioService.remove(userId, id);
    }

}
