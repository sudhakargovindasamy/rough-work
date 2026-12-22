package com.universaldatabasegateway.controller;

import com.universaldatabasegateway.database.metadata.SqlQueryExecutionService;
import com.universaldatabasegateway.dto.QueryDtos.*;
import com.universaldatabasegateway.exception.SecurityPolicyException;
import com.universaldatabasegateway.model.DatabaseConnection;
import com.universaldatabasegateway.repository.QueryHistoryRepository;
import com.universaldatabasegateway.security.AuthenticatedUser;
import com.universaldatabasegateway.security.RateLimitService;
import com.universaldatabasegateway.service.DatabaseConnectionService;
import jakarta.validation.Valid;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

@RestController
@RequestMapping("/api/connections/{id}")
public class QueryController {

    private final DatabaseConnectionService connectionService;
    private final SqlQueryExecutionService queryService;
    private final QueryHistoryRepository queryHistoryRepository;
    private final RateLimitService rateLimitService;

    public QueryController(DatabaseConnectionService connectionService,
                           SqlQueryExecutionService queryService,
                           QueryHistoryRepository queryHistoryRepository,
                           RateLimitService rateLimitService) {
        this.connectionService = connectionService;
        this.queryService = queryService;
        this.queryHistoryRepository = queryHistoryRepository;
        this.rateLimitService = rateLimitService;
    }

    @PostMapping("/query")
    public ResponseEntity<QueryResultDto> executeQuery(
            @AuthenticationPrincipal AuthenticatedUser actor,
            @PathVariable UUID id,
            @Valid @RequestBody ExecuteQueryRequest request) {
        rateLimitService.checkQueryLimit(actor.userId().toString());
        DatabaseConnection conn = connectionService.requireViewableConnection(actor, id);
        if (!connectionService.userCanQueryRead(actor, conn)) {
            throw new SecurityPolicyException("FORBIDDEN", "You do not have query permission on this connection.");
        }
        boolean canWrite = connectionService.userCanQueryWrite(actor, conn);
        return ResponseEntity.ok(queryService.execute(conn, actor, request, canWrite));
    }

    @PostMapping("/query/export")
    public ResponseEntity<byte[]> exportQueryCsv(
            @AuthenticationPrincipal AuthenticatedUser actor,
            @PathVariable UUID id,
            @Valid @RequestBody ExecuteQueryRequest request) {
        rateLimitService.checkQueryLimit(actor.userId().toString());
        DatabaseConnection conn = connectionService.requireViewableConnection(actor, id);
        if (!connectionService.userCanQueryRead(actor, conn)) {
            throw new SecurityPolicyException("FORBIDDEN", "You do not have query permission on this connection.");
        }
        // CSV export is strictly read-only
        QueryResultDto result = queryService.execute(conn, actor,
                new ExecuteQueryRequest(request.sql(), request.maxRows(), request.timeoutSeconds(), false),
                false);
        byte[] csvBytes = SqlQueryExecutionService.toCsv(result).getBytes(StandardCharsets.UTF_8);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"query-results.csv\"")
                .contentType(new MediaType("text", "csv", StandardCharsets.UTF_8))
                .body(csvBytes);
    }

    @GetMapping("/query-history")
    public ResponseEntity<Page<QueryHistoryDto>> getQueryHistory(
            @AuthenticationPrincipal AuthenticatedUser actor,
            @PathVariable UUID id,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "25") int size) {
        DatabaseConnection conn = connectionService.requireViewableConnection(actor, id);
        int safeSize = Math.max(1, Math.min(100, size));
        Page<QueryHistoryDto> result = queryHistoryRepository
                .findByTenantIdAndConnectionIdOrderByExecutedAtDesc(
                        actor.tenantId(), conn.getId(), PageRequest.of(Math.max(0, page), safeSize))
                .map(q -> new QueryHistoryDto(
                        q.getId(), q.getConnectionId(), q.getSqlText(), q.getStatementType(),
                        q.getStatus().name(), q.getRowCount(), q.getExecutionTimeMs(),
                        q.getErrorMessage(), q.getExecutedAt()
                ));
        return ResponseEntity.ok(result);
    }
}
