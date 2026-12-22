package com.universaldatabasegateway.repository;

import com.universaldatabasegateway.model.ConnectionPermission;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ConnectionPermissionRepository extends JpaRepository<ConnectionPermission, UUID> {
    Optional<ConnectionPermission> findByConnectionIdAndUserId(UUID connectionId, UUID userId);
    List<ConnectionPermission> findByConnectionId(UUID connectionId);
    void deleteByConnectionId(UUID connectionId);
}
