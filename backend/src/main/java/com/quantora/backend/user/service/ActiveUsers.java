package com.quantora.backend.user.service;

import com.quantora.backend.common.exception.UnauthorizedException;
import com.quantora.backend.user.entity.User;
import com.quantora.backend.user.repository.UserRepository;
import org.springframework.stereotype.Service;

/**
 * The one place services load the caller's account. {@code JwtAuthenticationFilter} already
 * rejects tokens of deleted accounts; this keeps the same guarantee for code that runs
 * outside a request or races an account deletion.
 */
@Service
public class ActiveUsers {

    private final UserRepository userRepository;

    public ActiveUsers(UserRepository userRepository) {
        this.userRepository = userRepository;
    }

    public User require(Long userId) {
        return userRepository.findById(userId)
                .filter(user -> user.getDeletedAt() == null)
                .orElseThrow(UnauthorizedException::new);
    }

    /** Must be called in a transaction when creation needs to serialize with account cleanup. */
    public User requireForUpdate(Long userId) {
        return userRepository.findForUpdateByIdAndDeletedAtIsNull(userId)
                .orElseThrow(UnauthorizedException::new);
    }
}
