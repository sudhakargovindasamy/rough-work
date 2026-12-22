package com.universaldatabasegateway.database.connector;

import com.universaldatabasegateway.model.DatabaseType;
import org.springframework.stereotype.Component;

import java.util.Properties;

@Component
public class SQLServerConnector extends AbstractJdbcConnector {

    @Override
    public DatabaseType getDatabaseType() {
        return DatabaseType.SQL_SERVER;
    }

    @Override
    public String buildJdbcUrl(DatabaseConnectionSpec spec) {
        return "jdbc:sqlserver://" + sanitizeDbHost(spec) + ":" + validatePort(spec)
                + ";databaseName=" + spec.databaseName().trim();
    }

    @Override
    public Properties buildDriverProperties(DatabaseConnectionSpec spec) {
        Properties props = super.buildDriverProperties(spec);
        int loginSec = Math.max(1, (int) Math.ceil(validateTimeoutMs(spec) / 1000.0));
        props.setProperty("loginTimeout", String.valueOf(loginSec));
        props.setProperty("socketTimeout", String.valueOf(Math.max(5000, (spec.queryTimeoutSeconds() + 5) * 1000)));
        props.setProperty("applicationName", "UniversalDatabaseGateway");
        props.setProperty("encrypt", spec.sslEnabled() ? "true" : "false");
        props.setProperty("trustServerCertificate", spec.sslTrustServerCert() ? "true" : "false");
        return props;
    }

    @Override
    public String quoteIdentifier(String identifier) {
        if (identifier == null || identifier.isBlank()) {
            throw new IllegalArgumentException("SQL identifier cannot be empty.");
        }
        return "[" + identifier.replace("]", "]]") + "]";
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
        } else {
            sql.append(" ORDER BY (SELECT NULL)");
        }
        sql.append(" OFFSET ").append(offset).append(" ROWS FETCH NEXT ").append(limit).append(" ROWS ONLY");
        return sql.toString();
    }
}
