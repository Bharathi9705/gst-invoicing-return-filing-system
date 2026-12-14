package com.asgbak.gst.client;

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

/** SME clients managed by the CA firm. */
@Service
public class ClientService {
    private static final Pattern PHONE = Pattern.compile("^[0-9+\\-\\s]{7,20}$");
    private static final Pattern EMAIL = Pattern.compile("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$");

    public record ClientRequest(String businessName, String gstin, String stateCode, String address,
                                String contactName, String contactPhone, String contactEmail, String status) {
    }

    private static final String SELECT =
            "SELECT c.client_id, c.business_name, c.gstin, c.state_code, c.address, c.contact_name, "
            + "c.contact_phone, c.contact_email, c.status, TO_CHAR(c.created_on,'DD-MM-YYYY') created_on_s, "
            + "(SELECT COUNT(*) FROM invoice i WHERE i.client_id = c.client_id) invoice_count, "
            + "(SELECT COUNT(*) FROM purchase p WHERE p.client_id = c.client_id) purchase_count, "
            + "(SELECT NVL(SUM(i.cgst + i.sgst + i.igst), 0) FROM invoice i WHERE i.client_id = c.client_id) output_tax, "
            + "(SELECT NVL(SUM(p.cgst + p.sgst + p.igst), 0) FROM purchase p WHERE p.client_id = c.client_id) itc "
            + "FROM client c";

    private final Db db;
    private final GstinService gstinService;

    public ClientService(Db db, GstinService gstinService) {
        this.db = db;
        this.gstinService = gstinService;
    }

    public Map<String, Object> list(String q, String state, String status, int page, int size) {
        StringBuilder where = new StringBuilder(" WHERE 1 = 1");
        List<Object> args = new ArrayList<>();
        if (q != null && !q.isBlank()) {
            where.append(" AND (UPPER(c.business_name) LIKE ? OR UPPER(c.gstin) LIKE ?)");
            String like = "%" + q.trim().toUpperCase() + "%";
            args.add(like);
            args.add(like);
        }
        if (state != null && !state.isBlank()) {
            where.append(" AND c.state_code = ?");
            args.add(state);
        }
        if (status != null && !status.isBlank()) {
            where.append(" AND c.status = ?");
            args.add(status.toUpperCase());
        }
        int sz = Math.max(1, Math.min(size, 100));
        int pg = Math.max(1, page);

        Map<String, Object> cnt = db.one("SELECT COUNT(*) total FROM client c" + where, args.toArray());
        long total = (long) Db.num(cnt.get("total"));

        List<Object> pageArgs = new ArrayList<>(args);
        pageArgs.add((pg - 1) * sz);
        pageArgs.add(sz);
        List<Map<String, Object>> rows = db.list(
                SELECT + where + " ORDER BY c.client_id OFFSET ? ROWS FETCH NEXT ? ROWS ONLY", pageArgs.toArray());
        return Db.map("rows", rows, "total", total, "page", pg, "size", sz, "pages", (total + sz - 1) / sz);
    }

    public Map<String, Object> get(long id) {
        Map<String, Object> row = db.one(SELECT + " WHERE c.client_id = ?", id);
        if (row == null) {
            throw ApiException.notFound("Client not found");
        }
        return row;
    }

    private record Clean(String name, String gstin, String state, String address, String contact,
                         String phone, String email, String status) {
    }

    private static String trimOrNull(String s) {
        return (s == null || s.isBlank()) ? null : s.trim();
    }

    private Clean clean(ClientRequest r) {
        String name = trimOrNull(r.businessName());
        if (name == null) {
            throw ApiException.bad("Business name is required");
        }
        if (name.length() > 150) {
            throw ApiException.bad("Business name is too long (max 150 characters)");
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
        return new Clean(name, gstin, r.stateCode(), trimOrNull(r.address()), trimOrNull(r.contactName()),
                phone, email, status);
    }

    public Map<String, Object> create(ClientRequest r) {
        Clean c = clean(r);
        try {
            db.update("INSERT INTO client (business_name, gstin, state_code, address, contact_name, "
                    + "contact_phone, contact_email, status) VALUES (?, ?, ?, ?, ?, ?, ?, ?)",
                    c.name(), c.gstin(), c.state(), Db.str(c.address()), Db.str(c.contact()),
                    Db.str(c.phone()), Db.str(c.email()), c.status());
        } catch (DuplicateKeyException e) {
            throw ApiException.bad("A client with this GSTIN is already registered");
        }
        Map<String, Object> row = db.one("SELECT client_id FROM client WHERE gstin = ?", c.gstin());
        return Db.map("message", "Client registered", "clientId", row.get("client_id"));
    }

    public Map<String, Object> update(long id, ClientRequest r) {
        get(id);
        Clean c = clean(r);
        try {
            db.update("UPDATE client SET business_name = ?, gstin = ?, state_code = ?, address = ?, "
                    + "contact_name = ?, contact_phone = ?, contact_email = ?, status = ? WHERE client_id = ?",
                    c.name(), c.gstin(), c.state(), Db.str(c.address()), Db.str(c.contact()),
                    Db.str(c.phone()), Db.str(c.email()), c.status(), id);
        } catch (DuplicateKeyException e) {
            throw ApiException.bad("Another client already uses this GSTIN");
        }
        return Db.map("message", "Client updated", "clientId", id);
    }
}
