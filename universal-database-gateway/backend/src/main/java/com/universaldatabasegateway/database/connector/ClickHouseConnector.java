package com.universaldatabasegateway.database.connector;

import com.universaldatabasegateway.model.DatabaseType;
import org.springframework.stereotype.Component;

import java.util.Properties;

@Component
public class ClickHouseConnector extends AbstractJdbcConnector {

    @Override
    public DatabaseType getDatabaseType() {
        return DatabaseType.CLICKHOUSE;
    }

    @Override
    public String buildJdbcUrl(DatabaseConnectionSpec spec) {
        String protocol = spec.sslEnabled() ? "https" : "http";
        int port = spec.port() > 0 ? spec.port() : (spec.sslEnabled() ? 8443 : 8123);
        return "jdbc:clickhouse:" + protocol + "://" + sanitizeDbHost(spec) + ":" + port + "/" + spec.databaseName().trim();
    }

    @Override
    public Properties buildDriverProperties(DatabaseConnectionSpec spec) {
        Properties props = super.buildDriverProperties(spec);
        props.setProperty("socket_timeout", String.valueOf(Math.max(5000, (spec.queryTimeoutSeconds() + 5) * 1000)));
        props.setProperty("connection_timeout", String.valueOf(validateTimeoutMs(spec)));
        props.setProperty("ssl", spec.sslEnabled() ? "true" : "false");
        props.setProperty("compress", "1");
        return props;
    }

    @Override
    public String quoteIdentifier(String identifier) {
        if (identifier == null || identifier.isBlank()) {
            throw new IllegalArgumentException("SQL identifier cannot be empty.");
        }
        return "`" + identifier.replace("`", "``") + "`";
    }
}
