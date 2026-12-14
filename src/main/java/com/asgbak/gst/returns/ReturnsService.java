package com.asgbak.gst.returns;

import com.asgbak.gst.common.ApiException;
import com.asgbak.gst.common.Db;
import java.time.YearMonth;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.CallableStatementCallback;
import org.springframework.stereotype.Service;

@Service
public class ReturnsService {
    private static final Pattern PERIOD = Pattern.compile("^\\d{4}-(0[1-9]|1[0-2])$");
    private final Db db;

    public ReturnsService(Db db) {
        this.db = db;
    }

    public String normalize(String period) {
        return (period != null && PERIOD.matcher(period).matches()) ? period : YearMonth.now().toString();
    }

    public List<Map<String, Object>> gstr1(String period) {
        return db.list("SELECT * FROM v_gstr1_summary WHERE period = ? ORDER BY supply_type", period);
    }

    public List<Map<String, Object>> invoiceWise(String period) {
        return db.list(
                "SELECT i.inv_no, TO_CHAR(i.inv_date,'DD-MM-YYYY') inv_date_s, c.name, c.gstin, "
                + "i.place_of_supply, i.taxable_total, i.cgst, i.sgst, i.igst, i.grand_total "
                + "FROM invoice i JOIN customer c ON c.customer_id = i.customer_id "
                + "WHERE TO_CHAR(i.inv_date,'YYYY-MM') = ? ORDER BY i.invoice_id", period);
    }

    /** Empty list when the HSN view has not been created yet (04_advanced.sql). */
    public List<Map<String, Object>> hsn(String period) {
        try {
            return db.list("SELECT * FROM v_hsn_summary WHERE period = ? ORDER BY hsn_code, gst_rate", period);
        } catch (DataAccessException e) {
            return List.of();
        }
    }

    public Map<String, Object> gstr3b(String period) {
        return db.one("SELECT output_tax, itc, net_payable FROM gst_return "
                + "WHERE period = ? AND return_type = 'GSTR-3B'", period);
    }

    public Map<String, Object> view(String periodParam) {
        String p = normalize(periodParam);
        Map<String, Object> out = new java.util.LinkedHashMap<>();
        out.put("period", p);
        out.put("gstr1", gstr1(p));
        out.put("invoices", invoiceWise(p));
        out.put("hsn", hsn(p));
        out.put("gstr3b", gstr3b(p));
        return out;
    }

    /** Calls the PL/SQL package procedure through the generate_gstr3b entry point. */
    public void generateGstr3b(String periodParam) {
        if (periodParam == null || !PERIOD.matcher(periodParam).matches()) {
            throw ApiException.bad("Period must be in YYYY-MM format");
        }
        db.jdbc().execute("{call generate_gstr3b(?)}", (CallableStatementCallback<Object>) cs -> {
            cs.setString(1, periodParam);
            cs.execute();
            return null;
        });
    }
}
