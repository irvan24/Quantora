package com.quantora.backend.usage;

import com.quantora.backend.auth.security.CurrentUserId;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/users/me/usage")
public class UsageController {

    private final UsageQuotaService usage;

    public UsageController(UsageQuotaService usage) {
        this.usage = usage;
    }

    @GetMapping
    public UsageSnapshot current(@CurrentUserId Long userId) {
        return usage.snapshot(userId);
    }
}
