package com.universaldatabasegateway.repository;

import com.universaldatabasegateway.model.ConnectionStatus;
import com.universaldatabasegateway.model.DatabaseConnection;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface DatabaseConnectionRepository extends JpaRepository<DatabaseConnection, UUID> {
    List<DatabaseConnection> findByTenantIdOrderByUpdatedAtDesc(UUID tenantId);
    Optional<DatabaseConnection> findByIdAndTenantId(UUID id, UUID tenantId);
    boolean existsByTenantIdAndNameIgnoreCase(UUID tenantId, String name);
    boolean existsByTenantIdAndNameIgnoreCaseAndIdNot(UUID tenantId, String name, UUID id);
    long countByTenantId(UUID tenantId);
    long countByTenantIdAndStatus(UUID tenantId, ConnectionStatus status);
    List<DatabaseConnection> findTop5ByTenantIdAndLastConnectedAtIsNotNullOrderByLastConnectedAtDesc(UUID tenantId);
}
