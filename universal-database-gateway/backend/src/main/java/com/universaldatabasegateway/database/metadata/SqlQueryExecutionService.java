package com.universaldatabasegateway.database.metadata;

import com.universaldatabasegateway.audit.AuditService;
import com.universaldatabasegateway.config.GatewayDatabaseProperties;
import com.universaldatabasegateway.database.pool.DatabasePoolManager;
import com.universaldatabasegateway.dto.QueryDtos.*;
import com.universaldatabasegateway.exception.DatabaseConnectionException;
import com.universaldatabasegateway.exception.DatabaseErrorSanitizer;
import com.universaldatabasegateway.exception.SecurityPolicyException;
import com.universaldatabasegateway.model.AuditStatus;
import com.universaldatabasegateway.model.DatabaseConnection;
import com.universaldatabasegateway.model.QueryExecutionStatus;
import com.universaldatabasegateway.model.QueryHistory;
import com.universaldatabasegateway.repository.QueryHistoryRepository;
import com.universaldatabasegateway.security.AuthenticatedUser;
import org.springframework.stereotype.Service;

import java.sql.*;
import java.util.ArrayList;
import java.util.List;

@Service
public class SqlQueryExecutionService {

    private final DatabasePoolManager poolManager;
    private final SqlSecurityGuard sqlSecurityGuard;
    private final QueryHistoryRepository queryHistoryRepository;
    private final AuditService auditService;
    private final GatewayDatabaseProperties.Query queryProps;

    public SqlQueryExecutionService(DatabasePoolManager poolManager,
                                    SqlSecurityGuard sqlSecurityGuard,
                                    QueryHistoryRepository queryHistoryRepository,
                                    AuditService auditService,
                                    GatewayDatabaseProperties dbProperties) {
        this.poolManager = poolManager;
        this.sqlSecurityGuard = sqlSecurityGuard;
        this.queryHistoryRepository = queryHistoryRepository;
        this.auditService = auditService;
        this.queryProps = dbProperties.query();
    }

    public QueryResultDto execute(DatabaseConnection connEntity,
                                  AuthenticatedUser actor,
                                  ExecuteQueryRequest request,
                                  boolean userHasWritePermission) {
        boolean writeAllowed = !connEntity.isReadOnly() && userHasWritePermission;
        SqlSecurityGuard.SqlAnalysis analysis;
        try {
            analysis = sqlSecurityGuard.analyze(request.sql(), writeAllowed, request.confirmWrite());
        } catch (SecurityPolicyException ex) {
            saveHistory(connEntity, actor, request.sql(), "BLOCKED",
                    QueryExecutionStatus.BLOCKED, 0, 0, ex.getMessage());
            auditService.record(actor, "SQL_QUERY_BLOCKED", "CONNECTION",
                    connEntity.getId().toString(), AuditStatus.DENIED, ex.getErrorCode() + ": " + ex.getMessage());
            throw ex;
        }

        int maxRows = Math.max(1, Math.min(queryProps.hardMaxRows(),
                request.maxRows() != null ? request.maxRows() : queryProps.defaultMaxRows()));
        int timeoutSec = Math.max(1, Math.min(queryProps.maxTimeoutSeconds(),
                request.timeoutSeconds() != null ? request.timeoutSeconds() : connEntity.getQueryTimeoutSeconds()));

        long start = System.currentTimeMillis();
        try (Connection conn = poolManager.borrowConnection(connEntity.getId())) {
            boolean originalAutoCommit = conn.getAutoCommit();
            if (analysis.mutating()) {
                conn.setAutoCommit(false);
            }
            try (Statement stmt = conn.createStatement()) {
                stmt.setQueryTimeout(timeoutSec);
                stmt.setMaxRows(maxRows + 1); // detect truncation cleanly

                if (analysis.mutating()) {
                    int affected = stmt.executeUpdate(analysis.cleanedSql());
                    conn.commit();
                    long elapsed = System.currentTimeMillis() - start;
                    saveHistory(connEntity, actor, analysis.cleanedSql(), analysis.statementType(),
                            QueryExecutionStatus.SUCCESS, affected, elapsed, null);
                    auditService.record(actor, "SQL_WRITE_EXECUTED", "CONNECTION",
                            connEntity.getId().toString(), AuditStatus.SUCCESS,
                            "type=" + analysis.statementType() + ", affected=" + affected + ", ms=" + elapsed);
                    return new QueryResultDto(
                            analysis.statementType(), List.of("affected_rows"), List.of("INTEGER"),
                            List.of(List.of(affected)), affected, affected, false, elapsed,
                            "Executed successfully. " + affected + " row(s) affected."
                    );
                }

                try (ResultSet rs = stmt.executeQuery(analysis.cleanedSql())) {
                    ResultSetMetaData rmd = rs.getMetaData();
                    int colCount = rmd.getColumnCount();
                    List<String> columns = new ArrayList<>(colCount);
                    List<String> types = new ArrayList<>(colCount);
                    for (int i = 1; i <= colCount; i++) {
                        columns.add(rmd.getColumnLabel(i));
                        types.add(rmd.getColumnTypeName(i));
                    }
                    List<List<Object>> rows = new ArrayList<>();
                    boolean truncated = false;
                    while (rs.next()) {
                        if (rows.size() >= maxRows) {
                            truncated = true;
                            break;
                        }
                        List<Object> row = new ArrayList<>(colCount);
                        for (int i = 1; i <= colCount; i++) {
                            row.add(DatabaseMetadataService.formatCellValue(rs.getObject(i)));
                        }
                        rows.add(row);
                    }
                    long elapsed = System.currentTimeMillis() - start;
                    saveHistory(connEntity, actor, analysis.cleanedSql(), analysis.statementType(),
                            QueryExecutionStatus.SUCCESS, rows.size(), elapsed, null);
                    auditService.record(actor, "SQL_QUERY_EXECUTED", "CONNECTION",
                            connEntity.getId().toString(), AuditStatus.SUCCESS,
                            "type=" + analysis.statementType() + ", rows=" + rows.size() + ", ms=" + elapsed);
                    return new QueryResultDto(
                            analysis.statementType(), columns, types, rows, rows.size(), 0,
                            truncated, elapsed,
                            truncated ? "Results truncated at max limit of " + maxRows + " rows." : "Query completed."
                    );
                }
            } catch (Throwable ex) {
                if (analysis.mutating()) {
                    try { conn.rollback(); } catch (SQLException ignored) {}
                }
                throw ex;
            } finally {
                if (analysis.mutating()) {
                    try { conn.setAutoCommit(originalAutoCommit); } catch (SQLException ignored) {}
                }
            }
        } catch (Throwable ex) {
            long elapsed = System.currentTimeMillis() - start;
            DatabaseConnectionException translated = (ex instanceof DatabaseConnectionException dce)
                    ? dce : DatabaseErrorSanitizer.translate(ex, "query");
            QueryExecutionStatus qStatus = "QUERY_TIMEOUT".equals(translated.getErrorCode())
                    ? QueryExecutionStatus.TIMEOUT : QueryExecutionStatus.FAILED;
            saveHistory(connEntity, actor, analysis.cleanedSql(), analysis.statementType(),
                    qStatus, 0, elapsed, translated.getMessage());
            auditService.record(actor, "SQL_QUERY_FAILED", "CONNECTION",
                    connEntity.getId().toString(), AuditStatus.FAILURE, translated.getErrorCode());
            throw translated;
        }
    }

    public static String toCsv(QueryResultDto result) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < result.columns().size(); i++) {
            if (i > 0) sb.append(',');
            sb.append(escapeCsv(result.columns().get(i)));
        }
        sb.append('\n');
        for (List<Object> row : result.rows()) {
            for (int i = 0; i < row.size(); i++) {
                if (i > 0) sb.append(',');
                Object cell = row.get(i);
                sb.append(cell == null ? "" : escapeCsv(cell.toString()));
            }
            sb.append('\n');
        }
        return sb.toString();
    }

    private static String escapeCsv(String value) {
        // Guard against CSV formula injection in Excel/Sheets
        String safe = value;
        if (!safe.isEmpty() && "=+-@".indexOf(safe.charAt(0)) >= 0) {
            safe = "'" + safe;
        }
        if (safe.contains(",") || safe.contains("\"") || safe.contains("\n") || safe.contains("\r")) {
            return "\"" + safe.replace("\"", "\"\"") + "\"";
        }
        return safe;
    }

    private void saveHistory(DatabaseConnection connEntity,
                             AuthenticatedUser actor,
                             String sqlText,
                             String statementType,
                             QueryExecutionStatus status,
                             int rowCount,
                             long elapsedMs,
                             String errorMessage) {
        try {
            QueryHistory qh = new QueryHistory();
            qh.setTenantId(actor.tenantId());
            qh.setConnectionId(connEntity.getId());
            qh.setUserId(actor.userId());
            qh.setSqlText(sqlText.length() > 10_000 ? sqlText.substring(0, 10_000) : sqlText);
            qh.setStatementType(statementType);
            qh.setStatus(status);
            qh.setRowCount(rowCount);
            qh.setExecutionTimeMs(elapsedMs);
            qh.setErrorMessage(errorMessage != null && errorMessage.length() > 950
                    ? errorMessage.substring(0, 950) : errorMessage);
            queryHistoryRepository.save(qh);
        } catch (Exception ignored) {
            // Never fail query response because history persistence encountered an issue
        }
    }
}
