package com.asgbak.gst.dashboard;

import com.asgbak.gst.common.Db;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;
import org.springframework.stereotype.Service;

@Service
public class DashboardService {
    private static final Pattern PERIOD = Pattern.compile("^\\d{4}-(0[1-9]|1[0-2])$");
    private static final DateTimeFormatter SHORT = DateTimeFormatter.ofPattern("MMM yy", Locale.ENGLISH);
    private static final DateTimeFormatter LONG = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.ENGLISH);
    private static final DateTimeFormatter DUE = DateTimeFormatter.ofPattern("dd MMM yyyy", Locale.ENGLISH);

    private record Stats(long cnt, double taxable, double tax, double itc) {
    }

    private final Db db;

    public DashboardService(Db db) {
        this.db = db;
    }

    private Stats stats(String p) {
        Map<String, Object> s = db.one(
                "SELECT COUNT(*) cnt, NVL(SUM(taxable_total),0) taxable, NVL(SUM(cgst+sgst+igst),0) tax "
                + "FROM invoice WHERE TO_CHAR(inv_date,'YYYY-MM') = ?", p);
        Map<String, Object> i = db.one(
                "SELECT NVL(SUM(cgst+sgst+igst),0) itc FROM purchase "
                + "WHERE TO_CHAR(purchase_date,'YYYY-MM') = ?", p);
        return new Stats((long) Db.num(s.get("cnt")), Db.num(s.get("taxable")),
                Db.num(s.get("tax")), Db.num(i.get("itc")));
    }

    private Map<String, Object> trend(double cur, double prev) {
        if (prev != 0) {
            double pct = (cur - prev) / prev * 100;
            String dir = pct > 0 ? "up" : (pct < 0 ? "down" : "flat");
            return Db.map("dir", dir, "pct", Math.abs(pct));
        }
        if (cur != 0) {
            return Db.map("dir", "new", "pct", 0.0);
        }
        return Db.map("dir", "none", "pct", 0.0);
    }

    private List<Map<String, Object>> withPct(List<Map<String, Object>> rows, String key) {
        double max = 0;
        for (Map<String, Object> r : rows) {
            max = Math.max(max, Db.num(r.get(key)));
        }
        if (max == 0) {
            max = 1;
        }
        List<Map<String, Object>> out = new ArrayList<>();
        for (Map<String, Object> r : rows) {
            Map<String, Object> m = new LinkedHashMap<>(r);
            m.put("pct", Db.num(r.get(key)) / max * 100);
            out.add(m);
        }
        return out;
    }

    public Map<String, Object> build(String periodParam) {
        YearMonth ym = (periodParam != null && PERIOD.matcher(periodParam).matches())
                ? YearMonth.parse(periodParam) : YearMonth.now();
        String p = ym.toString();

        Stats cur = stats(p);
        Stats old = stats(ym.minusMonths(1).toString());

        // last 6 months: sales and ITC
        List<Map<String, Object>> sales = db.list(
                "SELECT TO_CHAR(inv_date,'YYYY-MM') period, NVL(SUM(taxable_total),0) taxable, "
                + "NVL(SUM(cgst+sgst+igst),0) tax FROM invoice "
                + "WHERE inv_date >= ADD_MONTHS(TO_DATE(?,'YYYY-MM'), -5) "
                + "AND inv_date < ADD_MONTHS(TO_DATE(?,'YYYY-MM'), 1) "
                + "GROUP BY TO_CHAR(inv_date,'YYYY-MM')", p, p);
        List<Map<String, Object>> buys = db.list(
                "SELECT TO_CHAR(purchase_date,'YYYY-MM') period, NVL(SUM(cgst+sgst+igst),0) itc "
                + "FROM purchase WHERE purchase_date >= ADD_MONTHS(TO_DATE(?,'YYYY-MM'), -5) "
                + "AND purchase_date < ADD_MONTHS(TO_DATE(?,'YYYY-MM'), 1) "
                + "GROUP BY TO_CHAR(purchase_date,'YYYY-MM')", p, p);
        Map<String, Map<String, Object>> salesByMonth = new HashMap<>();
        for (Map<String, Object> r : sales) {
            salesByMonth.put((String) r.get("period"), r);
        }
        Map<String, Map<String, Object>> buysByMonth = new HashMap<>();
        for (Map<String, Object> r : buys) {
            buysByMonth.put((String) r.get("period"), r);
        }
        List<String> labels = new ArrayList<>();
        List<Double> taxable = new ArrayList<>();
        List<Double> tax = new ArrayList<>();
        List<Double> itc = new ArrayList<>();
        for (int i = 5; i >= 0; i--) {
            YearMonth m = ym.minusMonths(i);
            Map<String, Object> s = salesByMonth.get(m.toString());
            Map<String, Object> b = buysByMonth.get(m.toString());
            labels.add(m.format(SHORT));
            taxable.add(s == null ? 0.0 : Db.num(s.get("taxable")));
            tax.add(s == null ? 0.0 : Db.num(s.get("tax")));
            itc.add(b == null ? 0.0 : Db.num(b.get("itc")));
        }

        Map<String, Object> mixRow = db.one(
                "SELECT NVL(SUM(cgst),0) cgst, NVL(SUM(sgst),0) sgst, NVL(SUM(igst),0) igst "
                + "FROM invoice WHERE TO_CHAR(inv_date,'YYYY-MM') = ?", p);
        List<Double> mix = List.of(Db.num(mixRow.get("cgst")), Db.num(mixRow.get("sgst")),
                Db.num(mixRow.get("igst")));

        List<Map<String, Object>> splitRows = db.list(
                "SELECT supply_type, invoice_count, taxable_value FROM v_gstr1_summary WHERE period = ?", p);
        double total = 0;
        for (Map<String, Object> r : splitRows) {
            total += Db.num(r.get("taxable_value"));
        }
        List<Map<String, Object>> split = new ArrayList<>();
        for (Map<String, Object> r : splitRows) {
            double v = Db.num(r.get("taxable_value"));
            split.add(Db.map("type", r.get("supply_type"), "count", r.get("invoice_count"),
                    "value", v, "pct", total == 0 ? 0.0 : v / total * 100));
        }

        List<Map<String, Object>> topCustomers = withPct(db.list(
                "SELECT c.name, COUNT(*) cnt, SUM(i.taxable_total) taxable "
                + "FROM invoice i JOIN customer c ON c.customer_id = i.customer_id "
                + "GROUP BY c.customer_id, c.name ORDER BY SUM(i.taxable_total) DESC "
                + "FETCH FIRST 5 ROWS ONLY"), "taxable");
        List<Map<String, Object>> topProducts = withPct(db.list(
                "SELECT p.name, SUM(it.qty) qty, SUM(it.taxable_value) taxable "
                + "FROM invoice_item it JOIN product p ON p.product_id = it.product_id "
                + "GROUP BY p.product_id, p.name ORDER BY SUM(it.taxable_value) DESC "
                + "FETCH FIRST 5 ROWS ONLY"), "taxable");

        List<Map<String, Object>> activity = db.list(
                "SELECT kind, ref, party, amount, TO_CHAR(dt,'DD Mon YYYY') dt_s FROM ("
                + "SELECT 'Invoice' kind, i.inv_no ref, c.name party, i.grand_total amount, i.inv_date dt "
                + "FROM invoice i JOIN customer c ON c.customer_id = i.customer_id "
                + "UNION ALL "
                + "SELECT 'Purchase', p.bill_no, p.supplier_name, "
                + "p.taxable_value + p.cgst + p.sgst + p.igst, p.purchase_date FROM purchase p) "
                + "ORDER BY dt DESC FETCH FIRST 8 ROWS ONLY");

        // GST due dates: GSTR-1 on the 11th and GSTR-3B on the 20th of the NEXT month (monthly filers)
        YearMonth next = ym.plusMonths(1);
        List<Map<String, Object>> due = new ArrayList<>();
        String[] forms = {"GSTR-1", "GSTR-3B"};
        int[] days = {11, 20};
        for (int k = 0; k < forms.length; k++) {
            LocalDate d = next.atDay(days[k]);
            long left = ChronoUnit.DAYS.between(LocalDate.now(), d);
            String status = left < 0 ? "overdue" : (left <= 7 ? "soon" : "ok");
            due.add(Db.map("form", forms[k], "date", d.format(DUE), "left", left, "status", status));
        }

        Map<String, Object> curMap = Db.map("cnt", cur.cnt(), "taxable", cur.taxable(),
                "tax", cur.tax(), "itc", cur.itc());
        Map<String, Object> trends = Db.map(
                "cnt", trend(cur.cnt(), old.cnt()), "taxable", trend(cur.taxable(), old.taxable()),
                "tax", trend(cur.tax(), old.tax()), "itc", trend(cur.itc(), old.itc()));

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("business", db.one("SELECT * FROM business WHERE business_id = 1"));
        out.put("period", p);
        out.put("periodLabel", ym.format(LONG));
        out.put("prevPeriod", ym.minusMonths(1).toString());
        out.put("nextPeriod", next.toString());
        out.put("cur", curMap);
        out.put("net", cur.tax() - cur.itc());
        out.put("trends", trends);
        out.put("chart", Db.map("labels", labels, "taxable", taxable, "tax", tax, "itc", itc));
        out.put("mix", mix);
        out.put("split", split);
        out.put("due", due);
        out.put("topCustomers", topCustomers);
        out.put("topProducts", topProducts);
        out.put("activity", activity);
        return out;
    }
}
