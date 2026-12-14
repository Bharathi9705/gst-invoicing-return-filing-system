package com.asgbak.gst.dashboard;

import com.asgbak.gst.common.Db;
import java.util.List;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Client portfolio numbers for the dashboard compliance overview (real data from the client table). */
@RestController
@RequestMapping("/api/client-summary")
public class ClientSummaryController {
    private final Db db;

    public ClientSummaryController(Db db) {
        this.db = db;
    }

    @GetMapping
    public Map<String, Object> summary() {
        Map<String, Object> t = db.one("SELECT COUNT(*) total, "
                + "NVL(SUM(CASE WHEN status = 'ACTIVE' THEN 1 ELSE 0 END), 0) active, "
                + "NVL(SUM(CASE WHEN status = 'INACTIVE' THEN 1 ELSE 0 END), 0) inactive FROM client");
        Map<String, Object> idle = db.one("SELECT COUNT(*) c FROM client c WHERE c.status = 'ACTIVE' "
                + "AND NOT EXISTS (SELECT 1 FROM invoice i WHERE i.client_id = c.client_id) "
                + "AND NOT EXISTS (SELECT 1 FROM purchase p WHERE p.client_id = c.client_id)");
        List<Map<String, Object>> states = db.list("SELECT state_code, COUNT(*) cnt FROM client "
                + "GROUP BY state_code ORDER BY COUNT(*) DESC, state_code FETCH FIRST 5 ROWS ONLY");
        return Db.map("total", t.get("total"), "active", t.get("active"), "inactive", t.get("inactive"),
                "noActivity", idle.get("c"), "topStates", states);
    }
}
