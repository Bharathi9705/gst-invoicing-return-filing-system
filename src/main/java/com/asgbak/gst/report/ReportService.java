package com.asgbak.gst.report;

import com.asgbak.gst.common.ApiException;
import com.asgbak.gst.common.Db;
import com.asgbak.gst.common.Periods;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.CallableStatementCallback;
import org.springframework.stereotype.Service;

/** Month-wise reports across clients: liability, sales, purchases and ITC reconciliation. */
@Service
public class ReportService {
    private final Db db;

    public ReportService(Db db) {
        this.db = db;
    }

    private static Map<String, Object> col(String key, String label, boolean numeric) {
        return Db.map("key", key, "label", label, "numeric", numeric);
    }

    public Map<String, Object> run(String type, String periodParam, Long clientId) {
        String period = Periods.orCurrent(periodParam);
        List<Object> args = new ArrayList<>();
        args.add(period);
        String clientFilter = "";
        if (clientId != null) {
            clientFilter = " AND x.client_id = ?";
            args.add(clientId);
        }
        String title;
        List<Map<String, Object>> columns = new ArrayList<>();
        String sql;
        switch (type) {
            case "liability" -> {
                title = "GST liability report";
                columns.add(col("business_name", "Client", false));
                columns.add(col("gstin", "GSTIN", false));
                columns.add(col("output_cgst", "CGST", true));
                columns.add(col("output_sgst", "SGST", true));
                columns.add(col("output_igst", "IGST", true));
                columns.add(col("output_tax", "Output tax", true));
                columns.add(col("eligible_itc", "Eligible ITC", true));
                columns.add(col("itc_at_risk", "ITC at risk", true));
                columns.add(col("net_payable", "Net payable (negative = credit)", true));
                columns.add(col("computed_s", "Computed on", false));
                sql = "SELECT c.business_name, c.gstin, x.output_cgst, x.output_sgst, x.output_igst, x.output_tax, "
                        + "x.eligible_itc, x.itc_at_risk, x.net_payable, TO_CHAR(x.computed_on, 'DD-MM-YYYY') computed_s "
                        + "FROM gst_liability x JOIN client c ON c.client_id = x.client_id "
                        + "WHERE x.period = ?" + clientFilter + " ORDER BY c.business_name";
            }
            case "sales" -> {
                title = "Sales report";
                columns.add(col("business_name", "Client", false));
                columns.add(col("gstin", "GSTIN", false));
                columns.add(col("invoices", "Invoices", true));
                columns.add(col("taxable", "Taxable value", true));
                columns.add(col("cgst", "CGST", true));
                columns.add(col("sgst", "SGST", true));
                columns.add(col("igst", "IGST", true));
                columns.add(col("total", "Invoice value", true));
                sql = "SELECT c.business_name, c.gstin, COUNT(*) invoices, SUM(x.taxable_total) taxable, "
                        + "SUM(x.cgst) cgst, SUM(x.sgst) sgst, SUM(x.igst) igst, SUM(x.grand_total) total "
                        + "FROM invoice x JOIN client c ON c.client_id = x.client_id "
                        + "WHERE TO_CHAR(x.inv_date, 'YYYY-MM') = ?" + clientFilter
                        + " GROUP BY c.business_name, c.gstin ORDER BY c.business_name";
            }
            case "purchases" -> {
                title = "Purchase report";
                columns.add(col("business_name", "Client", false));
                columns.add(col("gstin", "GSTIN", false));
                columns.add(col("bills", "Bills", true));
                columns.add(col("taxable", "Taxable value", true));
                columns.add(col("cgst", "CGST", true));
                columns.add(col("sgst", "SGST", true));
                columns.add(col("igst", "IGST", true));
                columns.add(col("tax", "Total tax", true));
                sql = "SELECT c.business_name, c.gstin, COUNT(*) bills, SUM(x.taxable_value) taxable, "
                        + "SUM(x.cgst) cgst, SUM(x.sgst) sgst, SUM(x.igst) igst, SUM(x.cgst + x.sgst + x.igst) tax "
                        + "FROM purchase x JOIN client c ON c.client_id = x.client_id "
                        + "WHERE TO_CHAR(x.purchase_date, 'YYYY-MM') = ?" + clientFilter
                        + " GROUP BY c.business_name, c.gstin ORDER BY c.business_name";
            }
            case "itc" -> {
                title = "ITC reconciliation report";
                columns.add(col("business_name", "Client", false));
                columns.add(col("gstin", "GSTIN", false));
                columns.add(col("matched", "Matched", true));
                columns.add(col("mismatched", "Mismatched", true));
                columns.add(col("missing", "Missing in ledger", true));
                columns.add(col("not_in_books", "Not in books", true));
                columns.add(col("eligible_itc", "Eligible ITC", true));
                columns.add(col("tax_at_risk", "Tax at risk", true));
                sql = "SELECT c.business_name, c.gstin, "
                        + "SUM(CASE WHEN x.status = 'MATCHED' THEN 1 ELSE 0 END) matched, "
                        + "SUM(CASE WHEN x.status LIKE 'MISMATCH%' THEN 1 ELSE 0 END) mismatched, "
                        + "SUM(CASE WHEN x.status = 'MISSING_IN_LEDGER' THEN 1 ELSE 0 END) missing, "
                        + "SUM(CASE WHEN x.status = 'NOT_IN_BOOKS' THEN 1 ELSE 0 END) not_in_books, "
                        + "NVL(SUM(CASE WHEN x.status = 'MATCHED' THEN x.book_tax ELSE 0 END), 0) eligible_itc, "
                        + "NVL(SUM(CASE WHEN x.status <> 'MATCHED' THEN NVL(x.book_tax, x.ledger_tax) ELSE 0 END), 0) tax_at_risk "
                        + "FROM v_itc_recon x JOIN client c ON c.client_id = x.client_id "
                        + "WHERE x.period = ?" + clientFilter
                        + " GROUP BY c.business_name, c.gstin ORDER BY tax_at_risk DESC, c.business_name";
            }
            default -> throw ApiException.notFound("Unknown report: " + type);
        }
        return Db.map("type", type, "title", title, "period", period, "columns", columns,
                "rows", db.list(sql, args.toArray()));
    }

    /** Calls the Oracle procedure that stores the monthly liability (one client, or all active clients). */
    public Map<String, Object> computeLiability(String periodParam, Long clientId) {
        if (!Periods.valid(periodParam)) {
            throw ApiException.bad("Period must be in YYYY-MM format");
        }
        if (clientId == null) {
            db.jdbc().execute("{call compute_liability_all(?)}", (CallableStatementCallback<Object>) cs -> {
                cs.setString(1, periodParam);
                cs.execute();
                return null;
            });
            return Db.map("message", "Monthly liability computed for all active clients for " + periodParam);
        }
        db.jdbc().execute("{call compute_monthly_liability(?, ?)}", (CallableStatementCallback<Object>) cs -> {
            cs.setLong(1, clientId);
            cs.setString(2, periodParam);
            cs.execute();
            return null;
        });
        return Db.map("message", "Monthly liability computed for " + periodParam);
    }
}
