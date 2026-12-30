package com.nandhatech.nexusobe.service;

import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;

/**
 * JDK javax.crypto AES-256-GCM encryption at rest for sealed exam papers.
 * Reads key exclusively from NEXUS_VAULT_KEY environment variable (Base64-encoded 32 bytes).
 * Never logs the key or plaintext content.
 */
@Service
public class VaultCryptoService {

    public static final String ENV_VAULT_KEY = "NEXUS_VAULT_KEY";
    public static final String CURRENT_KEY_VERSION = "env-v1";
    private static final String AES_GCM_TRANSFORMATION = "AES/GCM/NoPadding";
    private static final int GCM_TAG_BITS = 128;
    private static final int IV_BYTES = 12;

    private static final Logger logger = LoggerFactory.getLogger(VaultCryptoService.class);

    public static class EncryptedEnvelope {
        public final String encryptedHtml;
        public final String encryptedPlan;
        public final String combinedIv;
        public final String keyVersion;
        public final String contentSha256;

        public EncryptedEnvelope(String encryptedHtml,
                                 String encryptedPlan,
                                 String combinedIv,
                                 String keyVersion,
                                 String contentSha256) {
            this.encryptedHtml = encryptedHtml;
            this.encryptedPlan = encryptedPlan;
            this.combinedIv = combinedIv;
            this.keyVersion = keyVersion;
            this.contentSha256 = contentSha256;
        }
    }

    public static class DecryptedEnvelope {
        public final String htmlContent;
        public final String planJson;

        public DecryptedEnvelope(String htmlContent, String planJson) {
            this.htmlContent = htmlContent;
            this.planJson = planJson;
        }
    }

    private final SecureRandom secureRandom = new SecureRandom();
    private SecretKey secretKey;
    private boolean vaultEnabled = false;

    public VaultCryptoService() {}

    /** Package/test constructor accepting explicit Base64 key without reading env var. */
    public VaultCryptoService(String explicitBase64Key) {
        initializeFromRawKey(explicitBase64Key, false);
    }

    @PostConstruct
    public void initFromEnvironment() {
        String envVal = System.getenv(ENV_VAULT_KEY);
        initializeFromRawKey(envVal, true);
    }

    private void initializeFromRawKey(String rawBase64Key, boolean logStartupWarning) {
        if (rawBase64Key == null || rawBase64Key.isBlank()) {
            this.vaultEnabled = false;
            this.secretKey = null;
            if (logStartupWarning) {
                logger.warn("NEXUS_VAULT_KEY environment variable is missing — Secure Paper Vault is disabled; normal workflows remain unaffected.");
            }
            return;
        }
        try {
            byte[] decoded = Base64.getDecoder().decode(rawBase64Key.trim());
            if (decoded.length != 32) {
                this.vaultEnabled = false;
                this.secretKey = null;
                if (logStartupWarning) {
                    logger.warn("NEXUS_VAULT_KEY must decode to 32 bytes (256 bits) — Secure Paper Vault is disabled.");
                }
                return;
            }
            this.secretKey = new SecretKeySpec(decoded, "AES");
            this.vaultEnabled = true;
        } catch (IllegalArgumentException ex) {
            this.vaultEnabled = false;
            this.secretKey = null;
            if (logStartupWarning) {
                logger.warn("NEXUS_VAULT_KEY is not valid Base64 — Secure Paper Vault is disabled.");
            }
        }
    }

    public boolean isVaultEnabled() {
        return vaultEnabled && secretKey != null;
    }

    public EncryptedEnvelope encrypt(String plainHtml, String plainPlanJson) {
        if (!isVaultEnabled()) {
            throw new IllegalStateException("Paper Vault is disabled because NEXUS_VAULT_KEY is not configured.");
        }
        String html = plainHtml != null ? plainHtml : "";
        String plan = plainPlanJson != null ? plainPlanJson : "";
        String digest = computeContentSha256(html, plan);

        byte[] ivHtml = new byte[IV_BYTES];
        byte[] ivPlan = new byte[IV_BYTES];
        secureRandom.nextBytes(ivHtml);
        secureRandom.nextBytes(ivPlan);

        String encHtml = aesGcmEncrypt(html, ivHtml);
        String encPlan = aesGcmEncrypt(plan, ivPlan);
        String combinedIv = Base64.getEncoder().encodeToString(ivHtml) + ":" + Base64.getEncoder().encodeToString(ivPlan);
        return new EncryptedEnvelope(encHtml, encPlan, combinedIv, CURRENT_KEY_VERSION, digest);
    }

    public DecryptedEnvelope decryptAndVerify(String encHtml,
                                              String encPlan,
                                              String combinedIv,
                                              String expectedSha256) {
        if (!isVaultEnabled()) {
            throw new IllegalStateException("Paper Vault is disabled because NEXUS_VAULT_KEY is not configured.");
        }
        if (combinedIv == null || !combinedIv.contains(":")) {
            throw new IllegalStateException("Vault encryption metadata is incomplete.");
        }
        String[] parts = combinedIv.split(":", 2);
        byte[] ivHtml = Base64.getDecoder().decode(parts[0]);
        byte[] ivPlan = Base64.getDecoder().decode(parts[1]);
        if (ivHtml.length != IV_BYTES || ivPlan.length != IV_BYTES) {
            throw new IllegalStateException("Invalid vault IV length.");
        }

        String plainHtml = (encHtml != null && !encHtml.isBlank()) ? aesGcmDecrypt(encHtml, ivHtml) : "";
        String plainPlan = (encPlan != null && !encPlan.isBlank()) ? aesGcmDecrypt(encPlan, ivPlan) : "";

        if (expectedSha256 != null && !expectedSha256.isBlank()) {
            String actualHash = computeContentSha256(plainHtml, plainPlan);
            if (!expectedSha256.equalsIgnoreCase(actualHash)) {
                throw new IllegalStateException("Vault paper integrity check failed (SHA-256 mismatch).");
            }
        }
        return new DecryptedEnvelope(plainHtml, plainPlan);
    }

    public static String computeContentSha256(String html, String planJson) {
        String h = html != null ? html : "";
        String p = planJson != null ? planJson : "";
        String canonical = h + "\n::VAULT_CONTENT_BOUNDARY::\n" + p;
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] bytes = md.digest(canonical.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder(bytes.length * 2);
            for (byte b : bytes) {
                hex.append(String.format("%02x", b));
            }
            return hex.toString();
        } catch (Exception e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }

    private String aesGcmEncrypt(String plaintext, byte[] iv) {
        try {
            Cipher cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION);
            cipher.init(Cipher.ENCRYPT_MODE, secretKey, new GCMParameterSpec(GCM_TAG_BITS, iv));
            byte[] out = cipher.doFinal(plaintext.getBytes(StandardCharsets.UTF_8));
            return Base64.getEncoder().encodeToString(out);
        } catch (Exception e) {
            throw new IllegalStateException("Failed encrypting vault payload.", e);
        }
    }

    private String aesGcmDecrypt(String cipherBase64, byte[] iv) {
        try {
            Cipher cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION);
            cipher.init(Cipher.DECRYPT_MODE, secretKey, new GCMParameterSpec(GCM_TAG_BITS, iv));
            byte[] out = cipher.doFinal(Base64.getDecoder().decode(cipherBase64));
            return new String(out, StandardCharsets.UTF_8);
        } catch (Exception e) {
            throw new IllegalStateException("Failed decrypting vault payload (wrong key or tampered ciphertext).", e);
        }
    }
}
