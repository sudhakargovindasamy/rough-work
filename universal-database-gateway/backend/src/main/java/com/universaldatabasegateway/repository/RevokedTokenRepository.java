package com.universaldatabasegateway.repository;

import com.universaldatabasegateway.model.RevokedToken;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;

public interface RevokedTokenRepository extends JpaRepository<RevokedToken, String> {
    boolean existsByJti(String jti);
    void deleteByExpiresAtBefore(Instant now);
}
