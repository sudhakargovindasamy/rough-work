package com.universaldatabasegateway.service;

import com.universaldatabasegateway.audit.AuditService;
import com.universaldatabasegateway.dto.AuthDtos.*;
import com.universaldatabasegateway.exception.GatewayException;
import com.universaldatabasegateway.model.AuditStatus;
import com.universaldatabasegateway.model.RevokedToken;
import com.universaldatabasegateway.model.Role;
import com.universaldatabasegateway.model.User;
import com.universaldatabasegateway.repository.RevokedTokenRepository;
import com.universaldatabasegateway.repository.UserRepository;
import com.universaldatabasegateway.security.AuthenticatedUser;
import com.universaldatabasegateway.security.JwtTokenService;
import com.universaldatabasegateway.security.RateLimitService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Set;
import java.util.stream.Collectors;

@Service
public class AuthService {

    private static final int MAX_FAILED_ATTEMPTS = 5;
    private static final int LOCKOUT_MINUTES = 15;

    private final UserRepository userRepository;
    private final RevokedTokenRepository revokedTokenRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtTokenService jwtTokenService;
    private final AuditService auditService;
    private final RateLimitService rateLimitService;

    public AuthService(UserRepository userRepository,
                       RevokedTokenRepository revokedTokenRepository,
                       PasswordEncoder passwordEncoder,
                       JwtTokenService jwtTokenService,
                       AuditService auditService,
                       RateLimitService rateLimitService) {
        this.userRepository = userRepository;
        this.revokedTokenRepository = revokedTokenRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtTokenService = jwtTokenService;
        this.auditService = auditService;
        this.rateLimitService = rateLimitService;
    }

    @Transactional
    public LoginResponse login(LoginRequest request, HttpServletRequest httpRequest) {
        String ip = AuditService.extractClientIp(httpRequest);
        rateLimitService.checkAuthLimit(ip);

        String identifier = request.usernameOrEmail().trim();
        User user = userRepository.findByUsernameIgnoreCaseOrEmailIgnoreCase(identifier, identifier)
                .orElse(null);

        if (user == null) {
            auditService.recordRaw(null, null, identifier, "LOGIN_FAILED", "AUTH", null,
                    AuditStatus.FAILURE, "Invalid credentials");
            throw new GatewayException("INVALID_CREDENTIALS",
                    "Invalid username/email or password.", HttpStatus.UNAUTHORIZED);
        }

        if (user.isLocked() && user.getLockedUntil() != null && user.getLockedUntil().isAfter(Instant.now())) {
            auditService.recordRaw(user.getTenant().getId(), user.getId(), user.getUsername(),
                    "LOGIN_LOCKED", "AUTH", user.getId().toString(),
                    AuditStatus.DENIED, "Account temporarily locked");
            throw new GatewayException("ACCOUNT_LOCKED",
                    "Account is temporarily locked due to repeated failed attempts. Try again later.",
                    HttpStatus.LOCKED);
        }

        if (user.isLocked() && (user.getLockedUntil() == null || user.getLockedUntil().isBefore(Instant.now()))) {
            user.setLocked(false);
            user.setLockedUntil(null);
            user.setFailedLoginAttempts(0);
        }

        if (!user.isEnabled() || !user.getTenant().isActive()) {
            auditService.recordRaw(user.getTenant().getId(), user.getId(), user.getUsername(),
                    "LOGIN_DISABLED", "AUTH", user.getId().toString(),
                    AuditStatus.DENIED, "Account or tenant disabled");
            throw new GatewayException("ACCOUNT_DISABLED",
                    "This account is disabled. Contact your administrator.", HttpStatus.FORBIDDEN);
        }

        if (!passwordEncoder.matches(request.password(), user.getPasswordHash())) {
            int attempts = user.getFailedLoginAttempts() + 1;
            user.setFailedLoginAttempts(attempts);
            if (attempts >= MAX_FAILED_ATTEMPTS) {
                user.setLocked(true);
                user.setLockedUntil(Instant.now().plus(LOCKOUT_MINUTES, ChronoUnit.MINUTES));
            }
            userRepository.save(user);
            auditService.recordRaw(user.getTenant().getId(), user.getId(), user.getUsername(),
                    "LOGIN_FAILED", "AUTH", user.getId().toString(),
                    AuditStatus.FAILURE, "Invalid password (attempt " + attempts + ")");
            throw new GatewayException("INVALID_CREDENTIALS",
                    "Invalid username/email or password.", HttpStatus.UNAUTHORIZED);
        }

        user.setFailedLoginAttempts(0);
        user.setLocked(false);
        user.setLockedUntil(null);
        user.setLastLoginAt(Instant.now());
        userRepository.save(user);

        JwtTokenService.IssuedToken issued = jwtTokenService.issueToken(user);
        auditService.recordRaw(user.getTenant().getId(), user.getId(), user.getUsername(),
                "LOGIN_SUCCESS", "AUTH", user.getId().toString(),
                AuditStatus.SUCCESS, "User logged in");

        return new LoginResponse(issued.token(), issued.expiresAt(), toProfile(user));
    }

    @Transactional
    public void logout(String rawToken, AuthenticatedUser actor) {
        if (rawToken != null && !rawToken.isBlank()) {
            try {
                Jwt jwt = jwtTokenService.decodeAndValidate(rawToken);
                String jti = jwt.getId();
                Instant exp = jwt.getExpiresAt() != null ? jwt.getExpiresAt() : Instant.now().plus(8, ChronoUnit.HOURS);
                if (jti != null && !revokedTokenRepository.existsByJti(jti)) {
                    revokedTokenRepository.save(new RevokedToken(jti, exp));
                }
            } catch (Exception ignored) {
                // Token already invalid/expired; nothing to revoke
            }
        }
        if (actor != null) {
            auditService.record(actor, "LOGOUT", "AUTH", actor.userId().toString(),
                    AuditStatus.SUCCESS, "User logged out and token revoked");
        }
    }

    public UserProfileDto me(AuthenticatedUser actor) {
        return new UserProfileDto(
                actor.userId(),
                actor.tenantId(),
                actor.tenantName(),
                actor.username(),
                actor.email(),
                actor.fullName(),
                actor.roles()
        );
    }

    private UserProfileDto toProfile(User user) {
        Set<String> roleNames = user.getRoles().stream().map(Role::getName).collect(Collectors.toSet());
        return new UserProfileDto(
                user.getId(),
                user.getTenant().getId(),
                user.getTenant().getName(),
                user.getUsername(),
                user.getEmail(),
                user.getFullName(),
                roleNames
        );
    }

    @Scheduled(fixedDelay = 3_600_000L)
    @Transactional
    public void purgeExpiredRevokedTokens() {
        revokedTokenRepository.deleteByExpiresAtBefore(Instant.now());
    }
}
