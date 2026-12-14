package com.asgbak.gst.itc;

import com.asgbak.gst.common.ApiException;
import com.asgbak.gst.common.CsvParser;
import com.asgbak.gst.common.Db;
import com.asgbak.gst.common.Periods;
import com.asgbak.gst.gstin.GstinService;
import java.math.BigDecimal;
import java.sql.Date;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;

/** ITC ledger entries and reconciliation against purchase invoices (Oracle view v_itc_recon). */
@Service
public class ItcService {
    private static final int MAX_IMPORT_LINES = 5000;
    private static final DateTimeFormatter[] DATE_FORMATS = {
        DateTimeFormatter.ofPattern("yyyy-MM-dd"), DateTimeFormatter.ofPattern("dd-MM-yyyy"),
        DateTimeFormatter.ofPattern("dd/MM/yyyy")};

    public record LedgerRequest(Long clientId, String supplierGstin, String invoiceNo, String invoiceDate,
                                BigDecimal taxableValue, BigDecimal cgst, BigDecimal sgst, BigDecimal igst) {
    }

    public record ImportRequest(Long clientId, String csv) {
    }

    private final Db db;
    private final GstinService gstinService;

    public ItcService(Db db, GstinService gstinService) {
        this.db = db;
        this.gstinService = gstinService;
    }

    private void requireClient(Long clientId) {
        if (clientId == null || db.one("SELECT 1 x FROM client WHERE client_id = ?", clientId) == null) {
            throw ApiException.bad("Select a client");
        }
    }

    static LocalDate parseDate(String s) {
        if (s != null) {
            for (DateTimeFormatter f : DATE_FORMATS) {
                try {
                    return LocalDate.parse(s.trim(), f);
                } catch (DateTimeParseException ignored) {
                    // try the next format
                }
            }
        }
        throw new IllegalArgumentException("Invalid date '" + s + "' (use YYYY-MM-DD or DD-MM-YYYY)");
    }

    private static BigDecimal amount(String s, String what) {
        try {
            BigDecimal v = (s == null || s.isBlank()) ? BigDecimal.ZERO : new BigDecimal(s.trim());
            if (v.signum() < 0) {
                throw new IllegalArgumentException(what + " cannot be negative");
            }
            return v;
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Invalid number for " + what + ": '" + s + "'");
        }
    }

    private void insertEntry(long clientId, String gstin, String invoiceNo, LocalDate date, BigDecimal taxable,
                             BigDecimal cgst, BigDecimal sgst, BigDecimal igst, String source) {
        String g = gstin == null ? "" : gstin.trim().toUpperCase();
        String err = gstinService.explain(g);
        if (err != null) {
            throw new IllegalArgumentException("Invalid supplier GSTIN: " + err);
        }
        if (invoiceNo == null || invoiceNo.isBlank() || invoiceNo.length() > 30) {
            throw new IllegalArgumentException("Invoice number is required (max 30 characters)");
        }
        db.update("INSERT INTO itc_ledger (client_id, supplier_gstin, invoice_no, invoice_date, taxable_value, "
                + "cgst, sgst, igst, source) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)",
                clientId, g, invoiceNo.trim(), Date.valueOf(date), taxable, cgst, sgst, igst, source);
    }

    public Map<String, Object> addEntry(LedgerRequest r) {
        requireClient(r.clientId());
        try {
            insertEntry(r.clientId(), r.supplierGstin(), r.invoiceNo(), parseDate(r.invoiceDate()),
                    r.taxableValue() == null ? BigDecimal.ZERO : r.taxableValue(),
                    r.cgst() == null ? BigDecimal.ZERO : r.cgst(), r.sgst() == null ? BigDecimal.ZERO : r.sgst(),
                    r.igst() == null ? BigDecimal.ZERO : r.igst(), "MANUAL");
        } catch (IllegalArgumentException e) {
            throw ApiException.bad(e.getMessage());
        } catch (DuplicateKeyException e) {
            throw ApiException.bad("This invoice is already in the ITC ledger for the client");
        }
        return Db.map("message", "ITC ledger entry added");
    }

    /** CSV columns: supplier_gstin, invoice_no, invoice_date, taxable_value, cgst, sgst, igst (header row optional). */
    public Map<String, Object> importCsv(ImportRequest r) {
        requireClient(r.clientId());
        if (r.csv() == null || r.csv().isBlank()) {
            throw ApiException.bad("Paste or upload CSV content first");
        }
        String[] lines = r.csv().split("\\R");
        if (lines.length > MAX_IMPORT_LINES) {
            throw ApiException.bad("Too many lines (limit " + MAX_IMPORT_LINES + " per import)");
        }
        int imported = 0;
        int skipped = 0;
        List<Map<String, Object>> errors = new ArrayList<>();
        for (int i = 0; i < lines.length; i++) {
            String line = lines[i];
            if (line.isBlank()) {
                continue;
            }
            List<String> c = CsvParser.parseLine(line);
            if (i == 0 && c.get(0).toLowerCase().contains("gstin")) {
                continue;   // header row
            }
            try {
                if (c.size() < 7) {
                    throw new IllegalArgumentException("Expected 7 columns, found " + c.size());
                }
                insertEntry(r.clientId(), c.get(0), c.get(1), parseDate(c.get(2)), amount(c.get(3), "taxable_value"),
                        amount(c.get(4), "cgst"), amount(c.get(5), "sgst"), amount(c.get(6), "igst"), "CSV_IMPORT");
                imported++;
            } catch (DuplicateKeyException e) {
                skipped++;
            } catch (IllegalArgumentException e) {
                if (errors.size() < 50) {
                    errors.add(Db.map("line", i + 1, "message", e.getMessage()));
                }
            }
        }
        return Db.map("imported", imported, "skipped", skipped, "errorCount", errors.size(), "errors", errors,
                "message", imported + " entries imported, " + skipped + " already existed, " + errors.size() + " rejected");
    }

    public Map<String, Object> deleteEntry(long id) {
        int n = db.update("DELETE FROM itc_ledger WHERE ledger_id = ?", id);
        if (n == 0) {
            throw ApiException.notFound("Ledger entry not found");
        }
        return Db.map("message", "Ledger entry deleted");
    }

    public Map<String, Object> ledger(Long clientId, String period, String q, int page, int size) {
        StringBuilder where = new StringBuilder(" WHERE 1 = 1");
        List<Object> args = new ArrayList<>();
        if (clientId != null) {
            where.append(" AND l.client_id = ?");
            args.add(clientId);
        }
        if (Periods.valid(period)) {
            where.append(" AND TO_CHAR(l.invoice_date, 'YYYY-MM') = ?");
            args.add(period);
        }
        if (q != null && !q.isBlank()) {
            where.append(" AND (UPPER(l.supplier_gstin) LIKE ? OR UPPER(l.invoice_no) LIKE ?)");
            String like = "%" + q.trim().toUpperCase() + "%";
            args.add(like);
            args.add(like);
        }
        int sz = Math.max(1, Math.min(size, 100));
        int pg = Math.max(1, page);
        String from = " FROM itc_ledger l JOIN client c ON c.client_id = l.client_id" + where;
        long total = (long) Db.num(db.one("SELECT COUNT(*) total" + from, args.toArray()).get("total"));
        List<Object> pageArgs = new ArrayList<>(args);
        pageArgs.add((pg - 1) * sz);
        pageArgs.add(sz);
        List<Map<String, Object>> rows = db.list(
                "SELECT l.ledger_id, l.client_id, c.business_name, l.supplier_gstin, l.invoice_no, "
                + "TO_CHAR(l.invoice_date,'DD-MM-YYYY') invoice_date_s, l.taxable_value, l.cgst, l.sgst, l.igst, l.source"
                + from + " ORDER BY l.invoice_date DESC, l.ledger_id DESC OFFSET ? ROWS FETCH NEXT ? ROWS ONLY",
                pageArgs.toArray());
        return Db.map("rows", rows, "total", total, "page", pg, "size", sz, "pages", (total + sz - 1) / sz);
    }

    private static void scope(StringBuilder where, List<Object> args, Long clientId, String period) {
        if (clientId != null) {
            where.append(" AND v.client_id = ?");
            args.add(clientId);
        }
        if (Periods.valid(period)) {
            where.append(" AND v.period = ?");
            args.add(period);
        }
    }

    public Map<String, Object> reconciliation(Long clientId, String period, String status, int page, int size) {
        StringBuilder where = new StringBuilder(" WHERE 1 = 1");
        List<Object> args = new ArrayList<>();
        scope(where, args, clientId, period);
        String s = status == null ? "" : status.trim().toUpperCase();
        switch (s) {
            case "MATCHED", "MISSING_IN_LEDGER", "NOT_IN_BOOKS" -> {
                where.append(" AND v.status = ?");
                args.add(s);
            }
            case "MISMATCH" -> where.append(" AND v.status LIKE 'MISMATCH%'");
            case "ISSUES" -> where.append(" AND v.status <> 'MATCHED'");
            default -> { /* all rows */ }
        }
        int sz = Math.max(1, Math.min(size, 200));
        int pg = Math.max(1, page);
        String from = " FROM v_itc_recon v JOIN client c ON c.client_id = v.client_id" + where;
        long total = (long) Db.num(db.one("SELECT COUNT(*) total" + from, args.toArray()).get("total"));
        List<Object> pageArgs = new ArrayList<>(args);
        pageArgs.add((pg - 1) * sz);
        pageArgs.add(sz);
        List<Map<String, Object>> rows = db.list(
                "SELECT v.client_id, c.business_name, v.purchase_id, v.ledger_id, v.gstin, v.invoice_no, v.period, "
                + "TO_CHAR(v.inv_date,'DD-MM-YYYY') inv_date_s, v.book_taxable, v.book_tax, v.ledger_taxable, "
                + "v.ledger_tax, v.status" + from
                + " ORDER BY CASE WHEN v.status = 'MATCHED' THEN 1 ELSE 0 END, v.inv_date, v.invoice_no "
                + "OFFSET ? ROWS FETCH NEXT ? ROWS ONLY", pageArgs.toArray());
        return Db.map("rows", rows, "total", total, "page", pg, "size", sz, "pages", (total + sz - 1) / sz);
    }

    public Map<String, Object> summary(Long clientId, String period) {
        StringBuilder where = new StringBuilder(" WHERE 1 = 1");
        List<Object> args = new ArrayList<>();
        scope(where, args, clientId, period);
        Map<String, Object> s = db.one(
                "SELECT COUNT(*) total, "
                + "NVL(SUM(CASE WHEN v.status = 'MATCHED' THEN 1 ELSE 0 END), 0) matched, "
                + "NVL(SUM(CASE WHEN v.status LIKE 'MISMATCH%' THEN 1 ELSE 0 END), 0) mismatched, "
                + "NVL(SUM(CASE WHEN v.status = 'MISSING_IN_LEDGER' THEN 1 ELSE 0 END), 0) missing, "
                + "NVL(SUM(CASE WHEN v.status = 'NOT_IN_BOOKS' THEN 1 ELSE 0 END), 0) not_in_books, "
                + "NVL(SUM(CASE WHEN v.status = 'MATCHED' THEN v.book_tax ELSE 0 END), 0) eligible_itc, "
                + "NVL(SUM(CASE WHEN v.status <> 'MATCHED' THEN NVL(v.book_tax, v.ledger_tax) ELSE 0 END), 0) tax_at_risk "
                + "FROM v_itc_recon v" + where, args.toArray());
        return s;
    }

    /** Supplier invoices that have no ITC ledger entry (NOT EXISTS). */
    public Map<String, Object> missing(Long clientId, String period) {
        StringBuilder sql = new StringBuilder(
                "SELECT p.purchase_id, p.client_id, c.business_name, p.supplier_name, p.supplier_gstin, p.bill_no, "
                + "TO_CHAR(p.purchase_date,'DD-MM-YYYY') pdate, p.taxable_value, (p.cgst + p.sgst + p.igst) tax "
                + "FROM purchase p JOIN client c ON c.client_id = p.client_id "
                + "WHERE NOT EXISTS (SELECT 1 FROM itc_ledger l WHERE l.client_id = p.client_id "
                + "AND UPPER(TRIM(l.supplier_gstin)) = UPPER(TRIM(p.supplier_gstin)) "
                + "AND UPPER(TRIM(l.invoice_no)) = UPPER(TRIM(p.bill_no)))");
        List<Object> args = new ArrayList<>();
        if (clientId != null) {
            sql.append(" AND p.client_id = ?");
            args.add(clientId);
        }
        if (Periods.valid(period)) {
            sql.append(" AND TO_CHAR(p.purchase_date, 'YYYY-MM') = ?");
            args.add(period);
        }
        sql.append(" ORDER BY p.purchase_date, p.purchase_id");
        return Db.map("rows", db.list(sql.toString(), args.toArray()));
    }
}
