package com.afkathon.psst.psstapi.service;

import com.afkathon.psst.config.AppProperties;
import com.afkathon.psst.psstapi.dto.ApiEvidence;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Service;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Signs and verifies ApiEvidence records using HMAC-SHA256 Base64URL (43 chars),
 * matching ai/research.mjs evidenceProof() so client round-trips cannot forge citations.
 */
@Service
public class EvidenceProofService {

    private static final String HMAC_ALG = "HmacSHA256";
    private static final String DOMAIN_TAG = "psst-evidence-v1";
    private static final Pattern PROOF_PATTERN = Pattern.compile("^[A-Za-z0-9_-]{43}$");

    private final ObjectMapper objectMapper;
    private final byte[] secretBytes;

    public EvidenceProofService(
            ObjectMapper objectMapper,
            AppProperties appProperties,
            Environment environment
    ) {
        this.objectMapper = objectMapper;
        this.secretBytes = resolveSecret(appProperties, environment);
    }

    public ApiEvidence sign(String id, String slotId, String quote, String url, String title) {
        String proof = computeProof(id, slotId, quote, url, title);
        return new ApiEvidence(id, slotId, quote, url, title, proof);
    }

    public ApiEvidence sign(ApiEvidence evidence) {
        return sign(evidence.id(), evidence.slotId(), evidence.quote(), evidence.url(), evidence.title());
    }

    public boolean verifies(ApiEvidence evidence) {
        if (evidence == null
                || isBlank(evidence.id())
                || isBlank(evidence.slotId())
                || isBlank(evidence.quote())
                || isBlank(evidence.url())
                || isBlank(evidence.title())
                || isBlank(evidence.proof())) {
            return false;
        }
        if (!PROOF_PATTERN.matcher(evidence.proof()).matches()) {
            return false;
        }
        byte[] provided;
        try {
            provided = Base64.getUrlDecoder().decode(evidence.proof());
        } catch (IllegalArgumentException ex) {
            return false;
        }
        if (provided.length != 32) {
            return false;
        }
        byte[] expected = computeDigest(
                evidence.id(),
                evidence.slotId(),
                evidence.quote(),
                evidence.url(),
                evidence.title()
        );
        return MessageDigest.isEqual(provided, expected);
    }

    public String computeProof(String id, String slotId, String quote, String url, String title) {
        byte[] digest = computeDigest(id, slotId, quote, url, title);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(digest);
    }

    private byte[] computeDigest(String id, String slotId, String quote, String url, String title) {
        try {
            String payload = objectMapper.writeValueAsString(List.of(DOMAIN_TAG, id, slotId, quote, url, title));
            Mac mac = Mac.getInstance(HMAC_ALG);
            mac.init(new SecretKeySpec(secretBytes, HMAC_ALG));
            return mac.doFinal(payload.getBytes(StandardCharsets.UTF_8));
        } catch (JsonProcessingException | GeneralSecurityException ex) {
            throw new IllegalStateException("Failed to compute evidence proof", ex);
        }
    }

    private byte[] resolveSecret(AppProperties appProperties, Environment environment) {
        String explicit = environment.getProperty("PSST_EVIDENCE_SECRET");
        if (explicit != null && !explicit.isBlank()) {
            return explicit.trim().getBytes(StandardCharsets.UTF_8);
        }
        String geminiKey = appProperties.getAi().getGemini().getApiKey();
        if (geminiKey != null && !geminiKey.isBlank()) {
            return geminiKey.trim().getBytes(StandardCharsets.UTF_8);
        }
        byte[] random = new byte[32];
        new SecureRandom().nextBytes(random);
        return random;
    }

    private boolean isBlank(String s) {
        return s == null || s.isBlank();
    }
}
