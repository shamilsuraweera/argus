package lk.argus.api.audit;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * A fingerprint of a record that survives a trip through the database: object keys are sorted and numbers are
 * normalised (53966 and 53966.00 are the same), so the same content always gives the same hash.
 */
public final class Canonical {

    private Canonical() {}

    public static String sha256(JsonMapper json, Object value) {
        StringBuilder b = new StringBuilder();
        write(json, json.valueToTree(value), b);
        return AuditChain.sha256(b.toString());
    }

    private static void write(JsonMapper json, JsonNode n, StringBuilder b) {
        if (n == null || n.isNull()) b.append("null");
        else if (n.isObject()) {
            var names = new ArrayList<String>(n.propertyNames());
            Collections.sort(names);
            b.append('{');
            for (String name : names) {
                b.append(json.writeValueAsString(name)).append(':');
                write(json, n.get(name), b);
                b.append(',');
            }
            b.append('}');
        } else if (n.isArray()) {
            b.append('[');
            for (JsonNode e : n) { write(json, e, b); b.append(','); }
            b.append(']');
        } else if (n.isNumber()) {
            BigDecimal d = n.decimalValue().stripTrailingZeros();
            b.append(d.signum() == 0 ? "0" : d.toPlainString());
        } else b.append(json.writeValueAsString(n.asString()));
    }
}
