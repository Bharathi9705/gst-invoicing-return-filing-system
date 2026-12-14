package com.asgbak.gst.party;

import com.asgbak.gst.common.ApiException;
import com.asgbak.gst.common.Db;
import com.asgbak.gst.common.States;
import com.asgbak.gst.gstin.GstinService;
import java.util.List;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/customers")
public class CustomerController {

    public record CustomerRequest(String name, String gstin, String stateCode, String address) {
    }

    private final Db db;
    private final GstinService gstinService;

    public CustomerController(Db db, GstinService gstinService) {
        this.db = db;
        this.gstinService = gstinService;
    }

    @GetMapping
    public List<Map<String, Object>> list() {
        return db.list("SELECT customer_id, name, gstin, state_code, address FROM customer ORDER BY customer_id");
    }

    @PostMapping
    public Map<String, Object> create(@RequestBody CustomerRequest r) {
        if (r.name() == null || r.name().isBlank()) {
            throw ApiException.bad("Customer name is required");
        }
        if (r.stateCode() == null || !States.MAP.containsKey(r.stateCode())) {
            throw ApiException.bad("Select a valid state");
        }
        String gstin = (r.gstin() == null || r.gstin().isBlank()) ? null : r.gstin().trim().toUpperCase();
        if (gstin != null) {
            if (!gstinService.isValid(gstin)) {
                throw ApiException.bad("Invalid GSTIN: wrong format or check digit");
            }
            if (!gstin.substring(0, 2).equals(r.stateCode())) {
                throw ApiException.bad("First 2 digits of GSTIN must match the selected state code");
            }
        }
        String address = r.address() == null ? null : r.address().trim();
        db.update("INSERT INTO customer (name, gstin, state_code, address) VALUES (?, ?, ?, ?)",
                r.name().trim(), Db.str(gstin), r.stateCode(), Db.str(address));
        return Db.map("message", "Customer added");
    }
}
