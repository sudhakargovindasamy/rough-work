package com.universaldatabasegateway.database.connector;

import com.universaldatabasegateway.exception.DatabaseErrorSanitizer;
import com.universaldatabasegateway.model.DatabaseType;

import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Properties;

public abstract class AbstractJdbcConnector implements DatabaseConnector {

    @Override
    public String getDriverClassName() {
        return getDatabaseType().getDriverClassName();
    }

    @Override
    public String getValidationQuery() {
        return "SELECT 1";
    }

    @Override
    public Properties buildDriverProperties(DatabaseConnectionSpec spec) {
        Properties props = new Properties();
        props.setProperty("user", spec.username());
        props.setProperty("password", spec.password());
        return props;
    }

    @Override
    public Connection openDirectConnection(DatabaseConnectionSpec spec) throws SQLException {
        try {
            Class.forName(getDriverClassName());
        } catch (ClassNotFoundException ex) {
            throw new SQLException("JDBC driver class not available: " + getDriverClassName(), ex);
        }
        String url = buildJdbcUrl(spec);
        Properties props = buildDriverProperties(spec);
        int loginSeconds = Math.max(2, (int) Math.ceil(spec.connectionTimeoutMs() / 1000.0));
        int prevTimeout = DriverManager.getLoginTimeout();
        try {
            DriverManager.setLoginTimeout(loginSeconds);
            Connection conn = DriverManager.getConnection(url, props);
            if (spec.readOnly()) {
                try {
                    conn.setReadOnly(true);
                } catch (SQLException ignored) {
                    // Some drivers/modes reject setReadOnly; query guard still enforces read-only.
                }
            }
            return conn;
        } finally {
            DriverManager.setLoginTimeout(prevTimeout);
        }
    }

    @Override
    public TestConnectionResult testConnection(DatabaseConnectionSpec spec) {
        long start = System.currentTimeMillis();
        try (Connection conn = openDirectConnection(spec);
             PreparedStatement ps = conn.prepareStatement(getValidationQuery())) {
            ps.setQueryTimeout(Math.max(2, Math.min(30, spec.queryTimeoutSeconds())));
            try (ResultSet ignored = ps.executeQuery()) {
                DatabaseMetaData md = conn.getMetaData();
                long elapsed = System.currentTimeMillis() - start;
                return new TestConnectionResult(
                        true,
                        md.getDatabaseProductName(),
                        md.getDatabaseProductVersion(),
                        elapsed,
                        "Connection succeeded."
                );
            }
        } catch (Throwable ex) {
            throw DatabaseErrorSanitizer.translate(ex, "connect");
        }
    }

    @Override
    public String quoteIdentifier(String identifier) {
        if (identifier == null || identifier.isBlank()) {
            throw new IllegalArgumentException("SQL identifier cannot be empty.");
        }
        String escaped = identifier.replace("\"", "\"\"");
        return "\"" + escaped + "\"";
    }

    @Override
    public String buildPaginatedSelectSql(String qualifiedTable,
                                          String orderByClause,
                                          String whereClause,
                                          int offset,
                                          int limit) {
        StringBuilder sql = new StringBuilder("SELECT * FROM ").append(qualifiedTable);
        if (whereClause != null && !whereClause.isBlank()) {
            sql.append(" WHERE ").append(whereClause);
        }
        if (orderByClause != null && !orderByClause.isBlank()) {
            sql.append(" ORDER BY ").append(orderByClause);
        }
        sql.append(" LIMIT ").append(limit).append(" OFFSET ").append(offset);
        return sql.toString();
    }

    @Override
    public String buildCountSql(String qualifiedTable, String whereClause) {
        StringBuilder sql = new StringBuilder("SELECT COUNT(*) FROM ").append(qualifiedTable);
        if (whereClause != null && !whereClause.isBlank()) {
            sql.append(" WHERE ").append(whereClause);
        }
        return sql.toString();
    }

    protected String sanitizeDbHost(DatabaseConnectionSpec spec) {
        if (spec.host() == null || spec.host().isBlank()) {
            throw new IllegalArgumentException("Host is required.");
        }
        return spec.host().trim();
    }

    protected int validateTimeoutMs(DatabaseConnectionSpec spec) {
        return Math.max(1000, Math.min(60_000, spec.connectionTimeoutMs()));
    }

    protected int validatePort(DatabaseConnectionSpec spec) {
        return spec.port() > 0 ? spec.port() : getDatabaseType().getDefaultPort();
    }

    @Override
    public abstract DatabaseType getDatabaseType();
}
