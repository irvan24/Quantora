package com.quantora.backend.onboarding.controller;

import com.quantora.backend.auth.security.CurrentUserId;
import com.quantora.backend.onboarding.dto.OnboardingRequest;
import com.quantora.backend.onboarding.dto.OnboardingResponse;
import com.quantora.backend.onboarding.service.OnboardingService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/onboarding")
public class OnboardingController {

    private final OnboardingService onboardingService;

    public OnboardingController(OnboardingService onboardingService) {
        this.onboardingService = onboardingService;
    }

    @GetMapping
    public OnboardingResponse get(@CurrentUserId Long userId) {
        return onboardingService.get(userId);
    }

    @PutMapping
    public OnboardingResponse save(
            @CurrentUserId Long userId,
            @Valid @RequestBody OnboardingRequest request
    ) {
        return onboardingService.save(userId, request);
    }

}
