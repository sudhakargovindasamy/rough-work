package com.universaldatabasegateway.database.pool;

import com.universaldatabasegateway.config.GatewayDatabaseProperties;
import com.universaldatabasegateway.database.connector.DatabaseConnectionSpec;
import com.universaldatabasegateway.database.connector.DatabaseConnector;
import com.universaldatabasegateway.database.factory.DatabaseConnectorFactory;
import com.universaldatabasegateway.exception.DatabaseConnectionException;
import com.universaldatabasegateway.exception.DatabaseErrorSanitizer;
import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Manages isolated HikariCP connection pools per customer database connection.
 * A failure or slowdown in one customer's pool cannot starve or impact other tenants.
 */
@Component
public class DatabasePoolManager {

    private static final Logger log = LoggerFactory.getLogger(DatabasePoolManager.class);

    private final DatabaseConnectorFactory connectorFactory;
    private final GatewayDatabaseProperties.Pool poolProps;
    private final Map<UUID, HikariDataSource> pools = new ConcurrentHashMap<>();

    public DatabasePoolManager(DatabaseConnectorFactory connectorFactory,
                               GatewayDatabaseProperties dbProperties) {
        this.connectorFactory = connectorFactory;
        this.poolProps = dbProperties.pool();
    }

    public synchronized void openPool(DatabaseConnectionSpec spec) {
        UUID id = spec.connectionId();
        closePool(id);

        if (pools.size() >= poolProps.maxActivePools()) {
            throw new DatabaseConnectionException("POOL_LIMIT_REACHED",
                    "Maximum number of active connection pools has been reached. Disconnect an unused database first.",
                    HttpStatus.SERVICE_UNAVAILABLE);
        }

        DatabaseConnector connector = connectorFactory.getConnector(spec.dbType());
        HikariConfig config = new HikariConfig();
        config.setPoolName("udg-conn-" + id.toString().substring(0, 8));
        config.setDriverClassName(connector.getDriverClassName());
        config.setJdbcUrl(connector.buildJdbcUrl(spec));
        config.setDataSourceProperties(connector.buildDriverProperties(spec));
        if (!spec.dbType().isEmbedded()) {
            config.setUsername(spec.username());
            config.setPassword(spec.password());
        }
        config.setConnectionTestQuery(connector.getValidationQuery());

        int maxPool = spec.dbType().isEmbedded() ? 1 : Math.max(1, Math.min(poolProps.hardMaxSize(),
                spec.maxPoolSize() > 0 ? spec.maxPoolSize() : poolProps.defaultMaxSize()));
        config.setMaximumPoolSize(maxPool);
        config.setMinimumIdle(1);
        config.setConnectionTimeout(Math.max(2000L, Math.min(30_000L, spec.connectionTimeoutMs())));
        if (!spec.dbType().isEmbedded()) {
            config.setIdleTimeout(poolProps.idleTimeoutMs());
            // Embedded drivers (SQLite/DuckDB) forbid toggling readOnly after connect; enforced via driver props + SqlSecurityGuard
            config.setReadOnly(spec.readOnly());
        }
        config.setMaxLifetime(poolProps.maxLifetimeMs());
        config.setAutoCommit(true);

        // Fail fast so connect endpoint returns meaningful error without hanging
        config.setInitializationFailTimeout(Math.max(3000L, Math.min(20_000L, spec.connectionTimeoutMs())));

        try {
            HikariDataSource ds = new HikariDataSource(config);
            pools.put(id, ds);
            log.info("Opened connection pool id={} type={} maxSize={}", id, spec.dbType(), maxPool);
        } catch (Throwable ex) {
            throw DatabaseErrorSanitizer.translate(ex, "connect");
        }
    }

    public Connection borrowConnection(UUID connectionId) {
        HikariDataSource ds = pools.get(connectionId);
        if (ds == null || ds.isClosed()) {
            throw new DatabaseConnectionException("NOT_CONNECTED",
                    "Database connection is not active. Click Connect before browsing or running queries.",
                    HttpStatus.CONFLICT);
        }
        try {
            return ds.getConnection();
        } catch (SQLException ex) {
            throw DatabaseErrorSanitizer.translate(ex, "connect");
        }
    }

    public boolean isPoolActive(UUID connectionId) {
        HikariDataSource ds = pools.get(connectionId);
        return ds != null && !ds.isClosed();
    }

    public void closePool(UUID connectionId) {
        HikariDataSource ds = pools.remove(connectionId);
        if (ds != null && !ds.isClosed()) {
            try {
                ds.close();
                log.info("Closed connection pool id={}", connectionId);
            } catch (Exception ex) {
                log.warn("Error closing pool id={}: {}", connectionId, ex.getMessage());
            }
        }
    }

    public int getActivePoolCount() {
        return pools.size();
    }

    @PreDestroy
    public void shutdownAll() {
        for (UUID id : pools.keySet()) {
            closePool(id);
        }
    }
}
