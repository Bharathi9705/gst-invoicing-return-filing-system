package com.asgbak.gst.notify;

import com.asgbak.gst.common.Db;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.springframework.dao.DataAccessException;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Notification panel: nearby GST due dates (computed) and the latest invoice/purchase activity (from Oracle). */
@RestController
@RequestMapping("/api/notifications")
public class NotificationController {
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("dd MMM yyyy", Locale.ENGLISH);
    private static final DateTimeFormatter MONTH = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.ENGLISH);

    private final Db db;

    public NotificationController(Db db) {
        this.db = db;
    }

    @GetMapping
    public Map<String, Object> list() {
        List<Map<String, Object>> items = new ArrayList<>();
        LocalDate today = LocalDate.now();
        YearMonth cur = YearMonth.now();
        String[] forms = {"GSTR-1", "GSTR-3B"};
        int[] days = {11, 20};
        int unread = 0;
        for (YearMonth period : new YearMonth[] {cur.minusMonths(1), cur}) {
            YearMonth due = period.plusMonths(1);
            for (int k = 0; k < forms.length; k++) {
                LocalDate d = due.atDay(days[k]);
                long left = ChronoUnit.DAYS.between(today, d);
                if (left < -7 || left > 20) {
                    continue;
                }
                String level = left <= 7 ? "warn" : "info";
                if (level.equals("warn")) {
                    unread++;
                }
                String detail = left < 0 ? "Due date passed " + (-left) + " day(s) ago"
                        : (left == 0 ? "Due today" : left + " day(s) left");
                items.add(Db.map("type", "deadline", "level", level,
                        "title", forms[k] + " for " + period.format(MONTH) + " (due " + d.format(DAY) + ")",
                        "detail", detail));
            }
        }
        try {
            long overdue = (long) Db.num(db.one("SELECT COUNT(*) c FROM return_filing "
                    + "WHERE status <> 'FILED' AND due_date < TRUNC(SYSDATE)").get("c"));
            if (overdue > 0) {
                items.add(0, Db.map("type", "filing", "level", "warn",
                        "title", overdue + " return(s) are past the due date and not marked as filed",
                        "detail", "Open Filing Status to review"));
                unread++;
            }
            long issues = (long) Db.num(db.one("SELECT COUNT(*) c FROM v_itc_recon WHERE status <> 'MATCHED'").get("c"));
            if (issues > 0) {
                items.add(Math.min(1, items.size()), Db.map("type", "itc", "level", "warn",
                        "title", issues + " ITC reconciliation item(s) need attention",
                        "detail", "Open ITC Reconciliation to review"));
                unread++;
            }
        } catch (DataAccessException ignored) {
            // filing / ITC tables are not installed yet
        }
        List<Map<String, Object>> activity = db.list(
                "SELECT kind, ref, party, amount, TO_CHAR(dt,'DD Mon YYYY') dt_s FROM ("
                + "SELECT 'Invoice' kind, i.inv_no ref, c.name party, i.grand_total amount, i.inv_date dt "
                + "FROM invoice i JOIN customer c ON c.customer_id = i.customer_id "
                + "UNION ALL "
                + "SELECT 'Purchase', p.bill_no, p.supplier_name, "
                + "p.taxable_value + p.cgst + p.sgst + p.igst, p.purchase_date FROM purchase p) "
                + "ORDER BY dt DESC FETCH FIRST 3 ROWS ONLY");
        for (Map<String, Object> a : activity) {
            items.add(Db.map("type", "activity", "level", "info",
                    "title", a.get("kind") + " " + a.get("ref"),
                    "detail", a.get("party") + " · ₹" + String.format("%,.2f", Db.num(a.get("amount")))
                            + " · " + a.get("dt_s")));
        }
        return Db.map("items", items, "unread", unread);
    }
}
