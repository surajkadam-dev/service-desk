package com.servicedesk.reports;

import com.servicedesk.analytics.Analytics;
import com.servicedesk.enums.*;
import com.servicedesk.service.*;
import java.time.*;
import java.util.*;
import java.io.IOException;
import jakarta.validation.constraints.NotNull;
import org.springframework.stereotype.Service;
import org.springframework.security.access.prepost.PreAuthorize;

@Service
@PreAuthorize("hasRole('ADMIN')")
public class ReportService {
    public enum Type { TICKET_SUMMARY, DETAILED_INCIDENT, ENGINEER_PERFORMANCE, ENGINEER_WORKLOAD, SLA_COMPLIANCE,
        SLA_ESCALATION, ASSET_INVENTORY, ASSET_MAINTENANCE, DEPARTMENT_PERFORMANCE, AUDIT_SECURITY, EXECUTIVE_SUMMARY }
    public record Request(@NotNull Type reportType,@NotNull ReportExporter.Format format,
                          @NotNull LocalDate fromDate,@NotNull LocalDate toDate,Long departmentId,Long engineerId,
                          TicketStatus status,TicketPriority priority,@jakarta.validation.constraints.Pattern(regexp="[A-Z][A-Z0-9_]{0,49}") String category,Management.Type assetType) {
        Analytics.Filter filter() {
            if(category!=null && !category.matches("[A-Z][A-Z0-9_]{0,49}")) throw new IllegalArgumentException();
            if ((reportType.name().startsWith("ASSET") || reportType==Type.AUDIT_SECURITY)
                    && (engineerId!=null || category!=null || priority!=null || status!=null)) throw new IllegalArgumentException();
            if(reportType==Type.AUDIT_SECURITY && (departmentId!=null || assetType!=null)) throw new IllegalArgumentException();
            return new Analytics.Filter(fromDate,toDate,departmentId,engineerId,status,priority,category,assetType,null);
        }
    }
    public record File(String filename,String mime,byte[] contents) {}
    private final Analytics analytics;
    private final Accounts accounts;
    private final Journal journal;
    private final List<ReportExporter> exporters;

    public ReportService(Analytics analytics,Accounts accounts,Journal journal,List<ReportExporter> exporters) {
        this.analytics=analytics;
        this.accounts=accounts;
        this.journal=journal;
        this.exporters=exporters;
    }

    private ReportExporter.Data data(Request request,long actor) {
        var filter=request.filter();
        var rows=analytics.report(filter,request.reportType.name());
        if(rows.size()>1000) throw new IllegalArgumentException("Narrow selection");
        return new ReportExporter.Data(request.reportType.name(),Instant.now()+" UTC / User "+actor+" / "+filter,rows);
    }

    public List<Map<String,Object>> preview(Request request) {
        long actor=accounts.current().getId();
        boolean success=false;
        try {
            var rows=data(request,actor).rows();
            success=true;
            return rows.stream().limit(25).toList();
        } finally {
            journal.audit(actor,"REPORT_PREVIEW",null,request.toString().substring(0,Math.min(500,request.toString().length())),success);
        }
    }

    public File download(Request request) throws IOException {
        long actor=accounts.current().getId();
        boolean success=false;
        try {
            var exporter=exporters.stream().filter(e->e.format()==request.format).findFirst().orElseThrow();
            byte[] bytes=exporter.render(data(request,actor));
            success=true;
            return new File(request.reportType+"."+request.format.name().toLowerCase(Locale.ROOT),exporter.mime(),bytes);
        } finally {
            journal.audit(actor,"REPORT_DOWNLOAD",null,request.toString().substring(0,Math.min(500,request.toString().length())),success);
        }
    }
}
