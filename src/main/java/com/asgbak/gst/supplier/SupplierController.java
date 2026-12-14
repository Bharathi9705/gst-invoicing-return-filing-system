package com.asgbak.gst.supplier;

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
@RequestMapping("/api/suppliers")
public class SupplierController {
    private final SupplierService service;

    public SupplierController(SupplierService service) {
        this.service = service;
    }

    @GetMapping
    public Map<String, Object> list(@RequestParam(name = "clientId", required = false) Long clientId,
                                    @RequestParam(name = "q", required = false) String q,
                                    @RequestParam(name = "status", required = false) String status,
                                    @RequestParam(name = "page", defaultValue = "1") int page,
                                    @RequestParam(name = "size", defaultValue = "25") int size) {
        return service.list(clientId, q, status, page, size);
    }

    @GetMapping("/{id}")
    public Map<String, Object> get(@PathVariable("id") long id) {
        return service.get(id);
    }

    @PostMapping
    public Map<String, Object> create(@RequestBody SupplierService.SupplierRequest request) {
        return service.create(request);
    }

    @PutMapping("/{id}")
    public Map<String, Object> update(@PathVariable("id") long id, @RequestBody SupplierService.SupplierRequest request) {
        return service.update(id, request);
    }
}
