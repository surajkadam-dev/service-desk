package com.servicedesk.reports;

import java.io.*;
import java.nio.charset.StandardCharsets;
import org.apache.commons.csv.*;
import org.springframework.stereotype.Component;

@Component
public class CsvReportExporter implements ReportExporter {
    public Format format() { return Format.CSV; }
    public String mime() { return "text/csv;charset=UTF-8"; }

    private Object safe(Object value) {
        if(value instanceof String text && text.matches("(?s)^[\\p{Z}\\p{C}]*[=+@\\-＝＋＠－].*")) return "'"+text;
        return value;
    }

    public byte[] render(Data data) throws IOException {
        var out=new StringWriter();
        try(var csv=new CSVPrinter(out,CSVFormat.DEFAULT)) {
            csv.printRecord(data.headers());
            for(var row:data.rows()) csv.printRecord(row.values().stream().map(this::safe).toList());
        }
        return out.toString().getBytes(StandardCharsets.UTF_8);
    }
}
