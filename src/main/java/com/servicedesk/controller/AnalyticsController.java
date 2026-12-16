package com.servicedesk.controller;

import com.servicedesk.analytics.Analytics;
import java.util.Map;
import org.springframework.web.bind.annotation.*;

@RestController
public class AnalyticsController {
    private final Analytics analytics;
    public AnalyticsController(Analytics analytics) { this.analytics=analytics; }

    @GetMapping("/api/analytics/overview")
    public Map<String,Object> overview(Analytics.Filter filter) { return analytics.overview(filter); }

    @GetMapping("/api/analytics/ticket-trends")
    public java.util.List<Map<String,Object>> ticketTrends(Analytics.Filter filter) {
        return analytics.chart(filter,"created resolved");
    }

    @GetMapping("/api/analytics/status-distribution")
    public java.util.List<Map<String,Object>> statusDistribution(Analytics.Filter filter) {
        return analytics.chart(filter,"status");
    }

    @GetMapping("/api/analytics/priority-distribution")
    public java.util.List<Map<String,Object>> priorityDistribution(Analytics.Filter filter) {
        return analytics.chart(filter,"priority");
    }

    @GetMapping("/api/analytics/category-distribution")
    public java.util.List<Map<String,Object>> categoryDistribution(Analytics.Filter filter) {
        return analytics.chart(filter,"category");
    }

    @GetMapping("/api/analytics/engineer-performance")
    public java.util.List<Map<String,Object>> engineerPerformance(Analytics.Filter filter) {
        return analytics.chart(filter,"performance");
    }

    @GetMapping("/api/analytics/engineer-workload")
    public java.util.List<Map<String,Object>> engineerWorkload(Analytics.Filter filter) {
        return analytics.chart(filter,"workload");
    }

    @GetMapping("/api/analytics/sla-compliance")
    public java.util.List<Map<String,Object>> slaCompliance(Analytics.Filter filter) {
        return analytics.chart(filter,"sla");
    }

    @GetMapping("/api/analytics/sla-trends")
    public java.util.List<Map<String,Object>> slaTrends(Analytics.Filter filter) {
        return analytics.chart(filter,"breaches");
    }

    @GetMapping("/api/analytics/departments")
    public java.util.List<Map<String,Object>> departments(Analytics.Filter filter) {
        return analytics.chart(filter,"departments");
    }

    @GetMapping("/api/analytics/asset-incidents")
    public java.util.List<Map<String,Object>> assetIncidents(Analytics.Filter filter) {
        return analytics.chart(filter,"incidents");
    }

    @GetMapping("/api/analytics/asset-status")
    public java.util.List<Map<String,Object>> assetStatus(Analytics.Filter filter) {
        return analytics.chart(filter,"assetStatus");
    }

    @GetMapping("/api/analytics/resolution-trends")
    public java.util.List<Map<String,Object>> resolutionTrends(Analytics.Filter filter) {
        return analytics.chart(filter,"minutes");
    }

    @GetMapping("/api/analytics/reopening-trends")
    public java.util.List<Map<String,Object>> reopeningTrends(Analytics.Filter filter) {
        return analytics.chart(filter,"reopened");
    }

    @GetMapping("/api/work/summary")
    public Map<String,Object> personal() { return analytics.personal(); }
}
