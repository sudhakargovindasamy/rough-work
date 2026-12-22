package com.universaldatabasegateway.service;

import com.universaldatabasegateway.audit.AuditService;
import com.universaldatabasegateway.config.GatewayDatabaseProperties;
import com.universaldatabasegateway.database.connector.DatabaseConnectionSpec;
import com.universaldatabasegateway.database.connector.DatabaseConnector;
import com.universaldatabasegateway.database.factory.DatabaseConnectorFactory;
import com.universaldatabasegateway.database.factory.DatabaseDriverRegistry;
import com.universaldatabasegateway.database.pool.DatabasePoolManager;
import com.universaldatabasegateway.dto.ConnectionDtos.*;
import com.universaldatabasegateway.encryption.CredentialEncryptionService;
import com.universaldatabasegateway.exception.DatabaseConnectionException;
import com.universaldatabasegateway.exception.GatewayException;
import com.universaldatabasegateway.exception.ResourceNotFoundException;
import com.universaldatabasegateway.exception.SecurityPolicyException;
import com.universaldatabasegateway.model.*;
import com.universaldatabasegateway.repository.AuditLogRepository;
import com.universaldatabasegateway.repository.ConnectionPermissionRepository;
import com.universaldatabasegateway.repository.DatabaseConnectionRepository;
import com.universaldatabasegateway.repository.TenantRepository;
import com.universaldatabasegateway.security.AuthenticatedUser;
import com.universaldatabasegateway.security.NetworkPolicyValidator;
import com.universaldatabasegateway.security.RateLimitService;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

@Service
public class DatabaseConnectionService {

    private final DatabaseConnectionRepository connectionRepository;
    private final ConnectionPermissionRepository permissionRepository;
    private final TenantRepository tenantRepository;
    private final AuditLogRepository auditLogRepository;
    private final CredentialEncryptionService encryptionService;
    private final NetworkPolicyValidator networkPolicyValidator;
    private final DatabaseConnectorFactory connectorFactory;
    private final DatabaseDriverRegistry driverRegistry;
    private final DatabasePoolManager poolManager;
    private final AuditService auditService;
    private final RateLimitService rateLimitService;
    private final GatewayDatabaseProperties dbProperties;

    public DatabaseConnectionService(DatabaseConnectionRepository connectionRepository,
                                     ConnectionPermissionRepository permissionRepository,
                                     TenantRepository tenantRepository,
                                     AuditLogRepository auditLogRepository,
                                     CredentialEncryptionService encryptionService,
                                     NetworkPolicyValidator networkPolicyValidator,
                                     DatabaseConnectorFactory connectorFactory,
                                     DatabaseDriverRegistry driverRegistry,
                                     DatabasePoolManager poolManager,
                                     AuditService auditService,
                                     RateLimitService rateLimitService,
                                     GatewayDatabaseProperties dbProperties) {
        this.connectionRepository = connectionRepository;
        this.permissionRepository = permissionRepository;
        this.tenantRepository = tenantRepository;
        this.auditLogRepository = auditLogRepository;
        this.encryptionService = encryptionService;
        this.networkPolicyValidator = networkPolicyValidator;
        this.connectorFactory = connectorFactory;
        this.driverRegistry = driverRegistry;
        this.poolManager = poolManager;
        this.auditService = auditService;
        this.rateLimitService = rateLimitService;
        this.dbProperties = dbProperties;
    }

    public List<DatabaseTypeInfoDto> getSupportedDatabaseTypes() {
        return Arrays.stream(DatabaseType.values())
                .map(type -> new DatabaseTypeInfoDto(
                        type,
                        type.getDisplayName(),
                        type.getDefaultPort(),
                        type.getMonacoLanguage(),
                        type.getSupportedSslModes(),
                        driverRegistry.isDriverAvailable(type)
                ))
                .toList();
    }

    public TestConnectionResponse testConnection(AuthenticatedUser actor, ConnectionRequest request) {
        rateLimitService.checkConnectionTestLimit(actor.userId().toString());
        validateNetworkRequest(request);
        if (!request.dbType().isEmbedded()) {
            validatePasswordPresent(request.password());
        }

        DatabaseConnectionSpec spec = toSpec(UUID.randomUUID(), request, safePassword(request.password()));
        DatabaseConnector connector = connectorFactory.getConnector(spec.dbType());
        try {
            DatabaseConnector.TestConnectionResult res = connector.testConnection(spec);
            auditService.record(actor, "CONNECTION_TEST", "CONNECTION", null,
                    AuditStatus.SUCCESS, spec.dbType() + " " + spec.host() + ":" + spec.port() + " (" + res.latencyMs() + "ms)");
            return new TestConnectionResponse(res.success(), res.databaseProduct(), res.databaseVersion(),
                    res.latencyMs(), res.message());
        } catch (DatabaseConnectionException ex) {
            auditService.record(actor, "CONNECTION_TEST", "CONNECTION", null,
                    AuditStatus.FAILURE, spec.dbType() + " " + spec.host() + ":" + spec.port() + " [" + ex.getErrorCode() + "]");
            throw ex;
        }
    }

    @Transactional
    public ConnectionResponse createConnection(AuthenticatedUser actor, ConnectionRequest request) {
        if (actor.isReadOnlyRole()) {
            throw new SecurityPolicyException("FORBIDDEN", "Read-only users cannot create database connections.");
        }
        validateNetworkRequest(request);
        if (!request.dbType().isEmbedded()) {
            validatePasswordPresent(request.password());
        }

        Tenant tenant = tenantRepository.findById(actor.tenantId())
                .orElseThrow(() -> new ResourceNotFoundException("Tenant not found."));
        long existingCount = connectionRepository.countByTenantId(actor.tenantId());
        if (existingCount >= tenant.getMaxConnections()) {
            throw new GatewayException("CONNECTION_LIMIT_REACHED",
                    "Tenant limit of " + tenant.getMaxConnections() + " saved connections reached.",
                    HttpStatus.CONFLICT);
        }
        if (connectionRepository.existsByTenantIdAndNameIgnoreCase(actor.tenantId(), request.name().trim())) {
            throw new GatewayException("DUPLICATE_CONNECTION_NAME",
                    "A connection with that name already exists in your organization.", HttpStatus.CONFLICT);
        }

        DatabaseConnection entity = new DatabaseConnection();
        entity.setTenantId(actor.tenantId());
        entity.setCreatedBy(actor.userId());
        applyFields(entity, request);
        entity.setEncryptedPassword(encryptionService.encrypt(safePassword(request.password())));
        entity.setEncryptionKeyVersion(encryptionService.getKeyVersion());
        entity.setStatus(ConnectionStatus.DISCONNECTED);

        DatabaseConnection saved = connectionRepository.save(entity);

        ConnectionPermission ownerPerm = new ConnectionPermission();
        ownerPerm.setConnectionId(saved.getId());
        ownerPerm.setUserId(actor.userId());
        ownerPerm.setCanView(true);
        ownerPerm.setCanQueryRead(true);
        ownerPerm.setCanQueryWrite(actor.canWriteQueries());
        ownerPerm.setCanManage(true);
        permissionRepository.save(ownerPerm);

        auditService.record(actor, "CONNECTION_CREATED", "CONNECTION", saved.getId().toString(),
                AuditStatus.SUCCESS, saved.getDbType() + " name=" + saved.getName());
        return toResponse(saved);
    }

    public List<ConnectionResponse> listConnections(AuthenticatedUser actor) {
        return connectionRepository.findByTenantIdOrderByUpdatedAtDesc(actor.tenantId())
                .stream()
                .filter(c -> canView(actor, c))
                .map(this::toResponse)
                .toList();
    }

    public ConnectionResponse getConnection(AuthenticatedUser actor, UUID id) {
        DatabaseConnection entity = requireViewableConnection(actor, id);
        return toResponse(entity);
    }

    @Transactional
    public ConnectionResponse updateConnection(AuthenticatedUser actor, UUID id, ConnectionRequest request) {
        DatabaseConnection entity = requireManageableConnection(actor, id);
        validateNetworkRequest(request);

        if (connectionRepository.existsByTenantIdAndNameIgnoreCaseAndIdNot(
                actor.tenantId(), request.name().trim(), id)) {
            throw new GatewayException("DUPLICATE_CONNECTION_NAME",
                    "Another connection with that name already exists.", HttpStatus.CONFLICT);
        }

        applyFields(entity, request);
        if (request.password() != null && !request.password().isBlank()) {
            entity.setEncryptedPassword(encryptionService.encrypt(safePassword(request.password())));
            entity.setEncryptionKeyVersion(encryptionService.getKeyVersion());
        }

        // Close any existing pool so new settings take effect cleanly on next connect
        poolManager.closePool(id);
        entity.setStatus(ConnectionStatus.DISCONNECTED);
        entity.setLastErrorMessage(null);

        DatabaseConnection saved = connectionRepository.save(entity);
        auditService.record(actor, "CONNECTION_UPDATED", "CONNECTION", id.toString(),
                AuditStatus.SUCCESS, saved.getDbType() + " name=" + saved.getName());
        return toResponse(saved);
    }

    @Transactional
    public void deleteConnection(AuthenticatedUser actor, UUID id) {
        DatabaseConnection entity = requireManageableConnection(actor, id);
        poolManager.closePool(id);
        permissionRepository.deleteByConnectionId(id);
        connectionRepository.delete(entity);
        auditService.record(actor, "CONNECTION_DELETED", "CONNECTION", id.toString(),
                AuditStatus.SUCCESS, entity.getDbType() + " name=" + entity.getName());
    }

    @Transactional
    public ConnectionResponse connect(AuthenticatedUser actor, UUID id) {
        DatabaseConnection entity = requireViewableConnection(actor, id);
        if (!entity.getDbType().isEmbedded()) {
            networkPolicyValidator.validateTarget(entity.getHost(), entity.getPort());
        }

        String decryptedPassword = encryptionService.decrypt(entity.getEncryptedPassword());
        DatabaseConnectionSpec spec = toSpec(entity, decryptedPassword);

        try {
            poolManager.openPool(spec);
            entity.setStatus(ConnectionStatus.CONNECTED);
            entity.setLastConnectedAt(Instant.now());
            entity.setLastTestedAt(Instant.now());
            entity.setLastErrorMessage(null);
            connectionRepository.save(entity);
            auditService.record(actor, "CONNECTION_OPENED", "CONNECTION", id.toString(),
                    AuditStatus.SUCCESS, entity.getDbType() + " " + entity.getHost() + ":" + entity.getPort());
            return toResponse(entity);
        } catch (DatabaseConnectionException ex) {
            entity.setStatus(ConnectionStatus.FAILED);
            entity.setLastTestedAt(Instant.now());
            entity.setLastErrorMessage(ex.getMessage());
            connectionRepository.save(entity);
            auditService.record(actor, "CONNECTION_FAILED", "CONNECTION", id.toString(),
                    AuditStatus.FAILURE, ex.getErrorCode() + ": " + ex.getMessage());
            throw ex;
        }
    }

    @Transactional
    public ConnectionResponse disconnect(AuthenticatedUser actor, UUID id) {
        DatabaseConnection entity = requireViewableConnection(actor, id);
        poolManager.closePool(id);
        entity.setStatus(ConnectionStatus.DISCONNECTED);
        connectionRepository.save(entity);
        auditService.record(actor, "CONNECTION_CLOSED", "CONNECTION", id.toString(),
                AuditStatus.SUCCESS, entity.getName());
        return toResponse(entity);
    }

    public DashboardSummaryDto getDashboardSummary(AuthenticatedUser actor) {
        long total = connectionRepository.countByTenantId(actor.tenantId());
        long active = connectionRepository.countByTenantIdAndStatus(actor.tenantId(), ConnectionStatus.CONNECTED);
        long failed = connectionRepository.countByTenantIdAndStatus(actor.tenantId(), ConnectionStatus.FAILED);
        List<ConnectionResponse> recent = connectionRepository
                .findTop5ByTenantIdAndLastConnectedAtIsNotNullOrderByLastConnectedAtDesc(actor.tenantId())
                .stream()
                .filter(c -> canView(actor, c))
                .map(this::toResponse)
                .toList();
        List<AuditLogDto> activity = auditLogRepository
                .findByTenantIdOrderByCreatedAtDesc(actor.tenantId(), PageRequest.of(0, 10))
                .getContent()
                .stream()
                .map(a -> new AuditLogDto(a.getId(), a.getUsername(), a.getAction(), a.getResourceType(),
                        a.getResourceId(), a.getStatus().name(), a.getIpAddress(), a.getDetails(), a.getCreatedAt()))
                .toList();
        List<DatabaseTypeInfoDto> supported = getSupportedDatabaseTypes();
        return new DashboardSummaryDto(total, active, failed, supported.size(), supported, recent, activity);
    }

    public DatabaseConnection requireViewableConnection(AuthenticatedUser actor, UUID connectionId) {
        DatabaseConnection entity = connectionRepository.findByIdAndTenantId(connectionId, actor.tenantId())
                .orElseThrow(() -> new ResourceNotFoundException("Database connection not found."));
        if (!canView(actor, entity)) {
            throw new SecurityPolicyException("FORBIDDEN", "You do not have access to this database connection.");
        }
        return entity;
    }

    public DatabaseConnection requireManageableConnection(AuthenticatedUser actor, UUID connectionId) {
        DatabaseConnection entity = connectionRepository.findByIdAndTenantId(connectionId, actor.tenantId())
                .orElseThrow(() -> new ResourceNotFoundException("Database connection not found."));
        if (actor.isAdmin() || entity.getCreatedBy().equals(actor.userId())) {
            return entity;
        }
        boolean canManage = permissionRepository.findByConnectionIdAndUserId(connectionId, actor.userId())
                .map(ConnectionPermission::isCanManage)
                .orElse(false);
        if (!canManage) {
            throw new SecurityPolicyException("FORBIDDEN", "You do not have permission to modify this connection.");
        }
        return entity;
    }

    public boolean userCanQueryRead(AuthenticatedUser actor, DatabaseConnection entity) {
        if (actor.isAdmin() || entity.getCreatedBy().equals(actor.userId())) {
            return true;
        }
        return permissionRepository.findByConnectionIdAndUserId(entity.getId(), actor.userId())
                .map(ConnectionPermission::isCanQueryRead)
                .orElse(false);
    }

    public boolean userCanQueryWrite(AuthenticatedUser actor, DatabaseConnection entity) {
        if (!actor.canWriteQueries()) {
            return false;
        }
        if (actor.isAdmin()) {
            return true;
        }
        return permissionRepository.findByConnectionIdAndUserId(entity.getId(), actor.userId())
                .map(ConnectionPermission::isCanQueryWrite)
                .orElse(false);
    }

    private boolean canView(AuthenticatedUser actor, DatabaseConnection entity) {
        if (actor.isAdmin() || entity.getCreatedBy().equals(actor.userId())) {
            return true;
        }
        return permissionRepository.findByConnectionIdAndUserId(entity.getId(), actor.userId())
                .map(ConnectionPermission::isCanView)
                .orElse(false);
    }

    private void applyFields(DatabaseConnection entity, ConnectionRequest request) {
        boolean embedded = request.dbType().isEmbedded();
        entity.setName(request.name().trim());
        entity.setDescription(request.description() != null ? request.description().trim() : null);
        entity.setDbType(request.dbType());
        entity.setHost(embedded ? "local" : request.host().trim());
        entity.setPort(embedded ? 0 : request.port());
        entity.setDatabaseName(request.databaseName().trim());
        entity.setOracleConnectionMode(request.dbType() == DatabaseType.ORACLE
                ? (request.oracleConnectionMode() != null ? request.oracleConnectionMode() : OracleConnectionMode.SERVICE_NAME)
                : null);
        entity.setUsername(embedded ? "" : request.username().trim());
        entity.setSslEnabled(!embedded && request.sslEnabled());
        entity.setSslMode(embedded ? null : request.sslMode());
        entity.setSslTrustServerCert(!embedded && request.sslTrustServerCert());
        entity.setConnectionTimeoutMs(request.connectionTimeoutMs() != null ? request.connectionTimeoutMs() : 10_000);
        entity.setQueryTimeoutSeconds(request.queryTimeoutSeconds() != null ? request.queryTimeoutSeconds() : dbProperties.query().defaultTimeoutSeconds());
        int maxPool = embedded ? 1 : (request.maxPoolSize() != null ? request.maxPoolSize() : dbProperties.pool().defaultMaxSize());
        entity.setMaxPoolSize(Math.min(dbProperties.pool().hardMaxSize(), Math.max(1, maxPool)));
        entity.setReadOnly(request.readOnly() != null ? request.readOnly() : !dbProperties.query().allowWriteByDefault());
    }

    private void validateNetworkRequest(ConnectionRequest request) {
        if (request.dbType().isEmbedded()) {
            return;
        }
        if (request.host() == null || request.host().isBlank()) {
            throw new GatewayException("HOST_REQUIRED", "Hostname or IP address is required.", HttpStatus.BAD_REQUEST);
        }
        if (request.port() < 1 || request.port() > 65535) {
            throw new GatewayException("INVALID_PORT", "Port must be between 1 and 65535.", HttpStatus.BAD_REQUEST);
        }
        if (request.username() == null || request.username().isBlank()) {
            throw new GatewayException("USERNAME_REQUIRED", "Database username is required.", HttpStatus.BAD_REQUEST);
        }
        networkPolicyValidator.validateTarget(request.host(), request.port());
    }

    private String safePassword(String password) {
        return password == null ? "" : password;
    }

    private DatabaseConnectionSpec toSpec(DatabaseConnection e, String password) {
        return new DatabaseConnectionSpec(
                e.getId(), e.getDbType(), e.getHost(), e.getPort(), e.getDatabaseName(),
                e.getOracleConnectionMode(), e.getUsername(), password,
                e.isSslEnabled(), e.getSslMode(), e.isSslTrustServerCert(),
                e.getConnectionTimeoutMs(), e.getQueryTimeoutSeconds(), e.getMaxPoolSize(), e.isReadOnly()
        );
    }

    private DatabaseConnectionSpec toSpec(UUID id, ConnectionRequest r, String password) {
        return new DatabaseConnectionSpec(
                id, r.dbType(), r.host(), r.port(), r.databaseName(),
                r.dbType() == DatabaseType.ORACLE
                        ? (r.oracleConnectionMode() != null ? r.oracleConnectionMode() : OracleConnectionMode.SERVICE_NAME)
                        : null,
                r.username(), password,
                r.sslEnabled(), r.sslMode(), r.sslTrustServerCert(),
                r.connectionTimeoutMs() != null ? r.connectionTimeoutMs() : 10_000,
                r.queryTimeoutSeconds() != null ? r.queryTimeoutSeconds() : dbProperties.query().defaultTimeoutSeconds(),
                r.maxPoolSize() != null ? r.maxPoolSize() : dbProperties.pool().defaultMaxSize(),
                r.readOnly() != null ? r.readOnly() : true
        );
    }

    private void validatePasswordPresent(String password) {
        if (password == null || password.isEmpty()) {
            throw new GatewayException("PASSWORD_REQUIRED",
                    "Database password is required.", HttpStatus.BAD_REQUEST);
        }
    }

    private ConnectionResponse toResponse(DatabaseConnection e) {
        return new ConnectionResponse(
                e.getId(), e.getName(), e.getDescription(), e.getDbType(),
                e.getHost(), e.getPort(), e.getDatabaseName(), e.getOracleConnectionMode(),
                e.getUsername(), e.getEncryptedPassword() != null && !e.getEncryptedPassword().isBlank(),
                e.isSslEnabled(), e.getSslMode(), e.isSslTrustServerCert(),
                e.getConnectionTimeoutMs(), e.getQueryTimeoutSeconds(), e.getMaxPoolSize(),
                e.isReadOnly(), e.getStatus(), poolManager.isPoolActive(e.getId()),
                e.getLastConnectedAt(), e.getLastTestedAt(), e.getLastErrorMessage(),
                e.getCreatedAt(), e.getUpdatedAt()
        );
    }
}
