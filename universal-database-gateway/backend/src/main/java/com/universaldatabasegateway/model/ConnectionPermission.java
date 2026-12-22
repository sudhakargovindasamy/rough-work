package com.universaldatabasegateway.model;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "connection_permissions",
        uniqueConstraints = @UniqueConstraint(name = "uq_connection_user_perm", columnNames = {"connection_id", "user_id"}))
public class ConnectionPermission {

    @Id
    @Column(nullable = false, updatable = false)
    private UUID id;

    @Column(name = "connection_id", nullable = false)
    private UUID connectionId;

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Column(name = "can_view", nullable = false)
    private boolean canView = true;

    @Column(name = "can_query_read", nullable = false)
    private boolean canQueryRead = true;

    @Column(name = "can_query_write", nullable = false)
    private boolean canQueryWrite = false;

    @Column(name = "can_manage", nullable = false)
    private boolean canManage = false;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @PrePersist
    void onCreate() {
        if (id == null) id = UUID.randomUUID();
        createdAt = Instant.now();
    }

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }
    public UUID getConnectionId() { return connectionId; }
    public void setConnectionId(UUID connectionId) { this.connectionId = connectionId; }
    public UUID getUserId() { return userId; }
    public void setUserId(UUID userId) { this.userId = userId; }
    public boolean isCanView() { return canView; }
    public void setCanView(boolean canView) { this.canView = canView; }
    public boolean isCanQueryRead() { return canQueryRead; }
    public void setCanQueryRead(boolean canQueryRead) { this.canQueryRead = canQueryRead; }
    public boolean isCanQueryWrite() { return canQueryWrite; }
    public void setCanQueryWrite(boolean canQueryWrite) { this.canQueryWrite = canQueryWrite; }
    public boolean isCanManage() { return canManage; }
    public void setCanManage(boolean canManage) { this.canManage = canManage; }
    public Instant getCreatedAt() { return createdAt; }
}
