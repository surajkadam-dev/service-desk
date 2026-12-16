package com.servicedesk;

import com.servicedesk.service.Dispatch;
import com.servicedesk.reports.*;
import com.servicedesk.enums.TicketPriority;
import java.util.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class OperationsTests {
    private final Dispatch dispatch=new Dispatch(null,40,25,false);
    private Dispatch.Candidate candidate(long id,String skills,boolean available,int count) {
        return new Dispatch.Candidate(id,"Sample",skills,"NETWORKING",4>count&&available,3,count,3,6,4);
    }

    @Test void excludeUnavailableAndFull() {
        assertTrue(dispatch.rank(List.of(candidate(1,"VPN",false,0),candidate(2,"VPN",true,3)),
                "VPN",TicketPriority.HIGH).isEmpty());
    }

    @Test void skillThenStableId() {
        var result=dispatch.rank(List.of(candidate(1,"EMAIL",true,0),candidate(3,"VPN",true,0),
                candidate(2,"VPN,EMAIL",true,0)),"VPN",TicketPriority.CRITICAL);
        assertEquals(List.of(2L,3L,1L),result.stream().map(Dispatch.Match::id).toList());
    }

    private final ReportExporter.Data data=new ReportExporter.Data("DETAILED_INCIDENT","Test",
            List.of(Map.of("title","=SUM(1,2)")));

    @Test void exportRowLimit() {
        var analytics=org.mockito.Mockito.mock(com.servicedesk.analytics.Analytics.class);
        var accounts=org.mockito.Mockito.mock(com.servicedesk.service.Accounts.class);
        var user=org.mockito.Mockito.mock(com.servicedesk.entity.User.class);
        org.mockito.Mockito.when(user.getId()).thenReturn(1L);
        org.mockito.Mockito.when(accounts.current()).thenReturn(user);
        org.mockito.Mockito.when(analytics.report(org.mockito.ArgumentMatchers.any(),org.mockito.ArgumentMatchers.anyString()))
                .thenReturn(Collections.nCopies(1001,Map.of("id",1)));
        var service=new ReportService(analytics,accounts,org.mockito.Mockito.mock(com.servicedesk.service.Journal.class),List.of());
        var day=java.time.LocalDate.of(2026,12,1);
        assertThrows(IllegalArgumentException.class,()->service.preview(new ReportService.Request(
                ReportService.Type.DETAILED_INCIDENT,ReportExporter.Format.CSV,day,day,null,null,null,null,null,null)));
    }

    @Test void safeCsv() throws IOException {
        assertTrue(new String(new CsvReportExporter().render(data),StandardCharsets.UTF_8).contains("'=SUM(1,2)"));
    }
    @Test void readablePdf() throws IOException {
        try(var pdf=org.apache.pdfbox.Loader.loadPDF(new PdfReportExporter().render(data))) {
            assertTrue(new org.apache.pdfbox.text.PDFTextStripper().getText(pdf).contains("DETAILED_INCIDENT"));
        }
    }
    @Test void spreadsheetIsText() throws IOException {
        try(var book=new org.apache.poi.xssf.usermodel.XSSFWorkbook(new ByteArrayInputStream(new ExcelReportExporter().render(data)))) {
            assertEquals("=SUM(1,2)",book.getSheet("Details").getRow(1).getCell(0).getStringCellValue());
        }
    }
}
