package com.asgbak.gst.purchase;

import com.asgbak.gst.common.ApiException;
import com.asgbak.gst.common.Db;
import com.asgbak.gst.common.States;
import com.asgbak.gst.gstin.GstinService;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Purchase bills. clientId is optional (default 1 = the original business), supplierId is optional:
 * when it is missing the supplier is found or created from the GSTIN so the supplier list stays complete.
 */
@RestController
@RequestMapping("/api/purchases")
public class PurchaseController {

    public record PurchaseRequest(Long clientId, Long supplierId, String supplierName, String supplierGstin,
                                  String billNo, String purchaseDate, BigDecimal taxableValue, BigDecimal gstRate) {
    }

    private final Db db;
    private final GstinService gstinService;

    public PurchaseController(Db db, GstinService gstinService) {
        this.db = db;
        this.gstinService = gstinService;
    }

    @GetMapping
    public List<Map<String, Object>> list(@RequestParam(name = "clientId", required = false) Long clientId) {
        StringBuilder sql = new StringBuilder(
                "SELECT p.purchase_id, p.client_id, c.business_name client_name, p.supplier_name, p.supplier_gstin, "
                + "p.bill_no, TO_CHAR(p.purchase_date,'DD-MM-YYYY') pdate, p.taxable_value, p.cgst, p.sgst, p.igst "
                + "FROM purchase p JOIN client c ON c.client_id = p.client_id");
        List<Object> args = new ArrayList<>();
        if (clientId != null) {
            sql.append(" WHERE p.client_id = ?");
            args.add(clientId);
        }
        sql.append(" ORDER BY p.purchase_id DESC FETCH FIRST 200 ROWS ONLY");
        return db.list(sql.toString(), args.toArray());
    }

    @PostMapping
    public Map<String, Object> create(@RequestBody PurchaseRequest r) {
        long clientId = r.clientId() == null ? 1L : r.clientId();
        Map<String, Object> client = db.one("SELECT state_code FROM client WHERE client_id = ?", clientId);
        if (client == null) {
            throw ApiException.bad("Select a valid client");
        }

        String supplierName = r.supplierName();
        String gstin = r.supplierGstin() == null ? "" : r.supplierGstin().trim().toUpperCase();
        Long supplierId = r.supplierId();
        if (supplierId != null) {
            Map<String, Object> s = db.one("SELECT name, gstin FROM supplier WHERE supplier_id = ? AND client_id = ?",
                    supplierId, clientId);
            if (s == null) {
                throw ApiException.bad("That supplier does not belong to the selected client");
            }
            supplierName = (String) s.get("name");
            gstin = (String) s.get("gstin");
        }
        if (supplierName == null || supplierName.isBlank() || r.billNo() == null || r.billNo().isBlank()) {
            throw ApiException.bad("Supplier name and bill number are required");
        }
        if (!gstinService.isValid(gstin)) {
            throw ApiException.bad("Invalid supplier GSTIN: wrong format or check digit");
        }
        if (r.taxableValue() == null || r.taxableValue().signum() < 0 || r.gstRate() == null
                || r.gstRate().signum() < 0 || r.gstRate().compareTo(BigDecimal.valueOf(100)) > 0) {
            throw ApiException.bad("Enter a valid taxable value and GST rate");
        }
        LocalDate date;
        try {
            date = LocalDate.parse(r.purchaseDate());
        } catch (DateTimeParseException | NullPointerException e) {
            throw ApiException.bad("Enter a valid purchase date");
        }

        if (supplierId == null) {
            Map<String, Object> existing = db.one("SELECT supplier_id FROM supplier WHERE client_id = ? AND gstin = ?",
                    clientId, gstin);
            if (existing == null && States.MAP.containsKey(gstin.substring(0, 2))) {
                db.update("INSERT INTO supplier (client_id, name, gstin, state_code) VALUES (?, ?, ?, ?)",
                        clientId, supplierName.trim(), gstin, gstin.substring(0, 2));
                existing = db.one("SELECT supplier_id FROM supplier WHERE client_id = ? AND gstin = ?", clientId, gstin);
            }
            if (existing != null) {
                supplierId = ((Number) existing.get("supplier_id")).longValue();
            }
        }

        // CGST+SGST when the supplier is in the client's own state, otherwise IGST
        boolean intra = gstin.startsWith((String) client.get("state_code"));
        BigDecimal half = r.taxableValue().multiply(r.gstRate()).divide(BigDecimal.valueOf(200), 2, RoundingMode.HALF_UP);
        BigDecimal full = r.taxableValue().multiply(r.gstRate()).divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
        BigDecimal cgst = intra ? half : BigDecimal.ZERO;
        BigDecimal sgst = intra ? half : BigDecimal.ZERO;
        BigDecimal igst = intra ? BigDecimal.ZERO : full;

        db.update("INSERT INTO purchase (client_id, supplier_id, supplier_name, supplier_gstin, bill_no, purchase_date, "
                + "taxable_value, cgst, sgst, igst) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                clientId, supplierId == null ? null : (Object) supplierId, supplierName.trim(), gstin, r.billNo().trim(),
                java.sql.Date.valueOf(date), r.taxableValue(), cgst, sgst, igst);
        return Db.map("message", "Purchase recorded (ITC is checked on the ITC Reconciliation page)");
    }
}
