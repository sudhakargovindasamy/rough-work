package com.universaldatabasegateway.database.connector;

import com.universaldatabasegateway.model.DatabaseType;
import org.springframework.stereotype.Component;

import java.util.Properties;

@Component
public class CockroachDBConnector extends AbstractJdbcConnector {

    @Override
    public DatabaseType getDatabaseType() {
        return DatabaseType.COCKROACHDB;
    }

    @Override
    public String buildJdbcUrl(DatabaseConnectionSpec spec) {
        return "jdbc:postgresql://" + sanitizeDbHost(spec) + ":" + validatePort(spec) + "/" + spec.databaseName().trim();
    }

    @Override
    public Properties buildDriverProperties(DatabaseConnectionSpec spec) {
        Properties props = super.buildDriverProperties(spec);
        int timeoutSec = Math.max(1, (int) Math.ceil(validateTimeoutMs(spec) / 1000.0));
        props.setProperty("connectTimeout", String.valueOf(timeoutSec));
        props.setProperty("socketTimeout", String.valueOf(Math.max(5, spec.queryTimeoutSeconds() + 5)));
        props.setProperty("ApplicationName", "UniversalDatabaseGateway");
        if (spec.sslEnabled()) {
            String mode = (spec.sslMode() != null && !spec.sslMode().isBlank()) ? spec.sslMode() : "require";
            props.setProperty("sslmode", mode);
            props.setProperty("ssl", "true");
        } else {
            props.setProperty("sslmode", "disable");
        }
        return props;
    }
}
