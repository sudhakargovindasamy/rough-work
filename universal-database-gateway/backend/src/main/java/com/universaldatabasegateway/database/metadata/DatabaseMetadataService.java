package com.universaldatabasegateway.database.metadata;

import com.universaldatabasegateway.config.GatewayDatabaseProperties;
import com.universaldatabasegateway.database.connector.DatabaseConnector;
import com.universaldatabasegateway.database.factory.DatabaseConnectorFactory;
import com.universaldatabasegateway.database.pool.DatabasePoolManager;
import com.universaldatabasegateway.dto.ExplorerDtos.*;
import com.universaldatabasegateway.exception.DatabaseErrorSanitizer;
import com.universaldatabasegateway.exception.GatewayException;
import com.universaldatabasegateway.model.DatabaseConnection;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.sql.*;
import java.util.*;

@Service
public class DatabaseMetadataService {

    private final DatabasePoolManager poolManager;
    private final DatabaseConnectorFactory connectorFactory;
    private final GatewayDatabaseProperties.Query queryProps;

    public DatabaseMetadataService(DatabasePoolManager poolManager,
                                   DatabaseConnectorFactory connectorFactory,
                                   GatewayDatabaseProperties dbProperties) {
        this.poolManager = poolManager;
        this.connectorFactory = connectorFactory;
        this.queryProps = dbProperties.query();
    }

    public List<String> listCatalogs(DatabaseConnection connEntity) {
        try (Connection conn = poolManager.borrowConnection(connEntity.getId());
             ResultSet rs = conn.getMetaData().getCatalogs()) {
            List<String> catalogs = new ArrayList<>();
            while (rs.next()) {
                String cat = rs.getString("TABLE_CAT");
                if (cat != null && !cat.isBlank()) {
                    catalogs.add(cat);
                }
            }
            if (catalogs.isEmpty() && connEntity.getDatabaseName() != null) {
                catalogs.add(connEntity.getDatabaseName());
            }
            return catalogs;
        } catch (Throwable ex) {
            throw DatabaseErrorSanitizer.translate(ex, "metadata");
        }
    }

    public List<String> listSchemas(DatabaseConnection connEntity, String catalog) {
        try (Connection conn = poolManager.borrowConnection(connEntity.getId());
             ResultSet rs = conn.getMetaData().getSchemas(blankToNull(catalog), null)) {
            List<String> schemas = new ArrayList<>();
            while (rs.next()) {
                String sch = rs.getString("TABLE_SCHEM");
                if (sch != null && !sch.isBlank()) {
                    schemas.add(sch);
                }
            }
            return schemas;
        } catch (Throwable ex) {
            throw DatabaseErrorSanitizer.translate(ex, "metadata");
        }
    }

    public List<TableSummaryDto> listTables(DatabaseConnection connEntity, String catalog, String schema) {
        try (Connection conn = poolManager.borrowConnection(connEntity.getId())) {
            DatabaseMetaData md = conn.getMetaData();
            String[] types = {"TABLE", "VIEW"};
            List<TableSummaryDto> tables = new ArrayList<>();
            try (ResultSet rs = md.getTables(blankToNull(catalog), blankToNull(schema), "%", types)) {
                while (rs.next()) {
                    tables.add(new TableSummaryDto(
                            rs.getString("TABLE_CAT"),
                            rs.getString("TABLE_SCHEM"),
                            rs.getString("TABLE_NAME"),
                            rs.getString("TABLE_TYPE"),
                            rs.getString("REMARKS")
                    ));
                }
            }
            return tables;
        } catch (Throwable ex) {
            throw DatabaseErrorSanitizer.translate(ex, "metadata");
        }
    }

    public TableMetadataDto getTableDetails(DatabaseConnection connEntity,
                                            String catalog,
                                            String schema,
                                            String tableName) {
        try (Connection conn = poolManager.borrowConnection(connEntity.getId())) {
            DatabaseMetaData md = conn.getMetaData();
            String cat = blankToNull(catalog);
            String sch = blankToNull(schema);

            Set<String> primaryKeys = new LinkedHashSet<>();
            try (ResultSet pkRs = md.getPrimaryKeys(cat, sch, tableName)) {
                while (pkRs.next()) {
                    primaryKeys.add(pkRs.getString("COLUMN_NAME"));
                }
            }

            List<ForeignKeyDto> foreignKeys = new ArrayList<>();
            try (ResultSet fkRs = md.getImportedKeys(cat, sch, tableName)) {
                while (fkRs.next()) {
                    foreignKeys.add(new ForeignKeyDto(
                            fkRs.getString("FK_NAME"),
                            fkRs.getString("FKCOLUMN_NAME"),
                            fkRs.getString("PKTABLE_SCHEM"),
                            fkRs.getString("PKTABLE_NAME"),
                            fkRs.getString("PKCOLUMN_NAME")
                    ));
                }
            } catch (SQLException ignored) {
                // Some drivers/views do not expose foreign keys
            }

            List<IndexDto> indexes = new ArrayList<>();
            try (ResultSet idxRs = md.getIndexInfo(cat, sch, tableName, false, true)) {
                while (idxRs.next()) {
                    String idxName = idxRs.getString("INDEX_NAME");
                    String colName = idxRs.getString("COLUMN_NAME");
                    if (idxName != null && colName != null) {
                        indexes.add(new IndexDto(
                                idxName,
                                colName,
                                !idxRs.getBoolean("NON_UNIQUE"),
                                idxRs.getShort("ORDINAL_POSITION")
                        ));
                    }
                }
            } catch (SQLException ignored) {
                // Views or restricted users may not expose index metadata
            }

            List<ColumnMetadataDto> columns = new ArrayList<>();
            try (ResultSet colRs = md.getColumns(cat, sch, tableName, "%")) {
                while (colRs.next()) {
                    String name = colRs.getString("COLUMN_NAME");
                    columns.add(new ColumnMetadataDto(
                            name,
                            colRs.getString("TYPE_NAME"),
                            colRs.getInt("COLUMN_SIZE"),
                            colRs.getInt("DECIMAL_DIGITS"),
                            colRs.getInt("NULLABLE") == DatabaseMetaData.columnNullable,
                            primaryKeys.contains(name),
                            colRs.getString("COLUMN_DEF"),
                            colRs.getString("REMARKS")
                    ));
                }
            }

            return new TableMetadataDto(cat, sch, tableName, columns,
                    new ArrayList<>(primaryKeys), foreignKeys, indexes);
        } catch (Throwable ex) {
            throw DatabaseErrorSanitizer.translate(ex, "metadata");
        }
    }

    public TableDataPageDto getTableData(DatabaseConnection connEntity,
                                         String catalog,
                                         String schema,
                                         String tableName,
                                         int page,
                                         int size,
                                         String sortBy,
                                         String sortDir,
                                         String search) {
        int safePage = Math.max(0, page);
        int safeSize = Math.max(1, Math.min(queryProps.maxPageSize(),
                size > 0 ? size : queryProps.defaultPageSize()));
        int offset = safePage * safeSize;

        DatabaseConnector connector = connectorFactory.getConnector(connEntity.getDbType());

        try (Connection conn = poolManager.borrowConnection(connEntity.getId())) {
            DatabaseMetaData md = conn.getMetaData();
            String cat = blankToNull(catalog);
            String sch = blankToNull(schema);

            // Validate table & columns strictly against real JDBC metadata (prevents SQL injection!)
            Map<String, String> columnTypes = new LinkedHashMap<>();
            List<String> searchableCols = new ArrayList<>();
            try (ResultSet colRs = md.getColumns(cat, sch, tableName, "%")) {
                while (colRs.next()) {
                    String cName = colRs.getString("COLUMN_NAME");
                    String cType = colRs.getString("TYPE_NAME");
                    int sqlType = colRs.getInt("DATA_TYPE");
                    columnTypes.put(cName, cType);
                    if (sqlType == Types.VARCHAR || sqlType == Types.CHAR || sqlType == Types.LONGVARCHAR
                            || sqlType == Types.NVARCHAR || sqlType == Types.NCHAR || sqlType == Types.CLOB) {
                        searchableCols.add(cName);
                    }
                }
            }
            if (columnTypes.isEmpty()) {
                throw new GatewayException("TABLE_NOT_FOUND",
                        "Table or view '" + tableName + "' was not found or has no accessible columns.",
                        HttpStatus.NOT_FOUND);
            }

            String qualifiedTable = (sch != null && !sch.isBlank())
                    ? connector.quoteIdentifier(sch) + "." + connector.quoteIdentifier(tableName)
                    : connector.quoteIdentifier(tableName);

            String orderBy = null;
            if (sortBy != null && !sortBy.isBlank()) {
                if (!columnTypes.containsKey(sortBy)) {
                    throw new GatewayException("INVALID_SORT_COLUMN",
                            "Sort column '" + sortBy + "' does not exist on table '" + tableName + "'.",
                            HttpStatus.BAD_REQUEST);
                }
                String dir = "DESC".equalsIgnoreCase(sortDir) ? "DESC" : "ASC";
                orderBy = connector.quoteIdentifier(sortBy) + " " + dir;
            }

            String whereClause = null;
            List<String> bindParams = new ArrayList<>();
            if (search != null && !search.isBlank() && !searchableCols.isEmpty()) {
                String pattern = "%" + search.trim().toLowerCase(Locale.ROOT) + "%";
                List<String> predicates = new ArrayList<>();
                for (String col : searchableCols) {
                    predicates.add("LOWER(" + connector.quoteIdentifier(col) + ") LIKE ?");
                    bindParams.add(pattern);
                }
                whereClause = String.join(" OR ", predicates);
            }

            long totalRows = -1;
            String countSql = connector.buildCountSql(qualifiedTable, whereClause);
            try (PreparedStatement countPs = conn.prepareStatement(countSql)) {
                countPs.setQueryTimeout(Math.min(15, connEntity.getQueryTimeoutSeconds()));
                for (int i = 0; i < bindParams.size(); i++) {
                    countPs.setString(i + 1, bindParams.get(i));
                }
                try (ResultSet crs = countPs.executeQuery()) {
                    if (crs.next()) {
                        totalRows = crs.getLong(1);
                    }
                }
            } catch (SQLException ignored) {
                // Count may be restricted or slow on some views; still return page data
            }

            String dataSql = connector.buildPaginatedSelectSql(qualifiedTable, orderBy, whereClause, offset, safeSize);
            List<String> columns = new ArrayList<>(columnTypes.keySet());
            List<String> typesList = new ArrayList<>(columnTypes.values());
            List<List<Object>> rows = new ArrayList<>();

            long start = System.currentTimeMillis();
            try (PreparedStatement ps = conn.prepareStatement(dataSql)) {
                ps.setQueryTimeout(connEntity.getQueryTimeoutSeconds());
                ps.setMaxRows(safeSize);
                for (int i = 0; i < bindParams.size(); i++) {
                    ps.setString(i + 1, bindParams.get(i));
                }
                try (ResultSet rs = ps.executeQuery()) {
                    ResultSetMetaData rmd = rs.getMetaData();
                    int colCount = rmd.getColumnCount();
                    columns.clear();
                    typesList.clear();
                    for (int i = 1; i <= colCount; i++) {
                        columns.add(rmd.getColumnLabel(i));
                        typesList.add(rmd.getColumnTypeName(i));
                    }
                    while (rs.next()) {
                        List<Object> row = new ArrayList<>(colCount);
                        for (int i = 1; i <= colCount; i++) {
                            row.add(formatCellValue(rs.getObject(i)));
                        }
                        rows.add(row);
                    }
                }
            }
            long elapsed = System.currentTimeMillis() - start;

            return new TableDataPageDto(tableName, columns, typesList, rows, safePage, safeSize, totalRows, elapsed);
        } catch (GatewayException ex) {
            throw ex;
        } catch (Throwable ex) {
            throw DatabaseErrorSanitizer.translate(ex, "query");
        }
    }

    public static Object formatCellValue(Object value) {
        if (value == null) return null;
        if (value instanceof byte[] bytes) {
            return "<binary " + bytes.length + " bytes>";
        }
        if (value instanceof Clob || value instanceof Blob) {
            return "<LOB>";
        }
        if (value instanceof Number || value instanceof Boolean || value instanceof String) {
            return value;
        }
        return value.toString();
    }

    private String blankToNull(String s) {
        return (s == null || s.isBlank()) ? null : s.trim();
    }
}
