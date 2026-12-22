package com.universaldatabasegateway.database.connector;

import com.universaldatabasegateway.model.DatabaseType;
import com.universaldatabasegateway.model.OracleConnectionMode;

import java.util.UUID;

/**
 * Runtime connection specification containing decrypted credentials.
 * Overrides toString() to prevent accidental password leakage in logs.
 */
public record DatabaseConnectionSpec(
        UUID connectionId,
        DatabaseType dbType,
        String host,
        int port,
        String databaseName,
        OracleConnectionMode oracleConnectionMode,
        String username,
        String password,
        boolean sslEnabled,
        String sslMode,
        boolean sslTrustServerCert,
        int connectionTimeoutMs,
        int queryTimeoutSeconds,
        int maxPoolSize,
        boolean readOnly
) {
    @Override
    public String toString() {
        return "DatabaseConnectionSpec{" +
                "connectionId=" + connectionId +
                ", dbType=" + dbType +
                ", host='" + host + '\'' +
                ", port=" + port +
                ", databaseName='" + databaseName + '\'' +
                ", oracleConnectionMode=" + oracleConnectionMode +
                ", username='" + username + '\'' +
                ", password='***'" +
                ", sslEnabled=" + sslEnabled +
                ", sslMode='" + sslMode + '\'' +
                ", readOnly=" + readOnly +
                '}';
    }
}
