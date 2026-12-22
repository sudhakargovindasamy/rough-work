package com.universaldatabasegateway.security;

import com.nimbusds.jose.jwk.source.ImmutableSecret;
import com.universaldatabasegateway.config.GatewaySecurityProperties;
import com.universaldatabasegateway.model.Role;
import com.universaldatabasegateway.model.User;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.env.Environment;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import java.security.SecureRandom;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import java.util.UUID;

@Service
public class JwtTokenService {

    private static final Logger log = LoggerFactory.getLogger(JwtTokenService.class);

    private final JwtEncoder jwtEncoder;
    private final JwtDecoder jwtDecoder;
    private final String issuer;
    private final long expirationMinutes;

    public JwtTokenService(GatewaySecurityProperties properties, Environment environment) {
        this.issuer = properties.jwt().issuer();
        this.expirationMinutes = properties.jwt().expirationMinutes();

        byte[] keyBytes;
        String secret = properties.jwt().secret();
        if (secret == null || secret.isBlank()) {
            boolean isProd = Arrays.asList(environment.getActiveProfiles()).contains("prod");
            if (isProd) {
                throw new IllegalStateException("JWT_SECRET environment variable must be set in production.");
            }
            keyBytes = new byte[48];
            new SecureRandom().nextBytes(keyBytes);
            log.warn("JWT_SECRET not set. Generated ephemeral signing key for non-production session.");
        } else {
            try {
                keyBytes = Base64.getDecoder().decode(secret.trim());
            } catch (IllegalArgumentException e) {
                keyBytes = secret.trim().getBytes();
            }
            if (keyBytes.length < 32) {
                throw new IllegalStateException("JWT_SECRET must be at least 32 bytes (256 bits) for HS256.");
            }
        }

        SecretKey hmacKey = new SecretKeySpec(keyBytes, "HmacSHA256");
        this.jwtEncoder = new NimbusJwtEncoder(new ImmutableSecret<>(hmacKey));
        this.jwtDecoder = NimbusJwtDecoder.withSecretKey(hmacKey)
                .macAlgorithm(MacAlgorithm.HS256)
                .build();
    }

    public IssuedToken issueToken(User user) {
        Instant now = Instant.now();
        Instant expiresAt = now.plus(expirationMinutes, ChronoUnit.MINUTES);
        String jti = UUID.randomUUID().toString();
        List<String> roles = user.getRoles().stream().map(Role::getName).sorted().toList();

        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer(issuer)
                .subject(user.getId().toString())
                .id(jti)
                .issuedAt(now)
                .expiresAt(expiresAt)
                .claim("tenantId", user.getTenant().getId().toString())
                .claim("username", user.getUsername())
                .claim("email", user.getEmail())
                .claim("roles", roles)
                .claim("tv", user.getTokenVersion())
                .build();

        JwsHeader header = JwsHeader.with(MacAlgorithm.HS256).build();
        String tokenValue = jwtEncoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
        return new IssuedToken(tokenValue, jti, expiresAt);
    }

    public Jwt decodeAndValidate(String token) {
        Jwt jwt = jwtDecoder.decode(token);
        String tokenIssuer = jwt.getClaimAsString("iss");
        if (issuer != null && !issuer.equals(tokenIssuer)) {
            throw new JwtException("Invalid token issuer");
        }
        return jwt;
    }

    public record IssuedToken(String token, String jti, Instant expiresAt) {}
}
