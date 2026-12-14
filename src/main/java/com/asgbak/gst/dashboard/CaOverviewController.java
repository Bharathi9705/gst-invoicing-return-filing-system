package com.asgbak.gst.dashboard;

import com.asgbak.gst.common.Db;
import com.asgbak.gst.common.Periods;
import com.asgbak.gst.filing.FilingService;
import com.asgbak.gst.itc.ItcService;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import org.springframework.dao.DataAccessException;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * CA firm overview for the dashboard: every number comes from Oracle. A section whose tables are not installed
 * yet is left out and listed in "warnings" instead of failing the whole dashboard.
 */
@RestController
@RequestMapping("/api/ca-overview")
public class CaOverviewController {
    private final Db db;
    private final ItcService itc;
    private final FilingService filing;

    public CaOverviewController(Db db, ItcService itc, FilingService filing) {
        this.db = db;
        this.itc = itc;
        this.filing = filing;
    }

    private <T> T section(String name, List<String> warnings, Supplier<T> s) {
        try {
            return s.get();
        } catch (DataAccessException e) {
            warnings.add(name + ": " + e.getMostSpecificCause().getMessage());
            return null;
        }
    }

    @GetMapping
    public Map<String, Object> overview(@RequestParam(name = "period", required = false) String periodParam) {
        String period = Periods.orCurrent(periodParam);
        List<String> warnings = new ArrayList<>();
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("period", period);

        out.put("clients", section("clients", warnings, () -> db.one(
                "SELECT COUNT(*) total, NVL(SUM(CASE WHEN status = 'ACTIVE' THEN 1 ELSE 0 END), 0) active FROM client")));
        out.put("invoices", section("invoices", warnings, () -> db.one(
                "SELECT (SELECT COUNT(*) FROM invoice) sales, (SELECT COUNT(*) FROM purchase) purchases FROM dual")));
        out.put("outputTax", section("output tax", warnings, () -> db.one(
                "SELECT NVL(SUM(cgst + sgst + igst), 0) tax FROM invoice WHERE TO_CHAR(inv_date, 'YYYY-MM') = ?", period)));
        out.put("itc", section("ITC reconciliation", warnings, () -> itc.summary(null, period)));
        out.put("filing", section("filing status", warnings, () -> filing.summary(period)));
        out.put("filingOverdueAll", section("filing status", warnings, () -> db.one(
                "SELECT COUNT(*) c FROM return_filing WHERE status <> 'FILED' AND due_date < TRUNC(SYSDATE)")));
        out.put("overdueClients", section("overdue clients", warnings, () -> filing.overdueClients(8)));
        out.put("upcoming", section("deadlines", warnings, () -> db.list(
                "SELECT return_type, period, TO_CHAR(due_date, 'DD-MM-YYYY') due_date_s, due_date, "
                + "COUNT(*) total, SUM(CASE WHEN status = 'FILED' THEN 1 ELSE 0 END) filed, "
                + "SUM(CASE WHEN status <> 'FILED' THEN 1 ELSE 0 END) pending, "
                + "TRUNC(due_date) - TRUNC(SYSDATE) days_left "
                + "FROM return_filing WHERE due_date >= TRUNC(SYSDATE) "
                + "GROUP BY return_type, period, due_date "
                + "HAVING SUM(CASE WHEN status <> 'FILED' THEN 1 ELSE 0 END) > 0 "
                + "ORDER BY due_date, return_type FETCH FIRST 4 ROWS ONLY")));
        out.put("mismatchAlerts", section("ITC alerts", warnings, () -> db.list(
                "SELECT c.business_name, v.gstin, v.invoice_no, v.status, v.book_tax, v.ledger_tax "
                + "FROM v_itc_recon v JOIN client c ON c.client_id = v.client_id "
                + "WHERE v.period = ? AND v.status <> 'MATCHED' "
                + "ORDER BY NVL(v.book_tax, v.ledger_tax) DESC FETCH FIRST 6 ROWS ONLY", period)));
        out.put("recentInvoices", section("recent invoices", warnings, () -> db.list(
                "SELECT i.invoice_id, i.inv_no, c.business_name client_name, cu.name customer, i.grand_total, "
                + "TO_CHAR(i.inv_date, 'DD-MM-YYYY') inv_date_s FROM invoice i "
                + "JOIN client c ON c.client_id = i.client_id JOIN customer cu ON cu.customer_id = i.customer_id "
                + "ORDER BY i.invoice_id DESC FETCH FIRST 5 ROWS ONLY")));
        out.put("warnings", warnings);
        return out;
    }
}
