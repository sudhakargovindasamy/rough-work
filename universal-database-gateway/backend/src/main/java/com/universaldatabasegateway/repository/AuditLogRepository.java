package com.universaldatabasegateway.repository;

import com.universaldatabasegateway.model.AuditLog;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface AuditLogRepository extends JpaRepository<AuditLog, UUID> {
    Page<AuditLog> findByTenantIdOrderByCreatedAtDesc(UUID tenantId, Pageable pageable);
    Page<AuditLog> findByTenantIdAndActionContainingIgnoreCaseOrderByCreatedAtDesc(
            UUID tenantId, String action, Pageable pageable);
}
