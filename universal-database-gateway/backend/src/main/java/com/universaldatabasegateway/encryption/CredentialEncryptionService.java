package com.universaldatabasegateway.encryption;

import com.universaldatabasegateway.config.GatewaySecurityProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Service;

import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;

/**
 * Encrypts and decrypts customer database credentials using AES-256-GCM.
 * Output format: "<keyVersion>:<base64(iv[12] || ciphertext+tag)>"
 */
@Service
public class CredentialEncryptionService {

    private static final Logger log = LoggerFactory.getLogger(CredentialEncryptionService.class);
    private static final String ALGORITHM = "AES/GCM/NoPadding";
    private static final int GCM_IV_LENGTH = 12;
    private static final int GCM_TAG_BITS = 128;

    private final SecretKey secretKey;
    private final String keyVersion;
    private final SecureRandom secureRandom = new SecureRandom();

    public CredentialEncryptionService(GatewaySecurityProperties properties, Environment environment) {
        this.keyVersion = properties.encryption().keyVersion();
        String base64Key = properties.encryption().masterKeyBase64();

        if (base64Key == null || base64Key.isBlank()) {
            boolean isProd = Arrays.asList(environment.getActiveProfiles()).contains("prod");
            if (isProd) {
                throw new IllegalStateException(
                        "GATEWAY_ENCRYPTION_KEY environment variable must be configured in production (32-byte Base64 AES key).");
            }
            byte[] ephemeral = new byte[32];
            secureRandom.nextBytes(ephemeral);
            this.secretKey = new SecretKeySpec(ephemeral, "AES");
            log.warn("GATEWAY_ENCRYPTION_KEY not set. Using ephemeral AES-256 key for non-production session; " +
                    "saved credentials will not survive restart. Set GATEWAY_ENCRYPTION_KEY for persistence.");
        } else {
            byte[] keyBytes = Base64.getDecoder().decode(base64Key.trim());
            if (keyBytes.length != 32) {
                throw new IllegalStateException(
                        "GATEWAY_ENCRYPTION_KEY must decode to exactly 32 bytes (256 bits) for AES-256-GCM.");
            }
            this.secretKey = new SecretKeySpec(keyBytes, "AES");
        }
    }

    public String getKeyVersion() {
        return keyVersion;
    }

    public String encrypt(String plaintext) {
        if (plaintext == null) {
            throw new IllegalArgumentException("Cannot encrypt null credential.");
        }
        try {
            byte[] iv = new byte[GCM_IV_LENGTH];
            secureRandom.nextBytes(iv);

            Cipher cipher = Cipher.getInstance(ALGORITHM);
            cipher.init(Cipher.ENCRYPT_MODE, secretKey, new GCMParameterSpec(GCM_TAG_BITS, iv));
            byte[] cipherText = cipher.doFinal(plaintext.getBytes(StandardCharsets.UTF_8));

            ByteBuffer buffer = ByteBuffer.allocate(iv.length + cipherText.length);
            buffer.put(iv);
            buffer.put(cipherText);

            return keyVersion + ":" + Base64.getEncoder().encodeToString(buffer.array());
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to encrypt database credential.", ex);
        }
    }

    public String decrypt(String encryptedPayload) {
        if (encryptedPayload == null || encryptedPayload.isBlank()) {
            throw new IllegalArgumentException("Encrypted credential payload is empty.");
        }
        try {
            String encoded = encryptedPayload;
            int sep = encryptedPayload.indexOf(':');
            if (sep > 0) {
                encoded = encryptedPayload.substring(sep + 1);
            }
            byte[] combined = Base64.getDecoder().decode(encoded);
            if (combined.length <= GCM_IV_LENGTH) {
                throw new IllegalArgumentException("Malformed encrypted credential payload.");
            }
            byte[] iv = Arrays.copyOfRange(combined, 0, GCM_IV_LENGTH);
            byte[] cipherText = Arrays.copyOfRange(combined, GCM_IV_LENGTH, combined.length);

            Cipher cipher = Cipher.getInstance(ALGORITHM);
            cipher.init(Cipher.DECRYPT_MODE, secretKey, new GCMParameterSpec(GCM_TAG_BITS, iv));
            byte[] plainBytes = cipher.doFinal(cipherText);
            return new String(plainBytes, StandardCharsets.UTF_8);
        } catch (Exception ex) {
            throw new IllegalStateException(
                    "Failed to decrypt database credential. Verify GATEWAY_ENCRYPTION_KEY matches the key used to encrypt it.", ex);
        }
    }
}
