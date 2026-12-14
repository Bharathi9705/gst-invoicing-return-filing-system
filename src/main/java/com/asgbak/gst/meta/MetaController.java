package com.asgbak.gst.meta;

import com.asgbak.gst.common.Db;
import com.asgbak.gst.common.States;
import com.asgbak.gst.settings.SettingsService;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api")
public class MetaController {
    public static final Map<String, Object> BANK = Db.map(
            "bank", "State Bank of India (sample)",
            "account", "XXXXXXXX1234 (sample)",
            "ifsc", "SBIN0000000 (sample)",
            "branch", "Coimbatore");

    private final Db db;
    private final SettingsService settings;

    public MetaController(Db db, SettingsService settings) {
        this.db = db;
        this.settings = settings;
    }

    /** Business, state list and bank details: loaded once by every page. */
    @GetMapping("/meta")
    public Map<String, Object> meta() {
        return Db.map("business", db.one("SELECT * FROM business WHERE business_id = 1"),
                "states", States.asList(), "bank", BANK, "firmName", settings.firmName());
    }

    /** Quick check that the API can reach Oracle. */
    @GetMapping("/health")
    public Map<String, Object> health() {
        Map<String, Object> row = db.one(
                "SELECT USER AS db_user, (SELECT name FROM business WHERE business_id = 1) AS business FROM dual");
        return Db.map("status", "UP", "dbUser", row.get("db_user"), "business", row.get("business"));
    }
}
