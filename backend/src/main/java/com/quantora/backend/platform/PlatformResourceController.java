package com.quantora.backend.platform;

import com.quantora.backend.auth.security.CurrentUserId;
import com.quantora.backend.common.exception.NotFoundException;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
class PlatformResourceController {
    private final PlatformRegistry registry;

    PlatformResourceController(PlatformRegistry registry) {
        this.registry = registry;
    }

    @GetMapping("/api/platform/resource")
    ResponseEntity<PlatformRegistry.Card> resource(@CurrentUserId Long userId, @RequestParam String id) {
        if (userId == null) throw new NotFoundException("Resource not available");
        var card = registry.resolve(id);
        if (card == null) throw new NotFoundException("Resource not available");
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(card);
    }
}
