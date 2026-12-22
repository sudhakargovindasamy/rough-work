package com.universaldatabasegateway.database.connector;

import com.universaldatabasegateway.model.DatabaseType;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.Properties;

/**
 * Common abstraction for all supported database engines.
 * Adding a new database only requires implementing this interface and registering it as a Spring bean.
 */
public interface DatabaseConnector {

    DatabaseType getDatabaseType();

    String getDriverClassName();

    String buildJdbcUrl(DatabaseConnectionSpec spec);

    Properties buildDriverProperties(DatabaseConnectionSpec spec);

    String getValidationQuery();

    Connection openDirectConnection(DatabaseConnectionSpec spec) throws SQLException;

    TestConnectionResult testConnection(DatabaseConnectionSpec spec);

    String quoteIdentifier(String identifier);

    String buildPaginatedSelectSql(String qualifiedTable,
                                   String orderByClause,
                                   String whereClause,
                                   int offset,
                                   int limit);

    String buildCountSql(String qualifiedTable, String whereClause);

    record TestConnectionResult(boolean success, String databaseProduct, String databaseVersion, long latencyMs, String message) {}
}
