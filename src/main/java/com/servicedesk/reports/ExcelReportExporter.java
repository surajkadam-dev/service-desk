package com.servicedesk.reports;

import java.io.*;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.streaming.SXSSFWorkbook;
import org.springframework.stereotype.Component;

@Component
public class ExcelReportExporter implements ReportExporter {
    public Format format() { return Format.XLSX; }
    public String mime() { return "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"; }

    public byte[] render(Data data) throws IOException {
        try(var book=new SXSSFWorkbook(100); var output=new ByteArrayOutputStream()) {
            var style=book.createCellStyle();
            var font=book.createFont();
            font.setBold(true);
            font.setColor(IndexedColors.WHITE.getIndex());
            style.setFont(font);
            style.setFillForegroundColor(IndexedColors.DARK_TEAL.getIndex());
            style.setFillPattern(FillPatternType.SOLID_FOREGROUND);
            var date=book.createCellStyle();
            date.setDataFormat(book.createDataFormat().getFormat("yyyy-mm-dd hh:mm"));
            var summary=book.createSheet("Summary");
            summary.setColumnWidth(0,20000);
            summary.createRow(0).createCell(0).setCellValue(data.title());
            summary.getRow(0).getCell(0).setCellStyle(style);
            summary.createRow(1).createCell(0).setCellValue(data.context());
            summary.createRow(2).createCell(0).setCellValue("Rows: "+data.rows().size());
            var sheet=book.createSheet("Details");
            var head=sheet.createRow(0);
            int index=0;
            for(String key:data.headers()) {
                sheet.setColumnWidth(index,6400);
                var cell=head.createCell(index++);
                cell.setCellValue(key);
                cell.setCellStyle(style);
            }
            int line=1;
            for(var record:data.rows()) {
                var row=sheet.createRow(line++);
                int column=0;
                for(Object value:record.values()) {
                    var cell=row.createCell(column++);
                    if(value instanceof Number n) cell.setCellValue(n.doubleValue());
                    else if(value instanceof java.util.Date d) { cell.setCellValue(d); cell.setCellStyle(date); }
                    else cell.setCellValue(value==null?"":value.toString());
                }
            }
            sheet.createFreezePane(0,1);
            sheet.setAutoFilter(new CellRangeAddress(0,line-1,0,index-1));
            var analysis=book.createSheet("Analysis");
            analysis.setColumnWidth(0,10000);
            var headers=analysis.createRow(0);
            for(int i=0;i<2;i++){
                var cell=headers.createCell(i);
                cell.setCellValue(i==0?"Group":"Total");
                cell.setCellStyle(style);
            }
            int n=1;
            for(var entry:data.analysis().entrySet()) {
                var row=analysis.createRow(n++);
                row.createCell(0).setCellValue(entry.getKey());
                row.createCell(1).setCellValue(entry.getValue());
            }
            analysis.createFreezePane(0,1);
            book.write(output);
            return output.toByteArray();
        }
    }
}
