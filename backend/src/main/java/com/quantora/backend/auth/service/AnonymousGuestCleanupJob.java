package com.quantora.backend.auth.service;

import com.quantora.backend.config.PublicDemoProperties;
import com.quantora.backend.user.entity.User;
import com.quantora.backend.user.repository.UserRepository;
import com.quantora.backend.user.service.UserService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.List;

@Component
public class AnonymousGuestCleanupJob {

    private static final Logger log = LoggerFactory.getLogger(AnonymousGuestCleanupJob.class);

    private final PublicDemoProperties demo;
    private final UserRepository users;
    private final UserService userService;

    public AnonymousGuestCleanupJob(PublicDemoProperties demo, UserRepository users, UserService userService) {
        this.demo = demo;
        this.users = users;
        this.userService = userService;
    }

    @Scheduled(cron = "${quantora.demo.guest-cleanup-cron:0 30 3 * * *}")
    public void purge() {
        LocalDateTime cutoff = LocalDateTime.now().minus(demo.guestRetention());
        List<User> inactive = users.findInactiveAnonymous(cutoff);
        int purged = 0;
        for (User guest : inactive) {
            userService.purgeAnonymousAccount(guest.getId());
            purged++;
        }
        if (purged > 0) {
            log.info("Purged {} inactive anonymous demo accounts", purged);
        }
    }
}
