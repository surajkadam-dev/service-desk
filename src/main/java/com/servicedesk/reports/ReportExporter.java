package com.servicedesk.reports;

import java.util.*;
import java.io.*;

public interface ReportExporter {
    enum Format { CSV, XLSX, PDF }
    record Data(String title,String context,List<Map<String,Object>> rows) {
        public Map<String,Double> analysis() {
            Map<String,Double> summary=new java.util.TreeMap<>();
            for(var row:rows) {
                String dimension=java.util.stream.Stream.of("status","action","outcome","asset_type","label","name","breached","tag")
                        .filter(row::containsKey).findFirst().orElse(null);
                if(dimension==null) {
                    row.forEach((key,v)->{ if(v instanceof Number n) summary.put(key,n.doubleValue()); });
                    continue;
                }
                String label=java.util.Objects.toString(row.get(dimension),"Unallocated");
                Object metric=row.getOrDefault("amount",row.getOrDefault("workload",row.getOrDefault("total",1)));
                summary.merge(label,((Number)metric).doubleValue(),Double::sum);
            }
            return summary;
        }

        List<String> headers() { return rows.isEmpty()?List.of("No matching records"):List.copyOf(rows.getFirst().keySet()); }
    }
    Format format();
    String mime();
    byte[] render(Data data) throws IOException;
}
