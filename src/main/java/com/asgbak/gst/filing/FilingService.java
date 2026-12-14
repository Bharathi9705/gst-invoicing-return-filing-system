package com.asgbak.gst.filing;

import com.asgbak.gst.common.ApiException;
import com.asgbak.gst.common.Db;
import com.asgbak.gst.common.Periods;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.jdbc.core.CallableStatementCallback;
import org.springframework.stereotype.Service;

/**
 * Return filing status per client. The status is a record kept by the firm: nothing is submitted to the GST portal.
 * OVERDUE is derived by the Oracle view v_filing_status (not filed and past the due date).
 */
@Service
public class FilingService {
    private static final Set<String> STATUSES = Set.of("NOT_STARTED", "IN_PROGRESS", "PREPARED", "FILED");
    private static final Set<String> EFFECTIVE = Set.of("NOT_STARTED", "IN_PROGRESS", "PREPARED", "FILED", "OVERDUE");

    public record UpdateRequest(String status, String referenceNo, String remarks) {
    }

    private final Db db;

    public FilingService(Db db) {
        this.db = db;
    }

    private static void scope(StringBuilder where, List<Object> args, Long clientId, String period,
                              String status, String type, String q) {
        if (clientId != null) {
            where.append(" AND f.client_id = ?");
            args.add(clientId);
        }
        if (Periods.valid(period)) {
            where.append(" AND f.period = ?");
            args.add(period);
        }
        if (status != null && EFFECTIVE.contains(status.toUpperCase())) {
            where.append(" AND f.effective_status = ?");
            args.add(status.toUpperCase());
        }
        if (type != null && (type.equals("GSTR-1") || type.equals("GSTR-3B"))) {
            where.append(" AND f.return_type = ?");
            args.add(type);
        }
        if (q != null && !q.isBlank()) {
            where.append(" AND (UPPER(f.business_name) LIKE ? OR UPPER(f.gstin) LIKE ?)");
            String like = "%" + q.trim().toUpperCase() + "%";
            args.add(like);
            args.add(like);
        }
    }

    public Map<String, Object> list(Long clientId, String period, String status, String type, String q,
                                    int page, int size) {
        StringBuilder where = new StringBuilder(" WHERE 1 = 1");
        List<Object> args = new ArrayList<>();
        scope(where, args, clientId, period, status, type, q);
        int sz = Math.max(1, Math.min(size, 100));
        int pg = Math.max(1, page);
        long total = (long) Db.num(db.one("SELECT COUNT(*) total FROM v_filing_status f" + where, args.toArray()).get("total"));
        List<Object> pageArgs = new ArrayList<>(args);
        pageArgs.add((pg - 1) * sz);
        pageArgs.add(sz);
        List<Map<String, Object>> rows = db.list(
                "SELECT f.filing_id, f.client_id, f.business_name, f.gstin, f.return_type, f.period, f.due_date_s, "
                + "f.status, f.effective_status, f.days_left, f.filed_on_s, f.reference_no, f.remarks, "
                + "f.updated_by, f.updated_on_s FROM v_filing_status f" + where
                + " ORDER BY CASE WHEN f.effective_status = 'OVERDUE' THEN 0 ELSE 1 END, f.due_date, f.business_name, "
                + "f.return_type OFFSET ? ROWS FETCH NEXT ? ROWS ONLY", pageArgs.toArray());
        return Db.map("rows", rows, "total", total, "page", pg, "size", sz, "pages", (total + sz - 1) / sz);
    }

    /** Counts per effective status for a period (all periods when none is given). */
    public Map<String, Object> summary(String period) {
        String sql = "SELECT effective_status, COUNT(*) cnt FROM v_filing_status";
        List<Object> args = new ArrayList<>();
        if (Periods.valid(period)) {
            sql += " WHERE period = ?";
            args.add(period);
        }
        Map<String, Object> out = new LinkedHashMap<>();
        for (String s : List.of("NOT_STARTED", "IN_PROGRESS", "PREPARED", "FILED", "OVERDUE")) {
            out.put(s, 0L);
        }
        long total = 0;
        for (Map<String, Object> r : db.list(sql + " GROUP BY effective_status", args.toArray())) {
            long n = (long) Db.num(r.get("cnt"));
            out.put((String) r.get("effective_status"), n);
            total += n;
        }
        out.put("TOTAL", total);
        return out;
    }

    /** Clients with at least one return that is not filed and past its due date. */
    public List<Map<String, Object>> overdueClients(int limit) {
        return db.list(
                "SELECT c.client_id, c.business_name, c.gstin, COUNT(*) overdue_returns, "
                + "TO_CHAR(MIN(r.due_date), 'DD-MM-YYYY') oldest_due, TRUNC(SYSDATE) - TRUNC(MIN(r.due_date)) days_overdue "
                + "FROM client c JOIN return_filing r ON r.client_id = c.client_id "
                + "WHERE r.status <> 'FILED' AND r.due_date < TRUNC(SYSDATE) AND c.status = 'ACTIVE' "
                + "GROUP BY c.client_id, c.business_name, c.gstin "
                + "ORDER BY COUNT(*) DESC, MIN(r.due_date) FETCH FIRST ? ROWS ONLY", Math.max(1, Math.min(limit, 100)));
    }

    /** Filing status grouped by client. */
    public Map<String, Object> byClient(String period, String q, int page, int size) {
        StringBuilder where = new StringBuilder(" WHERE 1 = 1");
        List<Object> args = new ArrayList<>();
        scope(where, args, null, period, null, null, q);
        int sz = Math.max(1, Math.min(size, 100));
        int pg = Math.max(1, page);
        String grouped = "SELECT f.client_id, f.business_name, f.gstin, COUNT(*) total, "
                + "SUM(CASE WHEN f.effective_status = 'FILED' THEN 1 ELSE 0 END) filed, "
                + "SUM(CASE WHEN f.effective_status = 'OVERDUE' THEN 1 ELSE 0 END) overdue, "
                + "SUM(CASE WHEN f.effective_status IN ('NOT_STARTED', 'IN_PROGRESS', 'PREPARED') THEN 1 ELSE 0 END) pending "
                + "FROM v_filing_status f" + where + " GROUP BY f.client_id, f.business_name, f.gstin";
        long total = (long) Db.num(db.one("SELECT COUNT(*) total FROM (" + grouped + ")", args.toArray()).get("total"));
        List<Object> pageArgs = new ArrayList<>(args);
        pageArgs.add((pg - 1) * sz);
        pageArgs.add(sz);
        List<Map<String, Object>> rows = db.list(
                "SELECT * FROM (" + grouped + ") ORDER BY overdue DESC, business_name OFFSET ? ROWS FETCH NEXT ? ROWS ONLY",
                pageArgs.toArray());
        return Db.map("rows", rows, "total", total, "page", pg, "size", sz, "pages", (total + sz - 1) / sz);
    }

    /** Creates the GSTR-1 and GSTR-3B rows for every active client for a tax period (existing rows are kept). */
    public Map<String, Object> generate(String period) {
        if (!Periods.valid(period)) {
            throw ApiException.bad("Period must be in YYYY-MM format");
        }
        Map<String, Object> before = db.one("SELECT COUNT(*) c FROM return_filing WHERE period = ?", period);
        db.jdbc().execute("{call generate_filing_calendar(?)}", (CallableStatementCallback<Object>) cs -> {
            cs.setString(1, period);
            cs.execute();
            return null;
        });
        Map<String, Object> after = db.one("SELECT COUNT(*) c FROM return_filing WHERE period = ?", period);
        long created = (long) Db.num(after.get("c")) - (long) Db.num(before.get("c"));
        return Db.map("created", created, "message", created + " filing record(s) created for " + period);
    }

    public Map<String, Object> update(long id, UpdateRequest r, String username) {
        String status = r.status() == null ? "" : r.status().trim().toUpperCase();
        if (!STATUSES.contains(status)) {
            throw ApiException.bad("Status must be one of NOT_STARTED, IN_PROGRESS, PREPARED, FILED");
        }
        String ref = r.referenceNo() == null || r.referenceNo().isBlank() ? null : r.referenceNo().trim();
        String remarks = r.remarks() == null || r.remarks().isBlank() ? null : r.remarks().trim();
        if ((ref != null && ref.length() > 40) || (remarks != null && remarks.length() > 250)) {
            throw ApiException.bad("Reference (max 40) or remarks (max 250) is too long");
        }
        int n = db.update("UPDATE return_filing SET status = ?, reference_no = ?, remarks = ?, "
                + "filed_on = CASE WHEN ? = 'FILED' THEN NVL(filed_on, SYSDATE) ELSE NULL END, "
                + "updated_on = SYSDATE, updated_by = ? WHERE filing_id = ?",
                status, Db.str(ref), Db.str(remarks), status, username, id);
        if (n == 0) {
            throw ApiException.notFound("Filing record not found");
        }
        return Db.map("message", "Filing status updated");
    }
}
