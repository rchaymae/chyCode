package com.chycode.llm;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Base64;
import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Encrypts API keys with AES-256-GCM before they reach the database. The key comes from
 * {@code chycode.crypto.key}, or from a key file that is generated on first start.
 */
@Component
public class ApiKeyEncryptor {

    private static final Logger log = LoggerFactory.getLogger(ApiKeyEncryptor.class);
    private static final int IV_BYTES = 12;
    private static final int TAG_BITS = 128;

    private final SecretKey key;
    private final SecureRandom random = new SecureRandom();

    public ApiKeyEncryptor(@Value("${chycode.crypto.key:}") String base64Key,
                           @Value("${chycode.crypto.key-file:./.chycode-secret.key}") Path keyFile) {
        this.key = new SecretKeySpec(loadKey(base64Key, keyFile), "AES");
    }

    public String encrypt(String plain) {
        if (plain == null || plain.isEmpty()) return null;
        try {
            byte[] iv = new byte[IV_BYTES];
            random.nextBytes(iv);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, iv));
            byte[] encrypted = cipher.doFinal(plain.getBytes(StandardCharsets.UTF_8));
            byte[] out = new byte[iv.length + encrypted.length];
            System.arraycopy(iv, 0, out, 0, iv.length);
            System.arraycopy(encrypted, 0, out, iv.length, encrypted.length);
            return Base64.getEncoder().encodeToString(out);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Could not encrypt the API key", e);
        }
    }

    public String decrypt(String stored) {
        if (stored == null || stored.isEmpty()) return null;
        try {
            byte[] in = Base64.getDecoder().decode(stored);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, in, 0, IV_BYTES));
            return new String(cipher.doFinal(in, IV_BYTES, in.length - IV_BYTES), StandardCharsets.UTF_8);
        } catch (GeneralSecurityException | IllegalArgumentException e) {
            throw new IllegalStateException(
                    "Could not decrypt the stored API key. Was the encryption key changed? Save the settings again.", e);
        }
    }

    private byte[] loadKey(String base64Key, Path keyFile) {
        try {
            if (base64Key != null && !base64Key.isBlank()) return checked(Base64.getDecoder().decode(base64Key.strip()));
            if (Files.exists(keyFile)) return checked(Base64.getDecoder().decode(Files.readString(keyFile).strip()));
            byte[] generated = new byte[32];
            random.nextBytes(generated);
            Path parent = keyFile.toAbsolutePath().getParent();
            if (parent != null) Files.createDirectories(parent);
            Files.writeString(keyFile, Base64.getEncoder().encodeToString(generated));
            try {
                Files.setPosixFilePermissions(keyFile, PosixFilePermissions.fromString("rw-------"));
            } catch (UnsupportedOperationException ignored) {
                // Windows
            }
            log.info("Generated a new encryption key for stored API keys in {}", keyFile.toAbsolutePath());
            return generated;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static byte[] checked(byte[] key) {
        if (key.length != 32) throw new IllegalStateException("chycode.crypto.key must be 32 bytes, base64 encoded");
        return key;
    }
}
