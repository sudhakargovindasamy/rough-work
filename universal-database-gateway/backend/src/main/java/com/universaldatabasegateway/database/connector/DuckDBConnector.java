package com.universaldatabasegateway.database.connector;

import com.universaldatabasegateway.model.DatabaseType;
import org.springframework.stereotype.Component;

import java.util.Properties;

@Component
public class DuckDBConnector extends AbstractJdbcConnector {

    @Override
    public DatabaseType getDatabaseType() {
        return DatabaseType.DUCKDB;
    }

    @Override
    public String buildJdbcUrl(DatabaseConnectionSpec spec) {
        String dbPath = SQLiteConnector.validateEmbeddedPath(spec.databaseName());
        return "jdbc:duckdb:" + (":memory:".equalsIgnoreCase(dbPath) ? "" : dbPath);
    }

    @Override
    public Properties buildDriverProperties(DatabaseConnectionSpec spec) {
        Properties props = new Properties();
        if (spec.readOnly() && !":memory:".equalsIgnoreCase(spec.databaseName().trim())) {
            props.setProperty("duckdb.read_only", "true");
        }
        return props;
    }
}
