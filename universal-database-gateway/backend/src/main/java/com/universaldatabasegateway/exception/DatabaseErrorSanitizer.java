package com.universaldatabasegateway.exception;

import org.springframework.http.HttpStatus;

import java.net.ConnectException;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.sql.SQLException;
import java.sql.SQLInvalidAuthorizationSpecException;
import java.sql.SQLNonTransientConnectionException;
import java.sql.SQLTimeoutException;
import java.sql.SQLTransientConnectionException;
import java.util.regex.Pattern;

/**
 * Translates low-level JDBC/network exceptions into safe, actionable user messages
 * without exposing passwords, JDBC URLs, server paths, or stack traces.
 */
public final class DatabaseErrorSanitizer {

    private static final Pattern PASSWORD_PATTERN = Pattern.compile("(?i)(password|pwd|secret|token)\\s*=\\s*[^\\s;&]+");
    private static final Pattern JDBC_URL_PATTERN = Pattern.compile("jdbc:[a-zA-Z0-9:]+://[^\\s]+");

    private DatabaseErrorSanitizer() {}

    public static String sanitizeMessage(String raw) {
        if (raw == null || raw.isBlank()) {
            return "Unknown error";
        }
        String sanitized = PASSWORD_PATTERN.matcher(raw).replaceAll("$1=***");
        sanitized = JDBC_URL_PATTERN.matcher(sanitized).replaceAll("jdbc:***/***");
        sanitized = sanitized.replaceAll("[\\r\\n]+", " ").trim();
        return sanitized.length() > 400 ? sanitized.substring(0, 400) + "..." : sanitized;
    }

    public static DatabaseConnectionException translate(Throwable throwable, String operation) {
        Throwable root = findRootCause(throwable);
        String msg = lower(throwable.getMessage()) + " " + lower(root.getMessage());

        if (root instanceof UnknownHostException || msg.contains("unknown host") || msg.contains("name or service not known")) {
            return new DatabaseConnectionException("INVALID_HOST",
                    "Hostname could not be resolved. Verify the server hostname or IP address.", HttpStatus.BAD_REQUEST);
        }
        if (root instanceof SQLInvalidAuthorizationSpecException
                || msg.contains("password authentication failed")
                || msg.contains("access denied for user")
                || msg.contains("ora-01017")
                || msg.contains("login failed for user")) {
            return new DatabaseConnectionException("INVALID_CREDENTIALS",
                    "Database authentication failed. Verify the username and password.", HttpStatus.BAD_REQUEST);
        }
        if (root instanceof SocketTimeoutException
                || root instanceof SQLTimeoutException
                || msg.contains("timed out")
                || msg.contains("timeout")) {
            if ("query".equalsIgnoreCase(operation)) {
                return new DatabaseConnectionException("QUERY_TIMEOUT",
                        "Query exceeded the configured execution timeout and was cancelled.", HttpStatus.GATEWAY_TIMEOUT);
            }
            return new DatabaseConnectionException("CONNECTION_TIMEOUT",
                    "Connection timed out. Check network reachability, firewall rules, and timeout settings.", HttpStatus.GATEWAY_TIMEOUT);
        }
        if (root instanceof ConnectException || msg.contains("connection refused") || msg.contains("failed to connect")) {
            return new DatabaseConnectionException("SERVER_UNAVAILABLE",
                    "Database server refused the connection. Verify the server is running and the port is open.", HttpStatus.BAD_GATEWAY);
        }
        if (msg.contains("ssl") || msg.contains("tls") || msg.contains("certificate") || msg.contains("pkix")) {
            return new DatabaseConnectionException("SSL_ERROR",
                    "SSL/TLS handshake or certificate validation failed. Verify SSL mode and server certificates.", HttpStatus.BAD_GATEWAY);
        }
        if (msg.contains("database") && (msg.contains("does not exist") || msg.contains("unknown database"))
                || msg.contains("ora-12505") || msg.contains("ora-12514")
                || msg.contains("cannot open database")) {
            return new DatabaseConnectionException("DATABASE_NOT_FOUND",
                    "The specified database, service name, or SID was not found on the server.", HttpStatus.BAD_REQUEST);
        }
        if (msg.contains("permission denied") || msg.contains("insufficient privileges") || msg.contains("ora-01031")) {
            return new DatabaseConnectionException("INSUFFICIENT_DB_PERMISSIONS",
                    "The configured database user lacks sufficient privileges for this operation.", HttpStatus.FORBIDDEN);
        }
        if (msg.contains("pool") && (msg.contains("exhausted") || msg.contains("not available") || msg.contains("request timed out"))) {
            return new DatabaseConnectionException("POOL_EXHAUSTED",
                    "Connection pool is currently exhausted. Try again shortly or reduce concurrent requests.", HttpStatus.SERVICE_UNAVAILABLE);
        }
        if ("query".equalsIgnoreCase(operation) && (throwable instanceof SQLException || root instanceof SQLException)) {
            SQLException sqlEx = (throwable instanceof SQLException s) ? s : (SQLException) root;
            String state = sqlEx.getSQLState() != null ? " (SQLState " + sqlEx.getSQLState() + ")" : "";
            return new DatabaseConnectionException("SQL_ERROR",
                    "SQL execution failed" + state + ": " + sanitizeMessage(sqlEx.getMessage()), HttpStatus.BAD_REQUEST);
        }
        if (root instanceof SQLTransientConnectionException || root instanceof SQLNonTransientConnectionException) {
            return new DatabaseConnectionException("CONNECTION_FAILED",
                    "Unable to establish a database connection. Verify host, port, credentials, and network policy.", HttpStatus.BAD_GATEWAY);
        }
        return new DatabaseConnectionException("DATABASE_ERROR",
                "Database operation failed: " + sanitizeMessage(root.getMessage()), HttpStatus.BAD_GATEWAY);
    }

    private static Throwable findRootCause(Throwable t) {
        Throwable cur = t;
        int depth = 0;
        while (cur.getCause() != null && cur.getCause() != cur && depth++ < 10) {
            cur = cur.getCause();
        }
        return cur;
    }

    private static String lower(String s) {
        return s == null ? "" : s.toLowerCase();
    }
}
