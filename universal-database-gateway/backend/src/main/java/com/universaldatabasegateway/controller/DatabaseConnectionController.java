package com.universaldatabasegateway.controller;

import com.universaldatabasegateway.dto.ConnectionDtos.*;
import com.universaldatabasegateway.security.AuthenticatedUser;
import com.universaldatabasegateway.service.DatabaseConnectionService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api")
public class DatabaseConnectionController {

    private final DatabaseConnectionService connectionService;

    public DatabaseConnectionController(DatabaseConnectionService connectionService) {
        this.connectionService = connectionService;
    }

    @GetMapping("/database-types")
    public ResponseEntity<List<DatabaseTypeInfoDto>> getDatabaseTypes() {
        return ResponseEntity.ok(connectionService.getSupportedDatabaseTypes());
    }

    @GetMapping("/dashboard")
    public ResponseEntity<DashboardSummaryDto> getDashboard(@AuthenticationPrincipal AuthenticatedUser actor) {
        return ResponseEntity.ok(connectionService.getDashboardSummary(actor));
    }

    @PostMapping("/connections/test")
    public ResponseEntity<TestConnectionResponse> testConnection(
            @AuthenticationPrincipal AuthenticatedUser actor,
            @Valid @RequestBody ConnectionRequest request) {
        return ResponseEntity.ok(connectionService.testConnection(actor, request));
    }

    @PostMapping("/connections")
    public ResponseEntity<ConnectionResponse> createConnection(
            @AuthenticationPrincipal AuthenticatedUser actor,
            @Valid @RequestBody ConnectionRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(connectionService.createConnection(actor, request));
    }

    @GetMapping("/connections")
    public ResponseEntity<List<ConnectionResponse>> listConnections(
            @AuthenticationPrincipal AuthenticatedUser actor) {
        return ResponseEntity.ok(connectionService.listConnections(actor));
    }

    @GetMapping("/connections/{id}")
    public ResponseEntity<ConnectionResponse> getConnection(
            @AuthenticationPrincipal AuthenticatedUser actor,
            @PathVariable UUID id) {
        return ResponseEntity.ok(connectionService.getConnection(actor, id));
    }

    @PutMapping("/connections/{id}")
    public ResponseEntity<ConnectionResponse> updateConnection(
            @AuthenticationPrincipal AuthenticatedUser actor,
            @PathVariable UUID id,
            @Valid @RequestBody ConnectionRequest request) {
        return ResponseEntity.ok(connectionService.updateConnection(actor, id, request));
    }

    @DeleteMapping("/connections/{id}")
    public ResponseEntity<Map<String, String>> deleteConnection(
            @AuthenticationPrincipal AuthenticatedUser actor,
            @PathVariable UUID id) {
        connectionService.deleteConnection(actor, id);
        return ResponseEntity.ok(Map.of("message", "Connection deleted successfully."));
    }

    @PostMapping("/connections/{id}/connect")
    public ResponseEntity<ConnectionResponse> connect(
            @AuthenticationPrincipal AuthenticatedUser actor,
            @PathVariable UUID id) {
        return ResponseEntity.ok(connectionService.connect(actor, id));
    }

    @PostMapping("/connections/{id}/disconnect")
    public ResponseEntity<ConnectionResponse> disconnect(
            @AuthenticationPrincipal AuthenticatedUser actor,
            @PathVariable UUID id) {
        return ResponseEntity.ok(connectionService.disconnect(actor, id));
    }
}
