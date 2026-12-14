package com.asgbak.gst.audit;

import com.asgbak.gst.common.Db;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.springframework.dao.DataAccessException;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Shows rows written by the Oracle audit triggers and the PL/SQL error log. */
@RestController
@RequestMapping("/api/audit")
public class AuditController {
    private final Db db;

    public AuditController(Db db) {
        this.db = db;
    }

    @GetMapping
    public Map<String, Object> audit(@RequestParam(name = "table", required = false) String table) {
        String t = table == null ? "" : table.trim().toUpperCase();
        StringBuilder sql = new StringBuilder(
                "SELECT audit_id, table_name, action, record_id, old_values, new_values, changed_by, "
                + "TO_CHAR(changed_on,'DD-MM-YYYY HH24:MI:SS') changed_on_s FROM audit_log");
        List<Object> args = new ArrayList<>();
        if (t.equals("INVOICE") || t.equals("PRODUCT") || t.equals("PURCHASE")) {
            sql.append(" WHERE table_name = ?");
            args.add(t);
        }
        sql.append(" ORDER BY audit_id DESC FETCH FIRST 100 ROWS ONLY");
        try {
            List<Map<String, Object>> rows = db.list(sql.toString(), args.toArray());
            List<Map<String, Object>> errors = db.list(
                    "SELECT source, message, TO_CHAR(logged_on,'DD-MM-YYYY HH24:MI:SS') logged_on_s "
                    + "FROM error_log ORDER BY error_id DESC FETCH FIRST 10 ROWS ONLY");
            return Db.map("rows", rows, "errors", errors, "warning", null);
        } catch (DataAccessException e) {
            return Db.map("rows", List.of(), "errors", List.of(),
                    "warning", "Audit tables not found. Run sql/04_advanced.sql first.");
        }
    }
}
