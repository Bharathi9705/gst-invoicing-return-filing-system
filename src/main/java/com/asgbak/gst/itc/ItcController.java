package com.asgbak.gst.itc;

import java.util.Map;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/itc")
public class ItcController {
    private final ItcService service;

    public ItcController(ItcService service) {
        this.service = service;
    }

    @GetMapping("/summary")
    public Map<String, Object> summary(@RequestParam(name = "clientId", required = false) Long clientId,
                                       @RequestParam(name = "period", required = false) String period) {
        return service.summary(clientId, period);
    }

    @GetMapping("/reconciliation")
    public Map<String, Object> reconciliation(@RequestParam(name = "clientId", required = false) Long clientId,
                                              @RequestParam(name = "period", required = false) String period,
                                              @RequestParam(name = "status", required = false) String status,
                                              @RequestParam(name = "page", defaultValue = "1") int page,
                                              @RequestParam(name = "size", defaultValue = "50") int size) {
        return service.reconciliation(clientId, period, status, page, size);
    }

    @GetMapping("/missing")
    public Map<String, Object> missing(@RequestParam(name = "clientId", required = false) Long clientId,
                                       @RequestParam(name = "period", required = false) String period) {
        return service.missing(clientId, period);
    }

    @GetMapping("/ledger")
    public Map<String, Object> ledger(@RequestParam(name = "clientId", required = false) Long clientId,
                                      @RequestParam(name = "period", required = false) String period,
                                      @RequestParam(name = "q", required = false) String q,
                                      @RequestParam(name = "page", defaultValue = "1") int page,
                                      @RequestParam(name = "size", defaultValue = "25") int size) {
        return service.ledger(clientId, period, q, page, size);
    }

    @PostMapping("/ledger")
    public Map<String, Object> add(@RequestBody ItcService.LedgerRequest request) {
        return service.addEntry(request);
    }

    @PostMapping("/import")
    public Map<String, Object> importCsv(@RequestBody ItcService.ImportRequest request) {
        return service.importCsv(request);
    }

    @DeleteMapping("/ledger/{id}")
    public Map<String, Object> delete(@PathVariable("id") long id) {
        return service.deleteEntry(id);
    }
}
