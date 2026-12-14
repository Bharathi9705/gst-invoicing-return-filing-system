package com.asgbak.gst.report;

import com.asgbak.gst.common.Csv;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/reports")
public class ReportController {

    public record ComputeRequest(String period, Long clientId) {
    }

    private final ReportService service;

    public ReportController(ReportService service) {
        this.service = service;
    }

    @GetMapping("/{type}")
    public Map<String, Object> report(@PathVariable("type") String type,
                                      @RequestParam(name = "period", required = false) String period,
                                      @RequestParam(name = "clientId", required = false) Long clientId) {
        return service.run(type, period, clientId);
    }

    @SuppressWarnings("unchecked")
    @GetMapping("/{type}/csv")
    public ResponseEntity<byte[]> csv(@PathVariable("type") String type,
                                      @RequestParam(name = "period", required = false) String period,
                                      @RequestParam(name = "clientId", required = false) Long clientId) {
        Map<String, Object> r = service.run(type, period, clientId);
        List<Map<String, Object>> columns = (List<Map<String, Object>>) r.get("columns");
        List<Map<String, Object>> rows = (List<Map<String, Object>>) r.get("rows");
        List<String> header = new ArrayList<>();
        for (Map<String, Object> c : columns) {
            header.add((String) c.get("label"));
        }
        List<List<Object>> body = new ArrayList<>();
        for (Map<String, Object> row : rows) {
            List<Object> line = new ArrayList<>();
            for (Map<String, Object> c : columns) {
                line.add(row.get((String) c.get("key")));
            }
            body.add(line);
        }
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=\"" + type + "_report_" + r.get("period") + ".csv\"")
                .contentType(new MediaType("text", "csv", StandardCharsets.UTF_8))
                .body(Csv.build(header, body));
    }

    @PostMapping("/liability/compute")
    public Map<String, Object> compute(@RequestBody ComputeRequest request) {
        return service.computeLiability(request.period(), request.clientId());
    }
}
