package lk.argus.api.audit;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.HexFormat;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/** The hashing rules for the audit chain, kept free of I/O so they can be tested on their own. */
public final class AuditChain {

    public static final String GENESIS = "0".repeat(64);
    public static final String HMAC = "HMAC-SHA256", SHA = "SHA-256";

    private AuditChain() {}

    /**
     * Every field is written as its length, a colon and its text, so no choice of values can make two different
     * entries produce the same string. Null and empty are told apart.
     */
    public static String canonical(String prevMac, long seq, Instant at, String actor, String action, String targetType,
                                   String targetId, String detail, String remoteAddr) {
        StringBuilder b = new StringBuilder();
        for (String f : new String[]{prevMac, Long.toString(seq), at.toString(), actor, action, targetType, targetId, detail, remoteAddr}) {
            if (f == null) b.append("-;");
            else b.append(f.length()).append(':').append(f).append(';');
        }
        return b.toString();
    }

    public static String mac(byte[] key, String canonical) {
        byte[] data = canonical.getBytes(StandardCharsets.UTF_8);
        try {
            if (key == null) return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(data));
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(key, "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal(data));
        } catch (NoSuchAlgorithmException | java.security.InvalidKeyException e) {
            throw new IllegalStateException(e);
        }
    }

    public static String algorithm(byte[] key) { return key == null ? SHA : HMAC; }

    public static String sha256(String text) {
        return mac(null, text);
    }
}
