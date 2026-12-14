package com.asgbak.gst.client;

import com.asgbak.gst.common.Db;
import java.util.List;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Client drop-down list used by the supplier, ITC, filing and report pages. */
@RestController
@RequestMapping("/api/client-options")
public class ClientLookupController {
    private final Db db;

    public ClientLookupController(Db db) {
        this.db = db;
    }

    @GetMapping
    public List<Map<String, Object>> options() {
        return db.list("SELECT client_id id, business_name name, gstin FROM client "
                + "WHERE status = 'ACTIVE' ORDER BY business_name FETCH FIRST 500 ROWS ONLY");
    }
}
