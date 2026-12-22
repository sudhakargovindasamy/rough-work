package com.universaldatabasegateway.audit;

import com.universaldatabasegateway.exception.DatabaseErrorSanitizer;
import com.universaldatabasegateway.model.AuditLog;
import com.universaldatabasegateway.model.AuditStatus;
import com.universaldatabasegateway.repository.AuditLogRepository;
import com.universaldatabasegateway.security.AuthenticatedUser;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.util.UUID;

@Service
public class AuditService {

    private static final Logger log = LoggerFactory.getLogger(AuditService.class);
    private final AuditLogRepository auditLogRepository;

    public AuditService(AuditLogRepository auditLogRepository) {
        this.auditLogRepository = auditLogRepository;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void record(AuthenticatedUser actor,
                       String action,
                       String resourceType,
                       String resourceId,
                       AuditStatus status,
                       String details) {
        recordRaw(
                actor != null ? actor.tenantId() : null,
                actor != null ? actor.userId() : null,
                actor != null ? actor.username() : "anonymous",
                action, resourceType, resourceId, status, details
        );
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void recordRaw(UUID tenantId,
                          UUID userId,
                          String username,
                          String action,
                          String resourceType,
                          String resourceId,
                          AuditStatus status,
                          String details) {
        try {
            AuditLog entry = new AuditLog();
            entry.setTenantId(tenantId);
            entry.setUserId(userId);
            entry.setUsername(username);
            entry.setAction(action);
            entry.setResourceType(resourceType);
            entry.setResourceId(resourceId);
            entry.setStatus(status);
            entry.setDetails(details != null ? DatabaseErrorSanitizer.sanitizeMessage(details) : null);

            HttpServletRequest req = currentRequest();
            if (req != null) {
                entry.setIpAddress(extractClientIp(req));
                String ua = req.getHeader("User-Agent");
                entry.setUserAgent(ua != null && ua.length() > 500 ? ua.substring(0, 500) : ua);
            }
            auditLogRepository.save(entry);
        } catch (Exception ex) {
            log.error("Failed to persist audit log for action={}: {}", action, ex.getMessage());
        }
    }

    private HttpServletRequest currentRequest() {
        var attrs = RequestContextHolder.getRequestAttributes();
        return (attrs instanceof ServletRequestAttributes sra) ? sra.getRequest() : null;
    }

    public static String extractClientIp(HttpServletRequest request) {
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            return forwarded.split(",")[0].trim();
        }
        return request.getRemoteAddr();
    }
}
