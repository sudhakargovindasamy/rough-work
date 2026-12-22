package com.universaldatabasegateway.controller;

import com.universaldatabasegateway.dto.ConnectionDtos.AuditLogDto;
import com.universaldatabasegateway.model.AuditLog;
import com.universaldatabasegateway.repository.AuditLogRepository;
import com.universaldatabasegateway.security.AuthenticatedUser;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/audit-logs")
@PreAuthorize("hasRole('ADMIN')")
public class AuditLogController {

    private final AuditLogRepository auditLogRepository;

    public AuditLogController(AuditLogRepository auditLogRepository) {
        this.auditLogRepository = auditLogRepository;
    }

    @GetMapping
    public ResponseEntity<Page<AuditLogDto>> listAuditLogs(
            @AuthenticationPrincipal AuthenticatedUser actor,
            @RequestParam(required = false) String action,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "50") int size) {
        int safeSize = Math.max(1, Math.min(200, size));
        PageRequest pageable = PageRequest.of(Math.max(0, page), safeSize);
        Page<AuditLog> logs = (action != null && !action.isBlank())
                ? auditLogRepository.findByTenantIdAndActionContainingIgnoreCaseOrderByCreatedAtDesc(
                        actor.tenantId(), action.trim(), pageable)
                : auditLogRepository.findByTenantIdOrderByCreatedAtDesc(actor.tenantId(), pageable);

        return ResponseEntity.ok(logs.map(a -> new AuditLogDto(
                a.getId(), a.getUsername(), a.getAction(), a.getResourceType(),
                a.getResourceId(), a.getStatus().name(), a.getIpAddress(),
                a.getDetails(), a.getCreatedAt()
        )));
    }
}
