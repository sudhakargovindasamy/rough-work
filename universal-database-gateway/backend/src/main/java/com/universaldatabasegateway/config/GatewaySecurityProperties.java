package com.universaldatabasegateway.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.List;

@ConfigurationProperties(prefix = "gateway.security")
public record GatewaySecurityProperties(
        Jwt jwt,
        Cors cors,
        Encryption encryption,
        Bootstrap bootstrap,
        RateLimit rateLimit,
        NetworkPolicy networkPolicy
) {
    public record Jwt(String secret, String issuer, long expirationMinutes) {
        public long expirationMinutes() {
            return expirationMinutes > 0 ? expirationMinutes : 480;
        }
    }

    public record Cors(List<String> allowedOrigins) {
        public List<String> allowedOrigins() {
            return allowedOrigins != null ? allowedOrigins : List.of("http://localhost:5173");
        }
    }

    public record Encryption(String masterKeyBase64, String keyVersion) {
        public String keyVersion() {
            return (keyVersion != null && !keyVersion.isBlank()) ? keyVersion : "v1";
        }
    }

    public record Bootstrap(
            boolean enabled,
            String tenantName,
            String tenantSlug,
            String adminUsername,
            String adminEmail,
            String adminPassword
    ) {}

    public record RateLimit(
            boolean enabled,
            int authRequestsPerMinute,
            int queryRequestsPerMinute,
            int connectionTestPerMinute
    ) {}

    public record NetworkPolicy(
            boolean allowLoopback,
            boolean allowPrivateRanges,
            boolean blockCloudMetadata,
            String allowedHosts,
            String deniedHosts,
            String allowedPorts
    ) {}
}
