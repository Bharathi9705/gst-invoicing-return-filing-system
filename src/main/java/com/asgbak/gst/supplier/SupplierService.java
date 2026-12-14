package com.asgbak.gst.supplier;

import com.asgbak.gst.common.ApiException;
import com.asgbak.gst.common.Db;
import com.asgbak.gst.common.States;
import com.asgbak.gst.gstin.GstinService;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;

@Service
public class SupplierService {
    private static final Pattern PHONE = Pattern.compile("^[0-9+\\-\\s]{7,20}$");
    private static final Pattern EMAIL = Pattern.compile("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$");

    public record SupplierRequest(Long clientId, String name, String gstin, String stateCode, String address,
                                  String contactName, String contactPhone, String contactEmail, String status) {
    }

    private static final String SELECT =
            "SELECT s.supplier_id, s.client_id, c.business_name client_name, s.name, s.gstin, s.state_code, "
            + "s.address, s.contact_name, s.contact_phone, s.contact_email, s.status, "
            + "TO_CHAR(s.created_on,'DD-MM-YYYY') created_on_s, "
            + "(SELECT COUNT(*) FROM purchase p WHERE p.supplier_id = s.supplier_id) purchase_count "
            + "FROM supplier s JOIN client c ON c.client_id = s.client_id";

    private final Db db;
    private final GstinService gstinService;

    public SupplierService(Db db, GstinService gstinService) {
        this.db = db;
        this.gstinService = gstinService;
    }

    public Map<String, Object> list(Long clientId, String q, String status, int page, int size) {
        StringBuilder where = new StringBuilder(" WHERE 1 = 1");
        List<Object> args = new ArrayList<>();
        if (clientId != null) {
            where.append(" AND s.client_id = ?");
            args.add(clientId);
        }
        if (q != null && !q.isBlank()) {
            where.append(" AND (UPPER(s.name) LIKE ? OR UPPER(s.gstin) LIKE ?)");
            String like = "%" + q.trim().toUpperCase() + "%";
            args.add(like);
            args.add(like);
        }
        if (status != null && !status.isBlank()) {
            where.append(" AND s.status = ?");
            args.add(status.toUpperCase());
        }
        int sz = Math.max(1, Math.min(size, 100));
        int pg = Math.max(1, page);
        long total = (long) Db.num(db.one("SELECT COUNT(*) total FROM supplier s" + where, args.toArray()).get("total"));
        List<Object> pageArgs = new ArrayList<>(args);
        pageArgs.add((pg - 1) * sz);
        pageArgs.add(sz);
        List<Map<String, Object>> rows = db.list(
                SELECT + where + " ORDER BY c.business_name, s.name OFFSET ? ROWS FETCH NEXT ? ROWS ONLY",
                pageArgs.toArray());
        return Db.map("rows", rows, "total", total, "page", pg, "size", sz, "pages", (total + sz - 1) / sz);
    }

    public Map<String, Object> get(long id) {
        Map<String, Object> row = db.one(SELECT + " WHERE s.supplier_id = ?", id);
        if (row == null) {
            throw ApiException.notFound("Supplier not found");
        }
        return row;
    }

    private static String trimOrNull(String s) {
        return (s == null || s.isBlank()) ? null : s.trim();
    }

    private record Clean(long clientId, String name, String gstin, String state, String address, String contact,
                         String phone, String email, String status) {
    }

    private Clean clean(SupplierRequest r) {
        if (r.clientId() == null || db.one("SELECT 1 x FROM client WHERE client_id = ?", r.clientId()) == null) {
            throw ApiException.bad("Select the client this supplier belongs to");
        }
        String name = trimOrNull(r.name());
        if (name == null || name.length() > 150) {
            throw ApiException.bad("Supplier name is required (max 150 characters)");
        }
        String gstin = r.gstin() == null ? "" : r.gstin().trim().toUpperCase();
        String err = gstinService.explain(gstin);
        if (err != null) {
            throw ApiException.bad("Invalid GSTIN: " + err);
        }
        if (r.stateCode() == null || !States.MAP.containsKey(r.stateCode())) {
            throw ApiException.bad("Select a valid state");
        }
        if (!gstin.startsWith(r.stateCode())) {
            throw ApiException.bad("The first 2 digits of the GSTIN must match the selected state code");
        }
        String phone = trimOrNull(r.contactPhone());
        if (phone != null && !PHONE.matcher(phone).matches()) {
            throw ApiException.bad("Enter a valid phone number");
        }
        String email = trimOrNull(r.contactEmail());
        if (email != null && !EMAIL.matcher(email).matches()) {
            throw ApiException.bad("Enter a valid email address");
        }
        String status = r.status() == null || r.status().isBlank() ? "ACTIVE" : r.status().trim().toUpperCase();
        if (!status.equals("ACTIVE") && !status.equals("INACTIVE")) {
            throw ApiException.bad("Status must be ACTIVE or INACTIVE");
        }
        return new Clean(r.clientId(), name, gstin, r.stateCode(), trimOrNull(r.address()), trimOrNull(r.contactName()),
                phone, email, status);
    }

    public Map<String, Object> create(SupplierRequest r) {
        Clean c = clean(r);
        try {
            db.update("INSERT INTO supplier (client_id, name, gstin, state_code, address, contact_name, "
                    + "contact_phone, contact_email, status) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)",
                    c.clientId(), c.name(), c.gstin(), c.state(), Db.str(c.address()), Db.str(c.contact()),
                    Db.str(c.phone()), Db.str(c.email()), c.status());
        } catch (DuplicateKeyException e) {
            throw ApiException.bad("This client already has a supplier with that GSTIN");
        }
        return Db.map("message", "Supplier added");
    }

    public Map<String, Object> update(long id, SupplierRequest r) {
        get(id);
        Clean c = clean(r);
        try {
            db.update("UPDATE supplier SET client_id = ?, name = ?, gstin = ?, state_code = ?, address = ?, "
                    + "contact_name = ?, contact_phone = ?, contact_email = ?, status = ? WHERE supplier_id = ?",
                    c.clientId(), c.name(), c.gstin(), c.state(), Db.str(c.address()), Db.str(c.contact()),
                    Db.str(c.phone()), Db.str(c.email()), c.status(), id);
        } catch (DuplicateKeyException e) {
            throw ApiException.bad("This client already has a supplier with that GSTIN");
        }
        return Db.map("message", "Supplier updated");
    }
}
