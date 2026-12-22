package com.universaldatabasegateway.dto;

import com.universaldatabasegateway.model.ConnectionStatus;
import com.universaldatabasegateway.model.DatabaseType;
import com.universaldatabasegateway.model.OracleConnectionMode;
import jakarta.validation.constraints.*;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class ConnectionDtos {
    private ConnectionDtos() {}

    public record DatabaseTypeInfoDto(
            DatabaseType type,
            String displayName,
            int defaultPort,
            String monacoLanguage,
            List<String> supportedSslModes,
            boolean driverAvailable
    ) {}

    public record ConnectionRequest(
            @NotBlank(message = "Connection name is required.")
            @Size(max = 150)
            String name,

            @Size(max = 500)
            String description,

            @NotNull(message = "Database type is required.")
            DatabaseType dbType,

            @NotBlank(message = "Hostname or IP address is required.")
            @Size(max = 255)
            String host,

            @Min(value = 1, message = "Port must be at least 1.")
            @Max(value = 65535, message = "Port must be at most 65535.")
            int port,

            @NotBlank(message = "Database name, service name, or SID is required.")
            @Size(max = 255)
            String databaseName,

            OracleConnectionMode oracleConnectionMode,

            @NotBlank(message = "Username is required.")
            @Size(max = 255)
            String username,

            // Required on create/test; optional on update (keeps existing encrypted password when blank)
            @Size(max = 1000)
            String password,

            boolean sslEnabled,

            @Size(max = 40)
            String sslMode,

            boolean sslTrustServerCert,

            @Min(1000) @Max(60000)
            Integer connectionTimeoutMs,

            @Min(1) @Max(120)
            Integer queryTimeoutSeconds,

            @Min(1) @Max(20)
            Integer maxPoolSize,

            Boolean readOnly
    ) {}

    public record ConnectionResponse(
            UUID id,
            String name,
            String description,
            DatabaseType dbType,
            String host,
            int port,
            String databaseName,
            OracleConnectionMode oracleConnectionMode,
            String username,
            boolean hasPassword,
            boolean sslEnabled,
            String sslMode,
            boolean sslTrustServerCert,
            int connectionTimeoutMs,
            int queryTimeoutSeconds,
            int maxPoolSize,
            boolean readOnly,
            ConnectionStatus status,
            boolean poolActive,
            Instant lastConnectedAt,
            Instant lastTestedAt,
            String lastErrorMessage,
            Instant createdAt,
            Instant updatedAt
    ) {}

    public record TestConnectionResponse(
            boolean success,
            String databaseProduct,
            String databaseVersion,
            long latencyMs,
            String message
    ) {}

    public record DashboardSummaryDto(
            long totalConnections,
            long activeConnections,
            long failedConnections,
            int supportedDatabaseCount,
            List<DatabaseTypeInfoDto> supportedDatabases,
            List<ConnectionResponse> recentConnections,
            List<AuditLogDto> recentActivity
    ) {}

    public record AuditLogDto(
            UUID id,
            String username,
            String action,
            String resourceType,
            String resourceId,
            String status,
            String ipAddress,
            String details,
            Instant createdAt
    ) {}
}
