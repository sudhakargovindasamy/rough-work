package com.universaldatabasegateway.cli;

import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.io.Console;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;
import java.util.Scanner;

/**
 * Lightweight CLI helper invoked via the packaged JAR for password recovery tasks:
 *   --udg-bcrypt-hash       Prompts for password and prints a BCrypt(12) hash
 *   --udg-encrypt           Encrypts a DB password using GATEWAY_ENCRYPTION_KEY
 *   --udg-decrypt           Decrypts a saved encrypted DB password using GATEWAY_ENCRYPTION_KEY
 *   --udg-generate-keys     Generates fresh GATEWAY_ENCRYPTION_KEY and JWT_SECRET
 */
public final class RecoveryCli {

    private static final String ALGORITHM = "AES/GCM/NoPadding";
    private static final int GCM_IV_LENGTH = 12;
    private static final int GCM_TAG_BITS = 128;

    private RecoveryCli() {}

    public static boolean tryHandle(String[] args) {
        if (args == null || args.length == 0) {
            return false;
        }
        String cmd = args[0];
        switch (cmd) {
            case "--udg-generate-keys" -> {
                SecureRandom sr = new SecureRandom();
                byte[] aes = new byte[32];
                byte[] jwt = new byte[48];
                sr.nextBytes(aes);
                sr.nextBytes(jwt);
                System.out.println("GATEWAY_ENCRYPTION_KEY=" + Base64.getEncoder().encodeToString(aes));
                System.out.println("JWT_SECRET=" + Base64.getEncoder().encodeToString(jwt));
                return true;
            }
            case "--udg-bcrypt-hash" -> {
                String pw = readSecret("Enter new password: ");
                if (pw.length() < 8) {
                    System.err.println("ERROR: Password must be at least 8 characters.");
                    System.exit(1);
                }
                System.out.println(new BCryptPasswordEncoder(12).encode(pw));
                return true;
            }
            case "--udg-encrypt" -> {
                String keyB64 = requireEnvKey();
                String version = System.getenv().getOrDefault("GATEWAY_ENCRYPTION_KEY_VERSION", "v1");
                String plaintext = readSecret("Enter database password to encrypt: ");
                System.out.println(encrypt(plaintext, keyB64, version));
                return true;
            }
            case "--udg-decrypt" -> {
                String keyB64 = requireEnvKey();
                String payload = readLine("Paste encrypted_password value from database_connections: ");
                System.out.println(decrypt(payload, keyB64));
                return true;
            }
            default -> {
                return false;
            }
        }
    }

    private static String requireEnvKey() {
        String key = System.getenv("GATEWAY_ENCRYPTION_KEY");
        if (key == null || key.isBlank()) {
            key = readLine("Enter GATEWAY_ENCRYPTION_KEY (Base64, 32 bytes): ");
        }
        return key.trim();
    }

    private static String readSecret(String prompt) {
        Console console = System.console();
        if (console != null) {
            System.err.print(prompt);
            System.err.flush();
            char[] chars = console.readPassword();
            return chars == null ? "" : new String(chars);
        }
        // Fallback when stdin is piped (e.g. from scripts)
        Scanner sc = new Scanner(System.in, StandardCharsets.UTF_8);
        return sc.hasNextLine() ? sc.nextLine() : "";
    }

    private static String readLine(String prompt) {
        Console console = System.console();
        if (console != null) {
            System.err.print(prompt);
            System.err.flush();
            String line = console.readLine();
            return line == null ? "" : line.trim();
        }
        Scanner sc = new Scanner(System.in, StandardCharsets.UTF_8);
        return sc.hasNextLine() ? sc.nextLine().trim() : "";
    }

    private static String encrypt(String plaintext, String keyB64, String version) {
        try {
            byte[] keyBytes = Base64.getDecoder().decode(keyB64);
            if (keyBytes.length != 32) {
                throw new IllegalArgumentException("Key must decode to exactly 32 bytes.");
            }
            byte[] iv = new byte[GCM_IV_LENGTH];
            new SecureRandom().nextBytes(iv);
            Cipher cipher = Cipher.getInstance(ALGORITHM);
            cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(keyBytes, "AES"), new GCMParameterSpec(GCM_TAG_BITS, iv));
            byte[] ct = cipher.doFinal(plaintext.getBytes(StandardCharsets.UTF_8));
            ByteBuffer buf = ByteBuffer.allocate(iv.length + ct.length);
            buf.put(iv).put(ct);
            return version + ":" + Base64.getEncoder().encodeToString(buf.array());
        } catch (Exception ex) {
            System.err.println("ERROR: Encryption failed: " + ex.getMessage());
            System.exit(1);
            return "";
        }
    }

    private static String decrypt(String payload, String keyB64) {
        try {
            byte[] keyBytes = Base64.getDecoder().decode(keyB64);
            if (keyBytes.length != 32) {
                throw new IllegalArgumentException("Key must decode to exactly 32 bytes.");
            }
            String encoded = payload.trim();
            int sep = encoded.indexOf(':');
            if (sep > 0) encoded = encoded.substring(sep + 1).trim();
            byte[] combined = Base64.getDecoder().decode(encoded);
            byte[] iv = Arrays.copyOfRange(combined, 0, GCM_IV_LENGTH);
            byte[] ct = Arrays.copyOfRange(combined, GCM_IV_LENGTH, combined.length);
            Cipher cipher = Cipher.getInstance(ALGORITHM);
            cipher.init(Cipher.DECRYPT_MODE, new SecretKeySpec(keyBytes, "AES"), new GCMParameterSpec(GCM_TAG_BITS, iv));
            return new String(cipher.doFinal(ct), StandardCharsets.UTF_8);
        } catch (Exception ex) {
            System.err.println("ERROR: Decryption failed (wrong GATEWAY_ENCRYPTION_KEY or corrupted payload): " + ex.getMessage());
            System.exit(1);
            return "";
        }
    }
}
