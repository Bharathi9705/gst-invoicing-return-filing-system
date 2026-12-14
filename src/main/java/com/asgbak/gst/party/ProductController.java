package com.asgbak.gst.party;

import com.asgbak.gst.common.ApiException;
import com.asgbak.gst.common.Db;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/products")
public class ProductController {

    public record ProductRequest(String name, String hsnCode, BigDecimal unitPrice, BigDecimal gstRate) {
    }

    public record PriceRequest(BigDecimal unitPrice, BigDecimal gstRate) {
    }

    private final Db db;

    public ProductController(Db db) {
        this.db = db;
    }

    @GetMapping
    public List<Map<String, Object>> list() {
        return db.list("SELECT product_id, name, hsn_code, unit_price, gst_rate FROM product ORDER BY product_id");
    }

    private static void checkAmounts(BigDecimal price, BigDecimal rate) {
        if (price == null || price.signum() < 0) {
            throw ApiException.bad("Unit price must be 0 or more");
        }
        if (rate == null || rate.signum() < 0 || rate.compareTo(BigDecimal.valueOf(100)) > 0) {
            throw ApiException.bad("GST rate must be between 0 and 100");
        }
    }

    @PostMapping
    public Map<String, Object> create(@RequestBody ProductRequest r) {
        if (r.name() == null || r.name().isBlank() || r.hsnCode() == null || r.hsnCode().isBlank()) {
            throw ApiException.bad("Name and HSN code are required");
        }
        checkAmounts(r.unitPrice(), r.gstRate());
        db.update("INSERT INTO product (name, hsn_code, unit_price, gst_rate) VALUES (?, ?, ?, ?)",
                r.name().trim(), r.hsnCode().trim(), r.unitPrice(), r.gstRate());
        return Db.map("message", "Product added");
    }

    /** Price / rate change. The Oracle trigger trg_product_audit records old and new values. */
    @PutMapping("/{id}")
    public Map<String, Object> update(@PathVariable("id") long id, @RequestBody PriceRequest r) {
        checkAmounts(r.unitPrice(), r.gstRate());
        int n = db.update("UPDATE product SET unit_price = ?, gst_rate = ? WHERE product_id = ?",
                r.unitPrice(), r.gstRate(), id);
        if (n == 0) {
            throw ApiException.notFound("Product not found");
        }
        return Db.map("message",
                "Product updated. Old invoices keep their old price/rate; the change is in the audit log.");
    }
}
