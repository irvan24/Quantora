package com.quantora.backend.auth.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Size;

import java.util.Locale;

public record ResendVerificationRequest(
        @Email(message = "Invalid email")
        @Size(max = 254, message = "Invalid email")
        String email
) {
    public ResendVerificationRequest {
        email = email == null || email.isBlank() ? null : email.trim().toLowerCase(Locale.ROOT);
    }
}
