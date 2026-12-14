package com.asgbak.gst.export;

import com.asgbak.gst.common.Csv;
import com.asgbak.gst.invoice.InvoiceService;
import com.asgbak.gst.returns.ReturnsService;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** CSV downloads (open in Excel). */
@RestController
@RequestMapping("/api/export")
public class ExportController {
    private final InvoiceService invoices;
    private final ReturnsService returns;

    public ExportController(InvoiceService invoices, ReturnsService returns) {
        this.invoices = invoices;
        this.returns = returns;
    }

    private static List<Object> row(Object... cells) {
        return new ArrayList<>(Arrays.asList(cells));
    }

    private static ResponseEntity<byte[]> csv(String filename, byte[] body) {
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + filename + "\"")
                .contentType(new MediaType("text", "csv", StandardCharsets.UTF_8))
                .body(body);
    }

    @GetMapping("/invoices.csv")
    public ResponseEntity<byte[]> invoices(@RequestParam(name = "q", required = false) String q,
                                           @RequestParam(name = "from", required = false) String from,
                                           @RequestParam(name = "to", required = false) String to) {
        List<List<Object>> rows = new ArrayList<>();
        for (Map<String, Object> r : invoices.search(q, from, to)) {
            rows.add(row(r.get("inv_no"), r.get("inv_date_s"), r.get("name"), r.get("gstin"),
                    r.get("place_of_supply"), r.get("taxable_total"), r.get("cgst"), r.get("sgst"),
                    r.get("igst"), r.get("grand_total")));
        }
        return csv("invoices.csv", Csv.build(List.of("Invoice No", "Date", "Customer", "GSTIN",
                "Place of Supply", "Taxable", "CGST", "SGST", "IGST", "Total"), rows));
    }

    @GetMapping("/gstr1.csv")
    public ResponseEntity<byte[]> gstr1(@RequestParam(name = "period", required = false) String period) {
        String p = returns.normalize(period);
        List<List<Object>> rows = new ArrayList<>();
        for (Map<String, Object> r : returns.invoiceWise(p)) {
            rows.add(row(r.get("inv_no"), r.get("inv_date_s"), r.get("name"), r.get("gstin"),
                    r.get("gstin") == null ? "B2C" : "B2B", r.get("place_of_supply"), r.get("taxable_total"),
                    r.get("cgst"), r.get("sgst"), r.get("igst"), r.get("grand_total")));
        }
        return csv("gstr1_" + p + ".csv", Csv.build(List.of("Invoice No", "Date", "Customer", "GSTIN",
                "Supply Type", "Place of Supply", "Taxable", "CGST", "SGST", "IGST", "Invoice Value"), rows));
    }

    @GetMapping("/hsn.csv")
    public ResponseEntity<byte[]> hsn(@RequestParam(name = "period", required = false) String period) {
        String p = returns.normalize(period);
        List<List<Object>> rows = new ArrayList<>();
        for (Map<String, Object> r : returns.hsn(p)) {
            rows.add(row(r.get("hsn_code"), r.get("description"), r.get("gst_rate"), r.get("total_qty"),
                    r.get("taxable_value"), r.get("cgst"), r.get("sgst"), r.get("igst"), r.get("total_value")));
        }
        return csv("hsn_summary_" + p + ".csv", Csv.build(List.of("HSN", "Description", "GST %",
                "Quantity", "Taxable", "CGST", "SGST", "IGST", "Total"), rows));
    }
}
