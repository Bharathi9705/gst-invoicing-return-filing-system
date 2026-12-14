package com.asgbak.gst.common;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.StringJoiner;

/** Builds CSV bytes (UTF-8 with BOM so Excel opens it correctly). */
public final class Csv {
    private Csv() {
    }

    public static byte[] build(List<String> header, List<List<Object>> rows) {
        StringBuilder sb = new StringBuilder("\uFEFF");
        sb.append(line(new ArrayList<Object>(header)));
        for (List<Object> r : rows) {
            sb.append(line(r));
        }
        return sb.toString().getBytes(StandardCharsets.UTF_8);
    }

    private static String line(List<Object> cells) {
        StringJoiner j = new StringJoiner(",");
        for (Object c : cells) {
            j.add(escape(c));
        }
        return j + "\r\n";
    }

    private static String escape(Object c) {
        String s = c == null ? "" : (c instanceof BigDecimal bd ? bd.toPlainString() : String.valueOf(c));
        if (s.contains(",") || s.contains("\"") || s.contains("\n") || s.contains("\r")) {
            return "\"" + s.replace("\"", "\"\"") + "\"";
        }
        return s;
    }
}
