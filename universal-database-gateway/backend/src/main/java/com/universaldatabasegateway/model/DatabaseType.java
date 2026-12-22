package com.universaldatabasegateway.model;

import java.util.List;

public enum DatabaseType {
    POSTGRESQL("PostgreSQL", "org.postgresql.Driver", 5432, "postgresql",
            List.of("disable", "allow", "prefer", "require", "verify-ca", "verify-full"), false),
    MYSQL("MySQL", "com.mysql.cj.jdbc.Driver", 3306, "mysql",
            List.of("DISABLED", "PREFERRED", "REQUIRED", "VERIFY_CA", "VERIFY_IDENTITY"), false),
    ORACLE("Oracle Database", "oracle.jdbc.OracleDriver", 1521, "oracle",
            List.of("REQUIRED", "OPTIONAL"), false),
    SQL_SERVER("Microsoft SQL Server", "com.microsoft.sqlserver.jdbc.SQLServerDriver", 1433, "sqlserver",
            List.of("true", "false"), false),
    MARIADB("MariaDB", "org.mariadb.jdbc.Driver", 3306, "mariadb",
            List.of("disable", "trust", "verify-ca", "verify-full"), false),
    COCKROACHDB("CockroachDB", "org.postgresql.Driver", 26257, "postgresql",
            List.of("require", "verify-full", "disable"), false),
    CLICKHOUSE("ClickHouse", "com.clickhouse.jdbc.ClickHouseDriver", 8123, "sql",
            List.of("true", "false"), false),
    DB2("IBM Db2", "com.ibm.db2.jcc.DB2Driver", 50000, "sql",
            List.of("true", "false"), false),
    REDSHIFT("Amazon Redshift", "com.amazon.redshift.jdbc.Driver", 5439, "postgresql",
            List.of("require", "verify-full", "verify-ca", "disable"), false),
    SQLITE("SQLite", "org.sqlite.JDBC", 0, "sql",
            List.of(), true),
    DUCKDB("DuckDB", "org.duckdb.DuckDBDriver", 0, "sql",
            List.of(), true);

    private final String displayName;
    private final String driverClassName;
    private final int defaultPort;
    private final String monacoLanguage;
    private final List<String> supportedSslModes;
    private final boolean embedded;

    DatabaseType(String displayName, String driverClassName, int defaultPort,
                 String monacoLanguage, List<String> supportedSslModes, boolean embedded) {
        this.displayName = displayName;
        this.driverClassName = driverClassName;
        this.defaultPort = defaultPort;
        this.monacoLanguage = monacoLanguage;
        this.supportedSslModes = supportedSslModes;
        this.embedded = embedded;
    }

    public String getDisplayName() { return displayName; }
    public String getDriverClassName() { return driverClassName; }
    public int getDefaultPort() { return defaultPort; }
    public String getMonacoLanguage() { return monacoLanguage; }
    public List<String> getSupportedSslModes() { return supportedSslModes; }
    public boolean isEmbedded() { return embedded; }
}
