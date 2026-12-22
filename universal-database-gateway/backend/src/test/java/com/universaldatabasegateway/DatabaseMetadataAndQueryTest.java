package com.universaldatabasegateway;

import com.universaldatabasegateway.config.GatewayDatabaseProperties;
import com.universaldatabasegateway.database.connector.PostgreSQLConnector;
import com.universaldatabasegateway.database.factory.DatabaseConnectorFactory;
import com.universaldatabasegateway.database.metadata.DatabaseMetadataService;
import com.universaldatabasegateway.database.metadata.SqlQueryExecutionService;
import com.universaldatabasegateway.database.metadata.SqlSecurityGuard;
import com.universaldatabasegateway.database.pool.DatabasePoolManager;
import com.universaldatabasegateway.dto.QueryDtos.ExecuteQueryRequest;
import com.universaldatabasegateway.exception.SecurityPolicyException;
import com.universaldatabasegateway.model.DatabaseConnection;
import com.universaldatabasegateway.model.DatabaseType;
import com.universaldatabasegateway.repository.QueryHistoryRepository;
import com.universaldatabasegateway.audit.AuditService;
import com.universaldatabasegateway.security.AuthenticatedUser;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.Statement;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Verifies real JDBC metadata retrieval, server-side table pagination, sorting, search,
 * SQL query execution, truncation limits, and read-only guard against a live embedded SQL engine (H2 PG-mode).
 */
class DatabaseMetadataAndQueryTest {

    @Test
    void exploresMetadataPaginatesDataAndEnforcesReadOnlyQueries() throws Exception {
        String dbName = "explorer_test_" + UUID.randomUUID().toString().replace("-", "");
        String jdbcUrl = "jdbc:h2:mem:" + dbName + ";MODE=PostgreSQL;DB_CLOSE_DELAY=-1";

        try (Connection setupConn = DriverManager.getConnection(jdbcUrl, "sa", "");
             Statement st = setupConn.createStatement()) {
            st.execute("CREATE TABLE customers (id INT PRIMARY KEY, full_name VARCHAR(100), email VARCHAR(120))");
            st.execute("CREATE VIEW customer_emails AS SELECT id, email FROM customers");
            for (int i = 1; i <= 15; i++) {
                st.execute("INSERT INTO customers VALUES (" + i + ", 'Customer " + i + "', 'user" + i + "@example.com')");
            }
        }

        UUID connId = UUID.randomUUID();
        DatabaseConnection entity = new DatabaseConnection();
        entity.setId(connId);
        entity.setTenantId(UUID.randomUUID());
        entity.setDbType(DatabaseType.POSTGRESQL);
        entity.setDatabaseName(dbName);
        entity.setReadOnly(true);
        entity.setQueryTimeoutSeconds(15);

        DatabasePoolManager poolManager = Mockito.mock(DatabasePoolManager.class);
        Mockito.when(poolManager.borrowConnection(connId))
                .thenAnswer(inv -> DriverManager.getConnection(jdbcUrl, "sa", ""));

        var dbProps = new GatewayDatabaseProperties(
                new GatewayDatabaseProperties.Pool(5, 20, 300000, 1200000, 100),
                new GatewayDatabaseProperties.Query(30, 120, 10, 100, 5, 50, false)
        );
        var factory = new DatabaseConnectorFactory(List.of(new PostgreSQLConnector()));
        var metadataService = new DatabaseMetadataService(poolManager, factory, dbProps);

        // Tables & Views
        var tables = metadataService.listTables(entity, null, "PUBLIC");
        assertTrue(tables.stream().anyMatch(t -> t.name().equalsIgnoreCase("CUSTOMERS")));
        assertTrue(tables.stream().anyMatch(t -> t.name().equalsIgnoreCase("CUSTOMER_EMAILS")));

        // Columns & Primary Keys
        var details = metadataService.getTableDetails(entity, null, "PUBLIC", "CUSTOMERS");
        assertEquals(3, details.columns().size());
        assertTrue(details.primaryKeys().stream().anyMatch(pk -> pk.equalsIgnoreCase("ID")));

        // Server-side pagination + sorting + search
        var page1 = metadataService.getTableData(entity, null, "PUBLIC", "CUSTOMERS", 0, 5, "ID", "DESC", null);
        assertEquals(5, page1.rows().size());
        assertEquals(15L, page1.totalRows());
        assertEquals(15, page1.rows().get(0).get(0));

        var searched = metadataService.getTableData(entity, null, "PUBLIC", "CUSTOMERS", 0, 10, null, "ASC", "user12@");
        assertEquals(1, searched.rows().size());
        assertEquals("Customer 12", searched.rows().get(0).get(1));

        // SQL Query Engine + row truncation + read-only guard
        var queryService = new SqlQueryExecutionService(
                poolManager,
                new SqlSecurityGuard(),
                Mockito.mock(QueryHistoryRepository.class),
                Mockito.mock(AuditService.class),
                dbProps
        );
        var actor = new AuthenticatedUser(UUID.randomUUID(), entity.getTenantId(), "Acme",
                "alice", "alice@acme.test", "Alice", Set.of("ROLE_USER"), "jti-1");

        var res = queryService.execute(entity, actor, new ExecuteQueryRequest("SELECT * FROM customers ORDER BY id", 4, 15, false), false);
        assertEquals(4, res.rowCount());
        assertTrue(res.truncated());

        assertThrows(SecurityPolicyException.class, () ->
                queryService.execute(entity, actor, new ExecuteQueryRequest("DELETE FROM customers", 10, 15, true), true));
    }
}
