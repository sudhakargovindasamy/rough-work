package com.universaldatabasegateway.security;

import java.util.Set;
import java.util.UUID;

public record AuthenticatedUser(
        UUID userId,
        UUID tenantId,
        String tenantName,
        String username,
        String email,
        String fullName,
        Set<String> roles,
        String jti
) {
    public boolean isAdmin() {
        return roles.contains("ROLE_ADMIN");
    }

    public boolean canWriteQueries() {
        return roles.contains("ROLE_ADMIN") || roles.contains("ROLE_QUERY_EDITOR");
    }

    public boolean isReadOnlyRole() {
        return roles.contains("ROLE_READONLY")
                && !roles.contains("ROLE_ADMIN")
                && !roles.contains("ROLE_USER")
                && !roles.contains("ROLE_QUERY_EDITOR");
    }
}
