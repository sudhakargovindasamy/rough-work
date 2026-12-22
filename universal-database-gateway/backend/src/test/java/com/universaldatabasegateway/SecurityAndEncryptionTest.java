package com.universaldatabasegateway;

import com.universaldatabasegateway.config.GatewaySecurityProperties;
import com.universaldatabasegateway.database.metadata.SqlQueryExecutionService;
import com.universaldatabasegateway.database.metadata.SqlSecurityGuard;
import com.universaldatabasegateway.dto.QueryDtos.QueryResultDto;
import com.universaldatabasegateway.encryption.CredentialEncryptionService;
import com.universaldatabasegateway.exception.DatabaseErrorSanitizer;
import com.universaldatabasegateway.exception.SecurityPolicyException;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

import java.net.ConnectException;
import java.net.UnknownHostException;
import java.sql.SQLInvalidAuthorizationSpecException;
import java.util.Base64;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class SecurityAndEncryptionTest {

    private CredentialEncryptionService encryptionService() {
        byte[] key = new byte[32];
        for (int i = 0; i < key.length; i++) key[i] = (byte) (i + 1);
        var props = new GatewaySecurityProperties(
                new GatewaySecurityProperties.Jwt("x", "iss", 60),
                new GatewaySecurityProperties.Cors(List.of()),
                new GatewaySecurityProperties.Encryption(Base64.getEncoder().encodeToString(key), "v1"),
                new GatewaySecurityProperties.Bootstrap(false, "", "", "", "", ""),
                new GatewaySecurityProperties.RateLimit(false, 10, 10, 10),
                new GatewaySecurityProperties.NetworkPolicy(false, false, true, "", "", "5432")
        );
        return new CredentialEncryptionService(props, new MockEnvironment());
    }

    @Test
    void aesGcmEncryptDecryptRoundTripWithUniqueIv() {
        var enc = encryptionService();
        String c1 = enc.encrypt("SuperSecret#2026");
        String c2 = enc.encrypt("SuperSecret#2026");
        assertNotEquals(c1, c2, "Each encryption must use a unique random IV");
        assertTrue(c1.startsWith("v1:"));
        assertEquals("SuperSecret#2026", enc.decrypt(c1));
        assertEquals("SuperSecret#2026", enc.decrypt(c2));
    }

    @Test
    void sqlGuardAllowsSelectAndBlocksMultiStatementAndDdl() {
        SqlSecurityGuard guard = new SqlSecurityGuard();
        var sel = guard.analyze("SELECT * FROM users WHERE note = 'a;b' -- ; DROP TABLE x", false, false);
        assertFalse(sel.mutating());
        assertEquals("SELECT", sel.statementType());

        assertThrows(SecurityPolicyException.class, () -> guard.analyze("SELECT 1; DROP TABLE users", false, false));
        assertThrows(SecurityPolicyException.class, () -> guard.analyze("DROP TABLE users", true, true));
        assertThrows(SecurityPolicyException.class, () -> guard.analyze("DELETE FROM users WHERE id = 1", false, false));
        assertThrows(SecurityPolicyException.class, () -> guard.analyze("DELETE FROM users WHERE id = 1", true, false));
        assertTrue(guard.analyze("DELETE FROM users WHERE id = 1", true, true).mutating());
        assertThrows(SecurityPolicyException.class,
                () -> guard.analyze("WITH x AS (DELETE FROM t RETURNING *) SELECT * FROM x", false, false));
        assertThrows(SecurityPolicyException.class,
                () -> guard.analyze("SELECT * INTO OUTFILE '/tmp/x' FROM users", true, true));
    }

    @Test
    void errorSanitizerHidesPasswordsAndJdbcUrls() {
        String safe = DatabaseErrorSanitizer.sanitizeMessage(
                "Failed jdbc:postgresql://secret-host:5432/db?password=MyPassword123");
        assertFalse(safe.contains("MyPassword123"));
        assertFalse(safe.contains("secret-host"));

        assertEquals("INVALID_HOST",
                DatabaseErrorSanitizer.translate(new UnknownHostException("bad.host"), "connect").getErrorCode());
        assertEquals("INVALID_CREDENTIALS",
                DatabaseErrorSanitizer.translate(new SQLInvalidAuthorizationSpecException("bad"), "connect").getErrorCode());
        assertEquals("SERVER_UNAVAILABLE",
                DatabaseErrorSanitizer.translate(new ConnectException("Connection refused"), "connect").getErrorCode());
    }

    @Test
    void csvExportProtectsAgainstFormulaInjection() {
        var result = new QueryResultDto("SELECT", List.of("name", "formula"), List.of("VARCHAR", "VARCHAR"),
                List.of(List.of("Alice, Bob", "=SUM(A1:A2)")), 1, 0, false, 5, "OK");
        String csv = SqlQueryExecutionService.toCsv(result);
        assertTrue(csv.contains("\"Alice, Bob\""));
        assertTrue(csv.contains("'=SUM(A1:A2)"));
    }
}
