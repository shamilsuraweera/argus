package lk.argus.api.persistence;

import java.nio.ByteBuffer;
import java.util.UUID;

/** Converts between Java UUIDs and Oracle RAW(16). */
public final class Ids {
    private Ids() {}

    public static byte[] toBytes(UUID id) {
        return ByteBuffer.allocate(16).putLong(id.getMostSignificantBits()).putLong(id.getLeastSignificantBits()).array();
    }

    public static UUID fromBytes(byte[] bytes) {
        if (bytes == null) return null;
        ByteBuffer b = ByteBuffer.wrap(bytes);
        return new UUID(b.getLong(), b.getLong());
    }
}
