package com.aureliatravel.backend.security;

import org.springframework.stereotype.Service;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.ByteBuffer;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;

/**
 * RFC 6238 TOTP secret generator and 6-digit code verifier for 2FA flows.
 */
@Service
public class TotpService {

    private static final String BASE32_ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567";
    private final SecureRandom random = new SecureRandom();

    public String generateBase32Secret() {
        StringBuilder sb = new StringBuilder(32);
        for (int i = 0; i < 32; i++) {
            sb.append(BASE32_ALPHABET.charAt(random.nextInt(BASE32_ALPHABET.length())));
        }
        return sb.toString();
    }

    public String buildOtpAuthUri(String email, String secret) {
        return String.format("otpauth://totp/AureliaTravel:%s?secret=%s&issuer=AureliaTravel", email, secret);
    }

    public boolean verifyCode(String base32Secret, String code) {
        return matchStep(base32Secret, code) >= 0;
    }

    /**
     * Returns the 30-second time step the code belongs to (current step ±1), or -1 if it matches none.
     * Callers use the step to reject a code that was already used (replay).
     */
    public long matchStep(String base32Secret, String code) {
        if (base32Secret == null || base32Secret.isBlank() || code == null || !code.matches("\\d{6}")) {
            return -1;
        }
        long currentBucket = Instant.now().getEpochSecond() / 30L;
        byte[] secretBytes = decodeBase32(base32Secret);
        byte[] given = code.getBytes(java.nio.charset.StandardCharsets.US_ASCII);
        long matched = -1;
        for (long offset = -1; offset <= 1; offset++) {
            String candidate = generateCodeForBucket(secretBytes, currentBucket + offset);
            // Constant-time compare; keep looping so timing doesn't reveal which step matched.
            if (java.security.MessageDigest.isEqual(candidate.getBytes(java.nio.charset.StandardCharsets.US_ASCII), given)) {
                matched = currentBucket + offset;
            }
        }
        return matched;
    }

    private String generateCodeForBucket(byte[] secret, long bucket) {
        try {
            byte[] data = ByteBuffer.allocate(8).putLong(bucket).array();
            Mac mac = Mac.getInstance("HmacSHA1");
            mac.init(new SecretKeySpec(secret, "HmacSHA1"));
            byte[] hash = mac.doFinal(data);
            int offset = hash[hash.length - 1] & 0x0F;
            int binary = ((hash[offset] & 0x7F) << 24)
                    | ((hash[offset + 1] & 0xFF) << 16)
                    | ((hash[offset + 2] & 0xFF) << 8)
                    | (hash[offset + 3] & 0xFF);
            int otp = binary % 1_000_000;
            return String.format("%06d", otp);
        } catch (Exception ex) {
            return "";
        }
    }

    private byte[] decodeBase32(String input) {
        String clean = input.trim().toUpperCase().replaceAll("[^A-Z2-7]", "");
        byte[] output = new byte[clean.length() * 5 / 8];
        int buffer = 0;
        int bitsLeft = 0;
        int idx = 0;
        for (char c : clean.toCharArray()) {
            int val = BASE32_ALPHABET.indexOf(c);
            if (val < 0) continue;
            buffer = (buffer << 5) | val;
            bitsLeft += 5;
            if (bitsLeft >= 8) {
                output[idx++] = (byte) ((buffer >> (bitsLeft - 8)) & 0xFF);
                bitsLeft -= 8;
            }
        }
        if (idx == output.length) {
            return output;
        }
        byte[] trimmed = new byte[idx];
        System.arraycopy(output, 0, trimmed, 0, idx);
        return trimmed;
    }
}
