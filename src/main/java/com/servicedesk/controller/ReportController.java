package com.servicedesk.controller;

import com.servicedesk.reports.ReportService;
import com.servicedesk.service.Management;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import jakarta.validation.Valid;
import java.util.*;
import java.io.IOException;

@RestController
@RequestMapping("/api/reports")
public class ReportController {
    private final ReportService reports;
    private final Management management;
    public ReportController(ReportService reports,Management management) {
        this.reports=reports;
        this.management=management;
    }

    @GetMapping("/types")
    public ReportService.Type[] types() { return ReportService.Type.values(); }

    @GetMapping("/history")
    public List<Map<String,Object>> history(@RequestParam(defaultValue="0") int page) {
        return management.auditLog("REPORT_",page);
    }

    @PostMapping("/preview")
    public List<Map<String,Object>> preview(@Valid @RequestBody ReportService.Request input) {
        return reports.preview(input);
    }

    @PostMapping("/download")
    public ResponseEntity<byte[]> download(@Valid @RequestBody ReportService.Request input) throws IOException {
        var file=reports.download(input);
        return ResponseEntity.ok().contentType(MediaType.parseMediaType(file.mime()))
                .header("Content-Disposition","attachment; filename="+file.filename()).body(file.contents());
    }
}
