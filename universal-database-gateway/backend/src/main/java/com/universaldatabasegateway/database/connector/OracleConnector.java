package com.universaldatabasegateway.database.connector;

import com.universaldatabasegateway.model.DatabaseType;
import com.universaldatabasegateway.model.OracleConnectionMode;
import org.springframework.stereotype.Component;

import java.util.Properties;

@Component
public class OracleConnector extends AbstractJdbcConnector {

    @Override
    public DatabaseType getDatabaseType() {
        return DatabaseType.ORACLE;
    }

    @Override
    public String getValidationQuery() {
        return "SELECT 1 FROM DUAL";
    }

    @Override
    public String buildJdbcUrl(DatabaseConnectionSpec spec) {
        OracleConnectionMode mode = spec.oracleConnectionMode() != null
                ? spec.oracleConnectionMode()
                : OracleConnectionMode.SERVICE_NAME;
        String host = sanitizeDbHost(spec);
        int port = validatePort(spec);
        String db = spec.databaseName().trim();

        String prefix = spec.sslEnabled() ? "jdbc:oracle:thin:@tcps://" : "jdbc:oracle:thin:@";
        if (spec.sslEnabled()) {
            return prefix + host + ":" + port + "/" + db;
        }
        if (mode == OracleConnectionMode.SID) {
            return "jdbc:oracle:thin:@" + host + ":" + port + ":" + db;
        }
        return "jdbc:oracle:thin:@//" + host + ":" + port + "/" + db;
    }

    @Override
    public Properties buildDriverProperties(DatabaseConnectionSpec spec) {
        Properties props = super.buildDriverProperties(spec);
        int timeoutMs = validateTimeoutMs(spec);
        props.setProperty("oracle.net.CONNECT_TIMEOUT", String.valueOf(timeoutMs));
        props.setProperty("oracle.jdbc.ReadTimeout", String.valueOf(Math.max(5000, (spec.queryTimeoutSeconds() + 5) * 1000)));
        props.setProperty("v$session.program", "UniversalDatabaseGateway");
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
        } else {
            sql.append(" ORDER BY 1");
        }
        sql.append(" OFFSET ").append(offset).append(" ROWS FETCH NEXT ").append(limit).append(" ROWS ONLY");
        return sql.toString();
    }
}
