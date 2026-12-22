package com.universaldatabasegateway.repository;

import com.universaldatabasegateway.model.QueryHistory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface QueryHistoryRepository extends JpaRepository<QueryHistory, UUID> {
    Page<QueryHistory> findByTenantIdAndConnectionIdOrderByExecutedAtDesc(
            UUID tenantId, UUID connectionId, Pageable pageable);
    Page<QueryHistory> findByTenantIdOrderByExecutedAtDesc(UUID tenantId, Pageable pageable);
}
