package com.universaldatabasegateway.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "gateway.database")
public record GatewayDatabaseProperties(Pool pool, Query query) {
    public record Pool(
            int defaultMaxSize,
            int hardMaxSize,
            long idleTimeoutMs,
            long maxLifetimeMs,
            int maxActivePools
    ) {
        public int defaultMaxSize() { return defaultMaxSize > 0 ? defaultMaxSize : 5; }
        public int hardMaxSize() { return hardMaxSize > 0 ? hardMaxSize : 20; }
        public long idleTimeoutMs() { return idleTimeoutMs > 0 ? idleTimeoutMs : 300_000L; }
        public long maxLifetimeMs() { return maxLifetimeMs > 0 ? maxLifetimeMs : 1_200_000L; }
        public int maxActivePools() { return maxActivePools > 0 ? maxActivePools : 100; }
    }

    public record Query(
            int defaultTimeoutSeconds,
            int maxTimeoutSeconds,
            int defaultMaxRows,
            int hardMaxRows,
            int defaultPageSize,
            int maxPageSize,
            boolean allowWriteByDefault
    ) {
        public int defaultTimeoutSeconds() { return defaultTimeoutSeconds > 0 ? defaultTimeoutSeconds : 30; }
        public int maxTimeoutSeconds() { return maxTimeoutSeconds > 0 ? maxTimeoutSeconds : 120; }
        public int defaultMaxRows() { return defaultMaxRows > 0 ? defaultMaxRows : 500; }
        public int hardMaxRows() { return hardMaxRows > 0 ? hardMaxRows : 5000; }
        public int defaultPageSize() { return defaultPageSize > 0 ? defaultPageSize : 50; }
        public int maxPageSize() { return maxPageSize > 0 ? maxPageSize : 500; }
    }
}
