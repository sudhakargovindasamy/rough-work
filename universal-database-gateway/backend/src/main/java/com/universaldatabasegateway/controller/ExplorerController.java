package com.universaldatabasegateway.controller;

import com.universaldatabasegateway.database.metadata.DatabaseMetadataService;
import com.universaldatabasegateway.dto.ExplorerDtos.*;
import com.universaldatabasegateway.model.DatabaseConnection;
import com.universaldatabasegateway.security.AuthenticatedUser;
import com.universaldatabasegateway.service.DatabaseConnectionService;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/connections/{id}")
public class ExplorerController {

    private final DatabaseConnectionService connectionService;
    private final DatabaseMetadataService metadataService;

    public ExplorerController(DatabaseConnectionService connectionService,
                              DatabaseMetadataService metadataService) {
        this.connectionService = connectionService;
        this.metadataService = metadataService;
    }

    @GetMapping("/catalogs")
    public ResponseEntity<List<String>> listCatalogs(
            @AuthenticationPrincipal AuthenticatedUser actor,
            @PathVariable UUID id) {
        DatabaseConnection conn = connectionService.requireViewableConnection(actor, id);
        return ResponseEntity.ok(metadataService.listCatalogs(conn));
    }

    @GetMapping("/schemas")
    public ResponseEntity<List<String>> listSchemas(
            @AuthenticationPrincipal AuthenticatedUser actor,
            @PathVariable UUID id,
            @RequestParam(required = false) String catalog) {
        DatabaseConnection conn = connectionService.requireViewableConnection(actor, id);
        return ResponseEntity.ok(metadataService.listSchemas(conn, catalog));
    }

    @GetMapping("/tables")
    public ResponseEntity<List<TableSummaryDto>> listTables(
            @AuthenticationPrincipal AuthenticatedUser actor,
            @PathVariable UUID id,
            @RequestParam(required = false) String catalog,
            @RequestParam(required = false) String schema) {
        DatabaseConnection conn = connectionService.requireViewableConnection(actor, id);
        return ResponseEntity.ok(metadataService.listTables(conn, catalog, schema));
    }

    @GetMapping("/tables/{table}/columns")
    public ResponseEntity<TableMetadataDto> getTableColumns(
            @AuthenticationPrincipal AuthenticatedUser actor,
            @PathVariable UUID id,
            @PathVariable String table,
            @RequestParam(required = false) String catalog,
            @RequestParam(required = false) String schema) {
        DatabaseConnection conn = connectionService.requireViewableConnection(actor, id);
        return ResponseEntity.ok(metadataService.getTableDetails(conn, catalog, schema, table));
    }

    @GetMapping("/tables/{table}/data")
    public ResponseEntity<TableDataPageDto> getTableData(
            @AuthenticationPrincipal AuthenticatedUser actor,
            @PathVariable UUID id,
            @PathVariable String table,
            @RequestParam(required = false) String catalog,
            @RequestParam(required = false) String schema,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "50") int size,
            @RequestParam(required = false) String sortBy,
            @RequestParam(defaultValue = "ASC") String sortDir,
            @RequestParam(required = false) String search) {
        DatabaseConnection conn = connectionService.requireViewableConnection(actor, id);
        return ResponseEntity.ok(metadataService.getTableData(
                conn, catalog, schema, table, page, size, sortBy, sortDir, search));
    }
}
