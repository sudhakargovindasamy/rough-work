package com.universaldatabasegateway.database.connector;

import com.universaldatabasegateway.exception.SecurityPolicyException;
import com.universaldatabasegateway.model.DatabaseType;
import org.springframework.stereotype.Component;

import java.util.Properties;

@Component
public class SQLiteConnector extends AbstractJdbcConnector {

    @Override
    public DatabaseType getDatabaseType() {
        return DatabaseType.SQLITE;
    }

    @Override
    public String buildJdbcUrl(DatabaseConnectionSpec spec) {
        String dbPath = validateEmbeddedPath(spec.databaseName());
        return "jdbc:sqlite:" + dbPath;
    }

    @Override
    public Properties buildDriverProperties(DatabaseConnectionSpec spec) {
        Properties props = new Properties();
        props.setProperty("busy_timeout", String.valueOf(validateTimeoutMs(spec)));
        if (spec.readOnly() && !":memory:".equalsIgnoreCase(spec.databaseName().trim())) {
            // SQLite open_mode bitmask: 1 = SQLITE_OPEN_READONLY
            props.setProperty("open_mode", "1");
        }
        return props;
    }

    static String validateEmbeddedPath(String rawPath) {
        if (rawPath == null || rawPath.isBlank()) {
            throw new SecurityPolicyException("INVALID_DB_PATH", "Database file path or ':memory:' is required.");
        }
        String p = rawPath.trim();
        if (":memory:".equalsIgnoreCase(p)) {
            return ":memory:";
        }
        if (p.indexOf('\0') >= 0 || p.contains("..") || p.toLowerCase().contains("jdbc:")) {
            throw new SecurityPolicyException("INVALID_DB_PATH", "Path traversal or unsafe characters are blocked.");
        }
        String lower = p.toLowerCase();
        if (lower.startsWith("/etc/") || lower.startsWith("/proc/") || lower.startsWith("/sys/")
                || lower.startsWith("c:\\windows\\") || lower.startsWith("c:/windows/")) {
            throw new SecurityPolicyException("INVALID_DB_PATH", "Access to operating system directories is blocked.");
        }
        return p;
    }
}
