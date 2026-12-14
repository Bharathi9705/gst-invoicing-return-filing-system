package com.asgbak.gst.invoice;

import com.asgbak.gst.common.AmountInWords;
import com.asgbak.gst.common.ApiException;
import com.asgbak.gst.common.Db;
import com.asgbak.gst.common.States;
import com.asgbak.gst.meta.MetaController;
import java.math.BigDecimal;
import java.sql.PreparedStatement;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import org.springframework.jdbc.core.CallableStatementCallback;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class InvoiceService {
    private static final Pattern DATE = Pattern.compile("^\\d{4}-\\d{2}-\\d{2}$");

    public record ItemRequest(Long productId, BigDecimal qty) {
    }

    public record InvoiceRequest(Long customerId, String placeOfSupply, List<ItemRequest> items) {
    }

    private final Db db;

    public InvoiceService(Db db) {
        this.db = db;
    }

    public List<Map<String, Object>> search(String q, String from, String to) {
        StringBuilder sql = new StringBuilder(
                "SELECT i.invoice_id, i.inv_no, TO_CHAR(i.inv_date,'DD-MM-YYYY') inv_date_s, c.name, c.gstin, "
                + "i.place_of_supply, i.taxable_total, i.cgst, i.sgst, i.igst, i.grand_total "
                + "FROM invoice i JOIN customer c ON c.customer_id = i.customer_id WHERE 1 = 1");
        List<Object> args = new ArrayList<>();
        if (q != null && !q.isBlank()) {
            sql.append(" AND (UPPER(i.inv_no) LIKE ? OR UPPER(c.name) LIKE ?)");
            String like = "%" + q.trim().toUpperCase() + "%";
            args.add(like);
            args.add(like);
        }
        if (from != null && DATE.matcher(from).matches()) {
            sql.append(" AND i.inv_date >= TO_DATE(?, 'YYYY-MM-DD')");
            args.add(from);
        }
        if (to != null && DATE.matcher(to).matches()) {
            sql.append(" AND i.inv_date < TO_DATE(?, 'YYYY-MM-DD') + 1");
            args.add(to);
        }
        sql.append(" ORDER BY i.invoice_id DESC");
        return db.list(sql.toString(), args.toArray());
    }

    public Map<String, Object> totals(List<Map<String, Object>> rows) {
        double taxable = 0;
        double tax = 0;
        double grand = 0;
        for (Map<String, Object> r : rows) {
            taxable += Db.num(r.get("taxable_total"));
            tax += Db.num(r.get("cgst")) + Db.num(r.get("sgst")) + Db.num(r.get("igst"));
            grand += Db.num(r.get("grand_total"));
        }
        return Db.map("count", rows.size(), "taxable", taxable, "tax", tax, "grand", grand);
    }

    /** Inserts the invoice and its items, then lets Oracle (PL/SQL) calculate the GST. */
    @Transactional
    public long create(InvoiceRequest r) {
        if (r.customerId() == null) {
            throw ApiException.bad("Select a customer");
        }
        if (r.items() == null || r.items().isEmpty()) {
            throw ApiException.bad("Add at least one item");
        }
        for (ItemRequest it : r.items()) {
            if (it.productId() == null || it.qty() == null || it.qty().signum() <= 0) {
                throw ApiException.bad("Every item needs a product and a quantity greater than 0");
            }
        }
        Map<String, Object> cust = db.one("SELECT state_code FROM customer WHERE customer_id = ?", r.customerId());
        if (cust == null) {
            throw ApiException.notFound("Customer not found");
        }
        String pos = (r.placeOfSupply() == null || r.placeOfSupply().isBlank())
                ? (String) cust.get("state_code") : r.placeOfSupply();
        if (!States.MAP.containsKey(pos)) {
            throw ApiException.bad("Invalid place of supply");
        }

        final long customerId = r.customerId();
        final String placeOfSupply = pos;
        KeyHolder keys = new GeneratedKeyHolder();
        db.jdbc().update(con -> {
            PreparedStatement ps = con.prepareStatement(
                    "INSERT INTO invoice (customer_id, place_of_supply) VALUES (?, ?)",
                    new String[] {"INVOICE_ID"});
            ps.setLong(1, customerId);
            ps.setString(2, placeOfSupply);
            return ps;
        }, keys);

        Number key = null;
        if (keys.getKeys() != null) {
            for (Object v : keys.getKeys().values()) {
                if (v instanceof Number n) {
                    key = n;
                    break;
                }
            }
        }
        if (key == null) {
            throw new IllegalStateException("Could not read the new invoice id");
        }
        final long invoiceId = key.longValue();

        for (ItemRequest it : r.items()) {
            int n = db.update(
                    "INSERT INTO invoice_item (invoice_id, product_id, qty, rate, gst_rate) "
                    + "SELECT ?, product_id, ?, unit_price, gst_rate FROM product WHERE product_id = ?",
                    invoiceId, it.qty(), it.productId());
            if (n == 0) {
                throw ApiException.notFound("Product " + it.productId() + " not found");
            }
        }

        // PL/SQL does the tax calculation (CGST+SGST for same state, IGST otherwise)
        db.jdbc().execute("{call calc_invoice_tax(?)}", (CallableStatementCallback<Object>) cs -> {
            cs.setLong(1, invoiceId);
            cs.execute();
            return null;
        });
        return invoiceId;
    }

    public Map<String, Object> detail(long id) {
        Map<String, Object> inv = db.one(
                "SELECT i.invoice_id, i.inv_no, TO_CHAR(i.inv_date,'DD-MM-YYYY') inv_date_s, "
                + "i.place_of_supply, i.taxable_total, i.cgst, i.sgst, i.igst, i.grand_total, "
                + "c.name cust_name, c.gstin cust_gstin, c.address cust_address, c.state_code cust_state "
                + "FROM invoice i JOIN customer c ON c.customer_id = i.customer_id WHERE i.invoice_id = ?", id);
        if (inv == null) {
            throw ApiException.notFound("Invoice not found");
        }
        List<Map<String, Object>> items = db.list(
                "SELECT it.item_id, p.name, p.hsn_code, it.qty, it.rate, it.gst_rate, it.taxable_value, "
                + "it.cgst, it.sgst, it.igst FROM invoice_item it "
                + "JOIN product p ON p.product_id = it.product_id WHERE it.invoice_id = ? ORDER BY it.item_id", id);
        Map<String, Object> business = db.one("SELECT * FROM business WHERE business_id = 1");
        boolean intra = business.get("state_code").equals(inv.get("place_of_supply"));
        return Db.map("invoice", inv, "items", items, "business", business, "intra", intra,
                "amountInWords", AmountInWords.of((BigDecimal) inv.get("grand_total")),
                "bank", MetaController.BANK);
    }
}
