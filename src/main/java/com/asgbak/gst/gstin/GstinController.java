package com.asgbak.gst.gstin;

import com.asgbak.gst.common.Db;
import java.util.List;
import java.util.Map;
import org.springframework.dao.DataAccessException;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/gstin")
public class GstinController {
    private static final String NOTE =
            "Format and check-digit validation only. This does not verify official GST registration status.";

    private final GstinService service;
    private final Db db;

    public GstinController(GstinService service, Db db) {
        this.service = service;
        this.db = db;
    }

    @GetMapping("/validate")
    public Map<String, Object> validate(@RequestParam(name = "gstin", required = false) String gstin) {
        String g = gstin == null ? "" : gstin.trim().toUpperCase();
        String err = service.explain(g);
        return Db.map("gstin", g, "valid", err == null,
                "message", err == null ? "GSTIN format and check digit are valid" : err, "note", NOTE);
    }

    /** All GSTINs stored for clients and customers, each checked by the Oracle package. */
    @GetMapping("/register")
    public Map<String, Object> register() {
        try {
            List<Map<String, Object>> rows = db.list(
                    "SELECT source, ref_id, name, gstin, state_code, gst_pkg.is_valid_gstin(gstin) valid, "
                    + "gst_pkg.gstin_error(gstin) message FROM ("
                    + "SELECT 'CLIENT' source, client_id ref_id, business_name name, gstin, state_code FROM client "
                    + "UNION ALL "
                    + "SELECT 'CUSTOMER', customer_id, name, gstin, state_code FROM customer WHERE gstin IS NOT NULL) "
                    + "ORDER BY source, ref_id FETCH FIRST 500 ROWS ONLY");
            return Db.map("rows", rows, "warning", null, "note", NOTE);
        } catch (DataAccessException e) {
            return Db.map("rows", List.of(), "note", NOTE,
                    "warning", "Run sql/05_multiclient.sql and sql/06_gst_pkg_v2.sql first.");
        }
    }
}
