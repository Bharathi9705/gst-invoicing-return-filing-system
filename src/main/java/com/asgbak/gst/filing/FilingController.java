package com.asgbak.gst.filing;

import java.security.Principal;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/filing")
public class FilingController {

    public record GenerateRequest(String period) {
    }

    private final FilingService service;

    public FilingController(FilingService service) {
        this.service = service;
    }

    @GetMapping
    public Map<String, Object> list(@RequestParam(name = "clientId", required = false) Long clientId,
                                    @RequestParam(name = "period", required = false) String period,
                                    @RequestParam(name = "status", required = false) String status,
                                    @RequestParam(name = "type", required = false) String type,
                                    @RequestParam(name = "q", required = false) String q,
                                    @RequestParam(name = "page", defaultValue = "1") int page,
                                    @RequestParam(name = "size", defaultValue = "25") int size) {
        return service.list(clientId, period, status, type, q, page, size);
    }

    @GetMapping("/summary")
    public Map<String, Object> summary(@RequestParam(name = "period", required = false) String period) {
        return Map.of("counts", service.summary(period), "overdueClients", service.overdueClients(10));
    }

    @GetMapping("/by-client")
    public Map<String, Object> byClient(@RequestParam(name = "period", required = false) String period,
                                        @RequestParam(name = "q", required = false) String q,
                                        @RequestParam(name = "page", defaultValue = "1") int page,
                                        @RequestParam(name = "size", defaultValue = "25") int size) {
        return service.byClient(period, q, page, size);
    }

    @PostMapping("/generate")
    public Map<String, Object> generate(@RequestBody GenerateRequest request) {
        return service.generate(request.period());
    }

    @PutMapping("/{id}")
    public Map<String, Object> update(@PathVariable("id") long id, @RequestBody FilingService.UpdateRequest request,
                                      Principal principal) {
        return service.update(id, request, principal.getName());
    }
}
