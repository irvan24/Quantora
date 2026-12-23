package com.quantora.backend.user.controller;

import com.quantora.backend.auth.dto.UserResponse;
import com.quantora.backend.auth.security.CurrentUserId;
import com.quantora.backend.user.dto.ChangePasswordRequest;
import com.quantora.backend.user.dto.DeleteAccountRequest;
import com.quantora.backend.user.dto.UpdateProfileRequest;
import com.quantora.backend.user.service.UserService;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/users/me")
public class UserController {

    private final UserService userService;

    public UserController(UserService userService) {
        this.userService = userService;
    }

    @PutMapping
    public UserResponse updateProfile(
            @CurrentUserId Long userId,
            @Valid @RequestBody UpdateProfileRequest request
    ) {
        return userService.updateProfile(userId, request);
    }

    @PutMapping("/password")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void changePassword(
            @CurrentUserId Long userId,
            @Valid @RequestBody ChangePasswordRequest request
    ) {
        userService.changePassword(userId, request);
    }

    @DeleteMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteAccount(
            @CurrentUserId Long userId,
            @Valid @RequestBody DeleteAccountRequest request,
            HttpServletResponse response
    ) {
        userService.deleteAccount(userId, request, response);
    }

}
