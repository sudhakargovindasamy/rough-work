package com.universaldatabasegateway.database.connector;

import com.universaldatabasegateway.model.DatabaseType;
import org.springframework.stereotype.Component;

import java.util.Properties;

@Component
public class MySQLConnector extends AbstractJdbcConnector {

    @Override
    public DatabaseType getDatabaseType() {
        return DatabaseType.MYSQL;
    }

    @Override
    public String buildJdbcUrl(DatabaseConnectionSpec spec) {
        return "jdbc:mysql://" + sanitizeDbHost(spec) + ":" + validatePort(spec) + "/" + spec.databaseName().trim();
    }

    @Override
    public Properties buildDriverProperties(DatabaseConnectionSpec spec) {
        Properties props = super.buildDriverProperties(spec);
        int timeoutMs = validateTimeoutMs(spec);
        props.setProperty("connectTimeout", String.valueOf(timeoutMs));
        props.setProperty("socketTimeout", String.valueOf(Math.max(5000, (spec.queryTimeoutSeconds() + 5) * 1000)));
        props.setProperty("allowMultiQueries", "false");
        props.setProperty("allowLoadLocalInfile", "false");
        props.setProperty("autoDeserialize", "false");
        props.setProperty("useUnicode", "true");
        props.setProperty("characterEncoding", "UTF-8");
        if (spec.sslEnabled()) {
            String mode = (spec.sslMode() != null && !spec.sslMode().isBlank()) ? spec.sslMode() : "REQUIRED";
            props.setProperty("sslMode", mode);
        } else {
            props.setProperty("sslMode", "DISABLED");
        }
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
