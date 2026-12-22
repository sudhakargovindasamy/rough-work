package com.universaldatabasegateway.model;

import java.util.List;

public enum DatabaseType {
    POSTGRESQL("PostgreSQL", "org.postgresql.Driver", 5432, "postgresql",
            List.of("disable", "allow", "prefer", "require", "verify-ca", "verify-full")),
    MYSQL("MySQL", "com.mysql.cj.jdbc.Driver", 3306, "mysql",
            List.of("DISABLED", "PREFERRED", "REQUIRED", "VERIFY_CA", "VERIFY_IDENTITY")),
    ORACLE("Oracle Database", "oracle.jdbc.OracleDriver", 1521, "oracle",
            List.of("REQUIRED", "OPTIONAL")),
    SQL_SERVER("Microsoft SQL Server", "com.microsoft.sqlserver.jdbc.SQLServerDriver", 1433, "sqlserver",
            List.of("true", "false")),
    MARIADB("MariaDB", "org.mariadb.jdbc.Driver", 3306, "mariadb",
            List.of("disable", "trust", "verify-ca", "verify-full"));

    private final String displayName;
    private final String driverClassName;
    private final int defaultPort;
    private final String monacoLanguage;
    private final List<String> supportedSslModes;

    DatabaseType(String displayName, String driverClassName, int defaultPort,
                 String monacoLanguage, List<String> supportedSslModes) {
        this.displayName = displayName;
        this.driverClassName = driverClassName;
        this.defaultPort = defaultPort;
        this.monacoLanguage = monacoLanguage;
        this.supportedSslModes = supportedSslModes;
    }

    public String getDisplayName() { return displayName; }
    public String getDriverClassName() { return driverClassName; }
    public int getDefaultPort() { return defaultPort; }
    public String getMonacoLanguage() { return monacoLanguage; }
    public List<String> getSupportedSslModes() { return supportedSslModes; }
}
