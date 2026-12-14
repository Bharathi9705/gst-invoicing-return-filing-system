package com.asgbak.gst.returns;

import com.asgbak.gst.common.Db;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/returns")
public class ReturnsController {
    private final ReturnsService service;

    public ReturnsController(ReturnsService service) {
        this.service = service;
    }

    @GetMapping
    public Map<String, Object> view(@RequestParam(name = "period", required = false) String period) {
        return service.view(period);
    }

    @PostMapping("/gstr3b")
    public Map<String, Object> generate(@RequestParam(name = "period") String period) {
        service.generateGstr3b(period);
        return Db.map("message", "GSTR-3B summary generated for " + period);
    }
}
