package com.universaldatabasegateway.security;

import com.universaldatabasegateway.config.GatewaySecurityProperties;
import com.universaldatabasegateway.exception.GatewayException;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * In-memory sliding-window rate limiter protecting auth, connection test, and query endpoints.
 * For multi-instance deployments, swap backing store for Redis.
 */
@Service
public class RateLimitService {

    private static final long WINDOW_MS = 60_000L;

    private final GatewaySecurityProperties.RateLimit config;
    private final Map<String, Deque<Long>> buckets = new ConcurrentHashMap<>();

    public RateLimitService(GatewaySecurityProperties properties) {
        this.config = properties.rateLimit();
    }

    public void checkAuthLimit(String key) {
        enforce("auth:" + key, Math.max(1, config.authRequestsPerMinute()));
    }

    public void checkQueryLimit(String key) {
        enforce("query:" + key, Math.max(1, config.queryRequestsPerMinute()));
    }

    public void checkConnectionTestLimit(String key) {
        enforce("test:" + key, Math.max(1, config.connectionTestPerMinute()));
    }

    private void enforce(String bucketKey, int maxRequestsPerMinute) {
        if (!config.enabled()) {
            return;
        }
        long now = System.currentTimeMillis();
        long cutoff = now - WINDOW_MS;
        Deque<Long> timestamps = buckets.computeIfAbsent(bucketKey, k -> new ArrayDeque<>());
        synchronized (timestamps) {
            while (!timestamps.isEmpty() && timestamps.peekFirst() < cutoff) {
                timestamps.pollFirst();
            }
            if (timestamps.size() >= maxRequestsPerMinute) {
                throw new GatewayException(
                        "RATE_LIMIT_EXCEEDED",
                        "Too many requests. Please wait a minute before trying again.",
                        HttpStatus.TOO_MANY_REQUESTS
                );
            }
            timestamps.addLast(now);
        }
    }

    @Scheduled(fixedDelay = 300_000L)
    void cleanupStaleBuckets() {
        long cutoff = System.currentTimeMillis() - WINDOW_MS;
        buckets.entrySet().removeIf(entry -> {
            Deque<Long> q = entry.getValue();
            synchronized (q) {
                while (!q.isEmpty() && q.peekFirst() < cutoff) {
                    q.pollFirst();
                }
                return q.isEmpty();
            }
        });
    }
}
