package com.asgbak.gst.search;

import com.asgbak.gst.common.Db;
import java.util.List;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Global search box in the top bar: clients, customers and invoices. */
@RestController
@RequestMapping("/api/search")
public class SearchController {
    private final Db db;

    public SearchController(Db db) {
        this.db = db;
    }

    @GetMapping
    public Map<String, Object> search(@RequestParam(name = "q", required = false) String q) {
        String term = q == null ? "" : q.trim();
        if (term.length() < 2) {
            return Db.map("clients", List.of(), "customers", List.of(), "invoices", List.of());
        }
        String like = "%" + term.toUpperCase() + "%";
        return Db.map(
                "clients", db.list("SELECT client_id id, business_name title, gstin subtitle FROM client "
                        + "WHERE UPPER(business_name) LIKE ? OR UPPER(gstin) LIKE ? ORDER BY business_name "
                        + "FETCH FIRST 5 ROWS ONLY", like, like),
                "customers", db.list("SELECT customer_id id, name title, NVL(gstin, 'Unregistered') subtitle "
                        + "FROM customer WHERE UPPER(name) LIKE ? OR UPPER(gstin) LIKE ? ORDER BY name "
                        + "FETCH FIRST 5 ROWS ONLY", like, like),
                "invoices", db.list("SELECT i.invoice_id id, i.inv_no title, c.name subtitle FROM invoice i "
                        + "JOIN customer c ON c.customer_id = i.customer_id "
                        + "WHERE UPPER(i.inv_no) LIKE ? OR UPPER(c.name) LIKE ? ORDER BY i.invoice_id DESC "
                        + "FETCH FIRST 5 ROWS ONLY", like, like));
    }
}
