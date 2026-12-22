package com.universaldatabasegateway.dto;

import jakarta.validation.constraints.NotBlank;
import java.time.Instant;
import java.util.Set;
import java.util.UUID;

public final class AuthDtos {
    private AuthDtos() {}

    public record LoginRequest(
            @NotBlank(message = "Username or email is required.")
            String usernameOrEmail,
            @NotBlank(message = "Password is required.")
            String password
    ) {}

    public record LoginResponse(
            String token,
            Instant expiresAt,
            UserProfileDto user
    ) {}

    public record UserProfileDto(
            UUID id,
            UUID tenantId,
            String tenantName,
            String username,
            String email,
            String fullName,
            Set<String> roles
    ) {}
}
