package com.universaldatabasegateway.database.connector;

import com.universaldatabasegateway.model.DatabaseType;
import org.springframework.stereotype.Component;

import java.util.Properties;

@Component
public class DB2Connector extends AbstractJdbcConnector {

    @Override
    public DatabaseType getDatabaseType() {
        return DatabaseType.DB2;
    }

    @Override
    public String getValidationQuery() {
        return "SELECT 1 FROM SYSIBM.SYSDUMMY1";
    }

    @Override
    public String buildJdbcUrl(DatabaseConnectionSpec spec) {
        return "jdbc:db2://" + sanitizeDbHost(spec) + ":" + validatePort(spec) + "/" + spec.databaseName().trim();
    }

    @Override
    public Properties buildDriverProperties(DatabaseConnectionSpec spec) {
        Properties props = super.buildDriverProperties(spec);
        int loginSec = Math.max(1, (int) Math.ceil(validateTimeoutMs(spec) / 1000.0));
        props.setProperty("loginTimeout", String.valueOf(loginSec));
        props.setProperty("commandTimeout", String.valueOf(Math.max(5, spec.queryTimeoutSeconds())));
        props.setProperty("sslConnection", spec.sslEnabled() ? "true" : "false");
        props.setProperty("clientApplName", "UniversalDatabaseGateway");
        return props;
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
        sql.append(" OFFSET ").append(offset).append(" ROWS FETCH NEXT ").append(limit).append(" ROWS ONLY");
        return sql.toString();
    }
}
