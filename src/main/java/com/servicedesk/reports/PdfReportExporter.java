package com.servicedesk.reports;

import java.io.*;
import java.util.*;
import org.apache.pdfbox.pdmodel.*;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.*;
import org.springframework.stereotype.Component;

@Component
public class PdfReportExporter implements ReportExporter {
    public Format format() { return Format.PDF; }
    public String mime() { return "application/pdf"; }

    private void text(PDPageContentStream stream,PDFont font,String value,int x,int y,int size) throws IOException {
        stream.beginText();
        stream.setFont(font,size);
        stream.newLineAtOffset(x,y);
        stream.showText(value.replaceAll("[^ -~]","?"));
        stream.endText();
    }

    public byte[] render(Data data) throws IOException {
        try(var pdf=new PDDocument(); var out=new ByteArrayOutputStream()) {
            var font=new PDType1Font(Standard14Fonts.FontName.COURIER);
            int width=174/data.headers().size();
            List<String> lines=new ArrayList<>();
            for(var row:data.rows()) {
                var values=row.values().stream().map(v->Objects.toString(v,"")).toList();
                int length=values.stream().mapToInt(String::length).max().orElse(0);
                for(int pos=0;pos<=length;pos+=width-1) {
                    var line=new StringBuilder();
                    for(String v:values) line.append(String.format("%-"+width+"s",
                            v.substring(Math.min(pos,v.length()),Math.min(pos+width-1,v.length()))));
                    lines.add(line.toString());
                }
            }
            for(int start=0;start<Math.max(1,lines.size());start+=34) {
                var page=new PDPage(new PDRectangle(842,595));
                pdf.addPage(page);
                try(var s=new PDPageContentStream(pdf,page)) {
                    s.setNonStrokingColor(0.04f,0.22f,0.28f);
                    text(s,font,"SERVICE DESK   /   "+data.title(),36,552,17);
                    String context=data.context();
                    for(int i=0;i<context.length();i+=155)
                        text(s,font,context.substring(i,Math.min(i+155,context.length())),36,530-i/155*10,8);
                    text(s,font,"Matching rows: "+data.rows().size(),36,494,10);
                    StringBuilder head=new StringBuilder();
                    for(String key:data.headers()) head.append(String.format("%-"+width+"s",key));
                    text(s,font,head.toString(),36,459,7);
                    for(int i=start;i<Math.min(start+34,lines.size());i++)
                        text(s,font,lines.get(i),36,440-(i-start)*12,7);
                    text(s,font,"Page "+pdf.getNumberOfPages(),740,20,9);
                }
            }
            if(!data.rows().isEmpty()) {
                var dataset=new org.jfree.data.category.DefaultCategoryDataset();
                data.analysis().entrySet().stream().sorted(Map.Entry.<String,Double>comparingByValue().reversed())
                        .limit(10).forEach(e->dataset.addValue(e.getValue(),"Total",e.getKey()));
                var chart=org.jfree.chart.ChartFactory.createBarChart("Distribution · Top 10",null,null,dataset,
                        org.jfree.chart.plot.PlotOrientation.HORIZONTAL,false,false,false);
                chart.setBackgroundPaint(java.awt.Color.WHITE);
                chart.getCategoryPlot().getRenderer().setSeriesPaint(0,new java.awt.Color(10,120,115));
                var image=org.apache.pdfbox.pdmodel.graphics.image.LosslessFactory.createFromImage(pdf,
                        chart.createBufferedImage(1400,760));
                var page=new PDPage(new PDRectangle(842,595));
                pdf.addPage(page);
                try(var s=new PDPageContentStream(pdf,page)) {
                    text(s,font,"SERVICE DESK   /   "+data.title(),36,552,17);
                    s.drawImage(image,36,75,770,418);
                    text(s,font,"Page "+pdf.getNumberOfPages(),740,20,9);
                }
            }
            pdf.save(out);
            return out.toByteArray();
        }
    }
}
