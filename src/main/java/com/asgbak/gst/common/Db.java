package com.asgbak.gst.common;

import java.sql.ResultSetMetaData;
import java.sql.Types;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.SqlParameterValue;
import org.springframework.stereotype.Component;

/** Thin helper over JdbcTemplate: rows come back as maps with lower-case column names. */
@Component
public class Db {

    private static final RowMapper<Map<String, Object>> MAPPER = (rs, rowNum) -> {
        ResultSetMetaData md = rs.getMetaData();
        Map<String, Object> row = new LinkedHashMap<>();
        for (int c = 1; c <= md.getColumnCount(); c++) {
            row.put(md.getColumnLabel(c).toLowerCase(), rs.getObject(c));
        }
        return row;
    };

    private final JdbcTemplate jdbc;

    public Db(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public JdbcTemplate jdbc() {
        return jdbc;
    }

    public List<Map<String, Object>> list(String sql, Object... args) {
        return jdbc.query(sql, MAPPER, args);
    }

    public Map<String, Object> one(String sql, Object... args) {
        List<Map<String, Object>> rows = list(sql, args);
        return rows.isEmpty() ? null : rows.get(0);
    }

    public int update(String sql, Object... args) {
        return jdbc.update(sql, args);
    }

    /** A VARCHAR parameter that may be null (Oracle needs the type for setNull). */
    public static Object str(String value) {
        return new SqlParameterValue(Types.VARCHAR, value);
    }

    public static double num(Object o) {
        return o == null ? 0 : ((Number) o).doubleValue();
    }

    /** Small helper to build JSON objects in insertion order: map("a", 1, "b", 2). */
    public static Map<String, Object> map(Object... kv) {
        if (kv.length % 2 != 0) {
            throw new IllegalArgumentException("map() needs key/value pairs");
        }
        Map<String, Object> m = new LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) {
            m.put((String) kv[i], kv[i + 1]);
        }
        return m;
    }
}
