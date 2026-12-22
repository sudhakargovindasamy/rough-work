package com.universaldatabasegateway.database.metadata;

import com.universaldatabasegateway.exception.SecurityPolicyException;
import org.springframework.stereotype.Component;

import java.util.Locale;
import java.util.Set;

/**
 * Validates SQL statements before execution:
 * - Rejects multi-statement queries (semicolon chaining)
 * - Strips comments and string literals before keyword classification
 * - Enforces read-only mode by default (SELECT, WITH, SHOW, DESCRIBE, EXPLAIN, PRAGMA)
 * - Blocks high-risk administrative/system commands unless explicitly allowed
 */
@Component
public class SqlSecurityGuard {

    private static final Set<String> READ_KEYWORDS = Set.of(
            "SELECT", "WITH", "SHOW", "DESCRIBE", "DESC", "EXPLAIN", "VALUES", "PRAGMA"
    );

    private static final Set<String> WRITE_KEYWORDS = Set.of(
            "INSERT", "UPDATE", "DELETE", "MERGE"
    );

    private static final Set<String> BLOCKED_DDL_ADMIN_KEYWORDS = Set.of(
            "DROP", "TRUNCATE", "ALTER", "CREATE", "GRANT", "REVOKE",
            "EXEC", "EXECUTE", "CALL", "SHUTDOWN", "COPY", "LOAD", "INTO"
    );

    public SqlAnalysis analyze(String rawSql, boolean writeAllowed, boolean writeConfirmed) {
        if (rawSql == null || rawSql.isBlank()) {
            throw new SecurityPolicyException("EMPTY_SQL", "SQL statement cannot be empty.");
        }
        String trimmed = rawSql.trim();
        // Strip single trailing semicolon for convenience, but disallow multiple statements
        if (trimmed.endsWith(";")) {
            trimmed = trimmed.substring(0, trimmed.length() - 1).trim();
        }
        if (trimmed.isEmpty()) {
            throw new SecurityPolicyException("EMPTY_SQL", "SQL statement cannot be empty.");
        }

        String stripped = stripCommentsAndLiterals(trimmed);
        if (stripped.contains(";")) {
            throw new SecurityPolicyException("MULTI_STATEMENT_BLOCKED",
                    "Multiple SQL statements in a single execution are not permitted.");
        }

        String normalizedUpper = stripped.trim().toUpperCase(Locale.ROOT);
        String firstToken = extractFirstKeyword(normalizedUpper);

        if (firstToken.isEmpty()) {
            throw new SecurityPolicyException("INVALID_SQL", "Could not determine SQL statement type.");
        }

        if (BLOCKED_DDL_ADMIN_KEYWORDS.contains(firstToken)) {
            throw new SecurityPolicyException("DDL_ADMIN_BLOCKED",
                    "Statement type '" + firstToken + "' is blocked by the gateway security policy.");
        }

        // Prevent SELECT ... INTO outfile / new table creation attacks
        if ("SELECT".equals(firstToken) && normalizedUpper.matches("(?s).*\\bINTO\\s+(OUTFILE|DUMPFILE)\\b.*")) {
            throw new SecurityPolicyException("UNSAFE_SELECT_BLOCKED",
                    "SELECT INTO OUTFILE/DUMPFILE is blocked by security policy.");
        }

        if (READ_KEYWORDS.contains(firstToken)) {
            // Check WITH ... INSERT/UPDATE/DELETE CTE write disguised as WITH
            if ("WITH".equals(firstToken) && normalizedUpper.matches("(?s).*\\b(INSERT|UPDATE|DELETE|DROP|ALTER|CREATE|TRUNCATE)\\b.*")) {
                if (!writeAllowed) {
                    throw new SecurityPolicyException("READ_ONLY_VIOLATION",
                            "This connection is read-only. Data-modifying CTE queries are not allowed.");
                }
                if (!writeConfirmed) {
                    throw new SecurityPolicyException("WRITE_CONFIRMATION_REQUIRED",
                            "Write confirmation is required before executing data-modifying SQL.");
                }
                return new SqlAnalysis(trimmed, firstToken, true);
            }
            return new SqlAnalysis(trimmed, firstToken, false);
        }

        if (WRITE_KEYWORDS.contains(firstToken)) {
            if (!writeAllowed) {
                throw new SecurityPolicyException("READ_ONLY_VIOLATION",
                        "Write operation '" + firstToken + "' is blocked. Connection is read-only or user lacks write permission.");
            }
            if (!writeConfirmed) {
                throw new SecurityPolicyException("WRITE_CONFIRMATION_REQUIRED",
                        "Please confirm execution of this " + firstToken + " statement.");
            }
            return new SqlAnalysis(trimmed, firstToken, true);
        }

        throw new SecurityPolicyException("UNSUPPORTED_STATEMENT",
                "Statement type '" + firstToken + "' is not allowed by the gateway SQL policy.");
    }

    private String extractFirstKeyword(String upper) {
        int i = 0;
        while (i < upper.length() && (upper.charAt(i) == '(' || Character.isWhitespace(upper.charAt(i)))) {
            i++;
        }
        int start = i;
        while (i < upper.length() && Character.isLetter(upper.charAt(i))) {
            i++;
        }
        return upper.substring(start, i);
    }

    String stripCommentsAndLiterals(String sql) {
        StringBuilder out = new StringBuilder(sql.length());
        int n = sql.length();
        boolean inSingle = false;
        boolean inDouble = false;
        boolean inLineComment = false;
        boolean inBlockComment = false;

        for (int i = 0; i < n; i++) {
            char c = sql.charAt(i);
            char next = (i + 1 < n) ? sql.charAt(i + 1) : '\0';

            if (inLineComment) {
                if (c == '\n') {
                    inLineComment = false;
                    out.append(' ');
                }
                continue;
            }
            if (inBlockComment) {
                if (c == '*' && next == '/') {
                    inBlockComment = false;
                    i++;
                    out.append(' ');
                }
                continue;
            }
            if (inSingle) {
                if (c == '\'' && next == '\'') {
                    i++;
                } else if (c == '\'') {
                    inSingle = false;
                    out.append(" '' ");
                }
                continue;
            }
            if (inDouble) {
                if (c == '"' && next == '"') {
                    i++;
                } else if (c == '"') {
                    inDouble = false;
                    out.append(" \"\" ");
                }
                continue;
            }

            if (c == '-' && next == '-') {
                inLineComment = true;
                i++;
            } else if (c == '/' && next == '*') {
                inBlockComment = true;
                i++;
            } else if (c == '\'') {
                inSingle = true;
            } else if (c == '"') {
                inDouble = true;
            } else {
                out.append(c);
            }
        }
        return out.toString();
    }

    public record SqlAnalysis(String cleanedSql, String statementType, boolean mutating) {}
}
