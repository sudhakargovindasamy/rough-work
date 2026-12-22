package com.universaldatabasegateway;

import com.universaldatabasegateway.database.connector.*;
import com.universaldatabasegateway.database.factory.DatabaseConnectorFactory;
import com.universaldatabasegateway.database.factory.DatabaseDriverRegistry;
import com.universaldatabasegateway.model.DatabaseType;
import com.universaldatabasegateway.model.OracleConnectionMode;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Properties;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class DatabaseConnectorFactoryTest {

    private final List<DatabaseConnector> allConnectors = List.of(
            new PostgreSQLConnector(),
            new MySQLConnector(),
            new OracleConnector(),
            new SQLServerConnector(),
            new MariaDBConnector()
    );

    private final DatabaseConnectorFactory factory = new DatabaseConnectorFactory(allConnectors);
    private final DatabaseDriverRegistry registry = new DatabaseDriverRegistry(allConnectors);

    private DatabaseConnectionSpec spec(DatabaseType type, String dbName, OracleConnectionMode mode, boolean ssl) {
        return new DatabaseConnectionSpec(
                UUID.randomUUID(), type, "db.example.com", type.getDefaultPort(), dbName,
                mode, "alice", "s3cr3t!", ssl, null, false, 5000, 30, 5, true
        );
    }

    @Test
    void registersAllFiveSupportedDatabasesAndDrivers() {
        assertEquals(5, factory.getSupportedTypes().size());
        for (DatabaseType type : DatabaseType.values()) {
            assertNotNull(factory.getConnector(type));
            assertTrue(registry.isDriverAvailable(type), "JDBC driver missing on classpath for " + type);
        }
    }

    @Test
    void passwordIsMaskedInSpecToString() {
        DatabaseConnectionSpec s = spec(DatabaseType.POSTGRESQL, "appdb", null, true);
        assertFalse(s.toString().contains("s3cr3t!"));
        assertTrue(s.toString().contains("***"));
    }

    @Test
    void postgresUrlAndSslProps() {
        DatabaseConnector c = factory.getConnector(DatabaseType.POSTGRESQL);
        DatabaseConnectionSpec s = spec(DatabaseType.POSTGRESQL, "analytics", null, true);
        assertEquals("jdbc:postgresql://db.example.com:5432/analytics", c.buildJdbcUrl(s));
        Properties p = c.buildDriverProperties(s);
        assertEquals("require", p.getProperty("sslmode"));
        assertEquals("\"users\"", c.quoteIdentifier("users"));
    }

    @Test
    void mysqlDisablesMultiQueriesAndLocalInfile() {
        DatabaseConnector c = factory.getConnector(DatabaseType.MYSQL);
        DatabaseConnectionSpec s = spec(DatabaseType.MYSQL, "shop", null, true);
        assertEquals("jdbc:mysql://db.example.com:3306/shop", c.buildJdbcUrl(s));
        Properties p = c.buildDriverProperties(s);
        assertEquals("false", p.getProperty("allowMultiQueries"));
        assertEquals("false", p.getProperty("allowLoadLocalInfile"));
        assertEquals("`orders`", c.quoteIdentifier("orders"));
    }

    @Test
    void oracleSupportsServiceNameAndSid() {
        DatabaseConnector c = factory.getConnector(DatabaseType.ORACLE);
        DatabaseConnectionSpec svc = spec(DatabaseType.ORACLE, "ORCLPDB1", OracleConnectionMode.SERVICE_NAME, false);
        DatabaseConnectionSpec sid = spec(DatabaseType.ORACLE, "ORCL", OracleConnectionMode.SID, false);
        assertEquals("jdbc:oracle:thin:@//db.example.com:1521/ORCLPDB1", c.buildJdbcUrl(svc));
        assertEquals("jdbc:oracle:thin:@db.example.com:1521:ORCL", c.buildJdbcUrl(sid));
        assertEquals("SELECT 1 FROM DUAL", c.getValidationQuery());
        assertTrue(c.buildPaginatedSelectSql("\"EMP\"", null, null, 10, 25).contains("FETCH NEXT 25 ROWS ONLY"));
    }

    @Test
    void sqlServerUrlQuotesAndPagination() {
        DatabaseConnector c = factory.getConnector(DatabaseType.SQL_SERVER);
        DatabaseConnectionSpec s = spec(DatabaseType.SQL_SERVER, "AdventureWorks", null, true);
        assertEquals("jdbc:sqlserver://db.example.com:1433;databaseName=AdventureWorks", c.buildJdbcUrl(s));
        assertEquals("true", c.buildDriverProperties(s).getProperty("encrypt"));
        assertEquals("[Customer]", c.quoteIdentifier("Customer"));
        assertTrue(c.buildPaginatedSelectSql("[dbo].[Customer]", null, null, 0, 50).contains("ORDER BY (SELECT NULL)"));
    }

    @Test
    void mariadbUrlAndHardenedProps() {
        DatabaseConnector c = factory.getConnector(DatabaseType.MARIADB);
        DatabaseConnectionSpec s = spec(DatabaseType.MARIADB, "billing", null, true);
        assertEquals("jdbc:mariadb://db.example.com:3306/billing", c.buildJdbcUrl(s));
        assertEquals("false", c.buildDriverProperties(s).getProperty("allowMultiQueries"));
    }
}
