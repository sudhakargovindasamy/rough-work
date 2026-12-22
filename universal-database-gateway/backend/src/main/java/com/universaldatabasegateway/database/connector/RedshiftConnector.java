package com.universaldatabasegateway.database.connector;

import com.universaldatabasegateway.model.DatabaseType;
import org.springframework.stereotype.Component;

import java.util.Properties;

@Component
public class RedshiftConnector extends AbstractJdbcConnector {

    @Override
    public DatabaseType getDatabaseType() {
        return DatabaseType.REDSHIFT;
    }

    @Override
    public String buildJdbcUrl(DatabaseConnectionSpec spec) {
        return "jdbc:redshift://" + sanitizeDbHost(spec) + ":" + validatePort(spec) + "/" + spec.databaseName().trim();
    }

    @Override
    public Properties buildDriverProperties(DatabaseConnectionSpec spec) {
        Properties props = super.buildDriverProperties(spec);
        int loginSec = Math.max(1, (int) Math.ceil(validateTimeoutMs(spec) / 1000.0));
        props.setProperty("loginTimeout", String.valueOf(loginSec));
        props.setProperty("socketTimeout", String.valueOf(Math.max(5, spec.queryTimeoutSeconds() + 5)));
        props.setProperty("ApplicationName", "UniversalDatabaseGateway");
        if (spec.sslEnabled()) {
            String mode = (spec.sslMode() != null && !spec.sslMode().isBlank()) ? spec.sslMode() : "require";
            props.setProperty("sslmode", mode);
            props.setProperty("ssl", "true");
        } else {
            props.setProperty("ssl", "false");
        }
        return props;
    }
}
