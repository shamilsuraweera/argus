package lk.argus.api.vector;

import java.util.List;
import java.util.regex.Pattern;
import lk.argus.api.persistence.VectorProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

/**
 * Reports on the vector indexes and rebuilds them. An IVF index fixes its centroids when it is built, so after the
 * data has grown or changed a great deal a rebuild re-centres it and restores recall.
 */
@Service
public class VectorIndexService {

    public record IndexInfo(String table, String name, String status, long rows) {}

    public record Status(boolean approximateSearch, int targetAccuracy, List<IndexInfo> indexes) {}

    private static final Logger log = LoggerFactory.getLogger(VectorIndexService.class);
    private static final Pattern IDENTIFIER = Pattern.compile("[A-Z][A-Z0-9_$#]*");

    private final JdbcClient jdbc;
    private final VectorProperties props;

    public VectorIndexService(JdbcClient jdbc, VectorProperties props) {
        this.jdbc = jdbc;
        this.props = props;
    }

    public Status status() {
        return new Status(props.approximate(), props.targetAccuracy(), indexes());
    }

    private List<IndexInfo> indexes() {
        return jdbc.sql("SELECT table_name, index_name, status FROM user_indexes WHERE index_type = 'VECTOR' ORDER BY table_name, index_name")
                .query((rs, i) -> new String[]{rs.getString(1), rs.getString(2), rs.getString(3)}).list().stream()
                .map(r -> new IndexInfo(r[0], r[1], r[2], count(r[0]))).toList();
    }

    private long count(String table) {
        if (!IDENTIFIER.matcher(table).matches()) return -1; // names come from the data dictionary; never build SQL from anything else
        return jdbc.sql("SELECT COUNT(*) FROM " + table).query(Long.class).single();
    }

    /** Rebuilds every vector index. Blocks until done. */
    public Status rebuild() {
        for (IndexInfo ix : indexes()) {
            if (!IDENTIFIER.matcher(ix.name()).matches()) continue;
            long t0 = System.nanoTime();
            jdbc.sql("BEGIN DBMS_VECTOR.REBUILD_INDEX(:name); END;").param("name", ix.name()).update(); // ALTER INDEX cannot rebuild a vector index (ORA-51926)
            log.info("Rebuilt vector index {} ({} rows) in {} ms", ix.name(), ix.rows(), (System.nanoTime() - t0) / 1_000_000);
        }
        return status();
    }
}
