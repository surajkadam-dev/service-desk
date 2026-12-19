package com.servicedesk;

import com.servicedesk.repository.*;
import com.servicedesk.security.Tokens;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.HttpMethod;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties={
        "spring.datasource.url=jdbc:h2:mem:desk;MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
        "spring.datasource.username=sa", "spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=update", "JWT_SECRET=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
        "JWT_ISSUER=test", "JWT_AUDIENCE=desk", "JWT_EXPIRATION=900",
        "DOCS_ENABLED=true","ADMIN_ENABLED=true", "ADMIN_EMAIL=root@example.org", "ADMIN_PASSWORD=test-only-123"})
@AutoConfigureMockMvc
class ServiceDeskApplicationTests {
    @org.springframework.test.context.DynamicPropertySource
    static void isolatedDatabase(org.springframework.test.context.DynamicPropertyRegistry registry) {
        String secret=System.getenv("DESK_EPHEMERAL_TEST_PASSWORD");
        if(secret!=null && !secret.isBlank()) {
            registry.add("spring.datasource.url",()->"jdbc:mysql://127.0.0.1:13317/desk_isolated_test?connectionTimeZone=UTC&forceConnectionTimeZoneToSession=true");
            registry.add("spring.datasource.username",()->"desk_test");
            registry.add("spring.datasource.password",()->secret);
        }
    }

    @Autowired org.springframework.jdbc.core.JdbcTemplate db;
    @Autowired com.servicedesk.service.Journal journal;
    @Autowired org.springframework.transaction.support.TransactionTemplate transactions;
    @Autowired com.servicedesk.service.Sessions sessions;
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired TicketRepository tickets;
    @Autowired UserRepository users;

    private JsonNode call(String route, String token, Object body, int expected) throws Exception {
        String[] parts = route.split(" ");
        var builder = request(HttpMethod.valueOf(parts[0]), "/api/" + parts[1]);
        if (token != null) builder.header("Authorization", "Bearer " + token);
        if (body != null) builder.contentType("application/json").content(json.writeValueAsBytes(body));
        var response = mvc.perform(builder).andExpect(status().is(expected)).andReturn().getResponse();
        return json.readTree(response.getContentAsByteArray());
    }

    private Map<String,String> credentials(String name) {
        return new HashMap<>(Map.of("email", name + "@example.org", "password", "test-only-123"));
    }

    private long register(String name) throws Exception {
        var body = credentials(name);
        var issued = call("POST admin/employee-registrations", administratorToken(),
                Map.of("employeeId", "EMP-" + name, "email", body.get("email")), 201);
        body.put("employeeId", issued.get("employeeId").asString());
        body.put("registrationCode", issued.get("registrationCode").asString());
        body.put("name", name);
        var result = call("POST auth/register", null, body, 201);
        assertEquals("EMPLOYEE", result.get("role").asString());
        assertFalse(result.has("passwordHash"));
        return result.get("id").asLong();
    }

    private String administratorToken() {
        var root = credentials("root");
        return sessions.login(new com.servicedesk.dto.auth.Login(root.get("email"), root.get("password")))
                .token().accessToken();
    }

    @Test
    void registrationLifecycle() throws Exception {
        String admin = administratorToken();
        String path = "admin/employee-registrations";
        var body = credentials("onboard");
        body.put("name", "New employee");
        body.put("employeeId", " it-0042 ");
        var input = Map.of("employeeId", body.get("employeeId"), "email", body.get("email"));
        var response = mvc.perform(request(HttpMethod.POST, "/api/" + path)
                        .header("Authorization", "Bearer " + admin)
                        .contentType("application/json").content(json.writeValueAsBytes(input)))
                .andExpect(status().isCreated()).andReturn().getResponse();
        assertTrue(response.getHeader("Cache-Control").contains("no-store"));
        var issued = json.readTree(response.getContentAsByteArray());
        assertEquals("IT-0042", issued.get("employeeId").asString());
        String item = path + "/" + issued.get("id").asLong();
        body.put("registrationCode", issued.get("registrationCode").asString());
        var replacement = call("POST " + item + "/regenerate", admin, null, 200);
        var failure = call("POST auth/register", null, body, 400);
        body.put("registrationCode", replacement.get("registrationCode").asString());
        var created = call("POST auth/register", null, body, 201);
        assertEquals("EMPLOYEE", created.get("role").asString());
        assertEquals("IT-0042", users.findByEmail(body.get("email")).orElseThrow().getEmployeeId());
        var replay = call("POST auth/register", null, body, 400);
        assertEquals(failure.get("message"), replay.get("message"));
        call("PATCH " + item + "/revoke", admin, null, 409);
        var rows = call("GET " + path + "?status=REGISTERED", admin, null, 200).get("items");
        assertFalse(rows.isEmpty());
        for (var row : rows) {
            assertEquals("REGISTERED", row.get("status").asString());
            assertFalse(row.has("registrationCode") || row.has("codeHash"));
        }
        var unused = call("POST " + path, admin,
                Map.of("employeeId","IT-0043","email","unused@example.org"), 201);
        call("PATCH " + path + "/" + unused.get("id").asLong() + "/revoke", admin, null, 204);
    }

    private String login(String name) throws Exception {
        return call("POST auth/login", null, credentials(name), 200).get("accessToken").asString();
    }

    @Test
    void limitRepeatedInvalidBodies() throws Exception {
        for (int i = 0; i < 62; i++) {
            var result = mvc.perform(request(HttpMethod.POST, "/api/auth/login")
                    .with(req -> { req.setRemoteAddr("192.0.2.1"); return req; })
                    .contentType("application/json").content("{}")).andReturn();
            if (result.getResponse().getStatus() == 429) return;
            assertEquals(400, result.getResponse().getStatus());
        }
        fail("No rate limit");
    }

    @Test
    void passwordAndRevocation() throws Exception {
        register("security");
        String one=login("security");
        String sid=call("GET auth/sessions",one,null,200).get(0).get("id").asString();
        call("DELETE auth/sessions/"+sid,one,null,204);
        call("GET auth/me",one,null,401);
        String two=login("security");
        call("POST auth/password",two,Map.of("current","test-only-123","next","changed-pass"),204);
        call("GET auth/me",two,null,401);
        call("POST auth/login",null,credentials("security"),401);
    }

    @Test
    void apiDescription() throws Exception {
        var bytes=mvc.perform(request(HttpMethod.GET,"/v3/api-docs")).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsByteArray();
        var paths=json.readTree(bytes).get("paths");
        assertTrue(paths.has("/api/tickets/{id}/action"));
        assertTrue(paths.has("/api/reports/download"));
        java.nio.file.Files.write(java.nio.file.Path.of("target","openapi.json"),bytes);
    }

    @Test
    void rejectBadRequests() throws Exception {
        var body = credentials("unsafe");
        call("POST auth/register", null, body, 400);
        body.put("name", "unsafe");
        body.put("role", "ADMIN");
        call("POST auth/register", null, body, 400);
        call("POST auth/login", null, credentials("unknown"), 401);
        call("GET auth/me", null, null, 401);
        call("GET auth/me", "broken", null, 401);
        var expired = new Tokens("AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=", "test", "desk", 1).issue(1L);
        Thread.sleep(1100);
        call("GET auth/me", expired.accessToken(), null, 401);
    }

    @Test
    void rotateAndDetectReplay() throws Exception {
        var response=mvc.perform(request(HttpMethod.POST,"/api/auth/login").contentType("application/json")
                .content(json.writeValueAsBytes(credentials("root")))).andExpect(status().isOk()).andReturn().getResponse();
        var cookie=response.getCookie("desk_refresh");
        assertTrue(cookie.isHttpOnly());
        assertTrue(cookie.getSecure());
        mvc.perform(request(HttpMethod.POST,"/api/auth/refresh").cookie(cookie)).andExpect(status().isForbidden());
        var rotated=mvc.perform(request(HttpMethod.POST,"/api/auth/refresh").cookie(cookie).header("X-Desk","refresh"))
                .andExpect(status().isOk()).andReturn().getResponse();
        String access=json.readTree(rotated.getContentAsByteArray()).get("accessToken").asString();
        call("GET auth/me",access,null,200);
        int signature=access.lastIndexOf('.')+1;
        call("GET auth/me",access.substring(0,signature)+(access.charAt(signature)=='a'?'b':'a')+access.substring(signature+1),null,401);
        mvc.perform(request(HttpMethod.POST,"/api/auth/refresh").cookie(cookie).header("X-Desk","refresh"))
                .andExpect(status().isUnauthorized());
        call("GET auth/me",access,null,401);
    }

    @Test
    void simultaneousRotationRevokesFamily() throws Exception {
        var first=sessions.login(new com.servicedesk.dto.auth.Login("root@example.org","test-only-123"));
        try(var pool=java.util.concurrent.Executors.newFixedThreadPool(2)) {
            var gate=new java.util.concurrent.CyclicBarrier(2);
            java.util.concurrent.Callable<Boolean> work=()->{
                gate.await();
                try { sessions.rotate(first.refresh()); return true; }
                catch(org.springframework.security.authentication.BadCredentialsException expected) { return false; }
            };
            var a=pool.submit(work);
            var b=pool.submit(work);
            assertNotEquals(a.get(),b.get());
            call("GET auth/me",first.token().accessToken(),null,401);
        }
    }

    @Test
    void deskWorkflow() throws Exception {
        long employeeId = register("employee");
        var duplicate = credentials("EMPLOYEE");
        duplicate.put("name", "again");
        call("POST auth/register", null, duplicate, 400);
        long engineerId = register("engineer");
        long otherId = register("other");
        String admin = login("root"), employee = login("employee"), engineer = login("engineer"), other = login("other");
        long adminId = users.findByEmail("root@example.org").orElseThrow().getId();
        call("PATCH users/"+adminId+"/role", admin, Map.of("role","EMPLOYEE"), 409);
        call("GET users", employee, null, 403);
        call("GET users", admin, null, 200);
        call("PATCH users/"+employeeId+"/role", admin, Map.of("role",0), 400);
        call("GET tickets/987654", admin, null, 404);
        call("POST tickets", employee, Map.of("title","WiFi","description","Offline","priority","INVALID"), 400);
        call("GET tickets", employee, null, 403);
        var created = call("POST tickets", employee,
                Map.of("title","WiFi","description","Offline","priority","HIGH"), 201);
        assertEquals("OPEN", created.get("status").asString());
        assertEquals(1800,java.time.Duration.between(java.time.Instant.parse(created.get("createdAt").asString()),
                java.time.Instant.parse(created.get("responseDue").asString())).toSeconds());
        long id = created.get("id").asLong();
        String path = "tickets/"+id;
        String patch = "PATCH "+path;
        call("GET "+path, other, null, 403);
        call("GET tickets/assigned", engineer, null, 403);
        for (long user : List.of(engineerId, otherId))
            call("PATCH users/"+user+"/role", admin, Map.of("role","ENGINEER"), 200);
        call("GET users/engineers", admin, null, 200);
        call("GET auth/me", engineer, null, 200);
        call("GET "+path, other, null, 403);
        call(patch+"/assign", admin, Map.of("engineerId",employeeId), 409);
        var assignment = Map.of("engineerId", engineerId);
        call(patch+"/assign", employee, assignment, 403);
        call(patch+"/assign", admin, assignment, 200);
        call("PATCH users/"+engineerId+"/role", admin, Map.of("role","EMPLOYEE"), 409);
        var resolution = Map.of("resolution","Fixed");
        call(patch+"/resolve", engineer, resolution, 409);
        call(patch+"/start", other, null, 403);
        var stale = tickets.findById(id).orElseThrow();
        call(patch+"/start", engineer, null, 200);
        assertThrows(OptimisticLockingFailureException.class, () -> tickets.saveAndFlush(stale));
        call(patch+"/resolve", other, resolution, 403);
        call(patch+"/resolve", engineer, Map.of("resolution"," "), 400);
        call(patch+"/resolve", engineer, resolution, 200);
        call(patch+"/start", engineer, null, 409);
        assertEquals("RESOLVED", call("GET "+path, employee, null, 200).get("status").asString());
        assertEquals(1, call("GET tickets/assigned?size=1&status=RESOLVED&priority=HIGH", engineer, null, 200)
                .get("total").asInt());
        assertEquals(0, call("GET tickets/me?priority=LOW", employee, null, 200).get("total").asInt());
        call("GET tickets?sort=passwordHash", admin, null, 400);
        call("GET tickets?size=101", admin, null, 400);
        call("GET tickets", admin, null, 200);
        call("GET dashboard/stats", admin, null, 200);
        call("GET analytics/overview",employee,null,403);
        var overview=call("GET analytics/overview",admin,null,200);
        assertEquals(1,overview.get("metrics").get("total").asInt());
        assertEquals(100,overview.get("metrics").get("resolutionRate").asInt());
        for(String chart:List.of("ticket-trends","status-distribution","priority-distribution","category-distribution","engineer-performance","engineer-workload","sla-compliance","sla-trends","departments","asset-incidents","asset-status","resolution-trends","reopening-trends"))
            assertTrue(call("GET analytics/"+chart+"?grouping=WEEK",admin,null,200).isArray());
        call("POST reports/download",admin,Map.of("reportType","TICKET_SUMMARY","format","PDF",
                "fromDate","2020-01-01","toDate","2026-01-01"),400);
        for(String format:List.of("PDF","CSV","XLSX")){
            var now=java.time.LocalDate.now(java.time.ZoneOffset.UTC);
            var report=Map.of("reportType","TICKET_SUMMARY","format",format,"fromDate",now.minusDays(1),"toDate",now);
            var response=mvc.perform(request(HttpMethod.POST,"/api/reports/download").header("Authorization","Bearer "+admin)
                    .contentType("application/json").content(json.writeValueAsBytes(report))).andExpect(status().isOk())
                    .andReturn().getResponse();
            assertTrue(response.getHeader("Content-Disposition").startsWith("attachment"));
            assertTrue(response.getContentAsByteArray().length>10);
        }
        call("GET reports/types",employee,null,403);
        for(var type:com.servicedesk.reports.ReportService.Type.values()) {
            var today=java.time.LocalDate.now(java.time.ZoneOffset.UTC);
            var body=Map.of("reportType",type.name(),"format","CSV","fromDate",today.minusDays(7),"toDate",today);
            call("POST reports/preview",admin,body,200);
        }
        call("GET work/summary",employee,null,200);
        call("GET work/notifications",employee,null,200);
        call("PUT admin/engineers/"+engineerId,admin,Map.of("skills","VPN","specialty","VPN","capacity",3,"experience",2,"available",true),204);
        call("GET "+path+"/recommendations",admin,null,200);
        call("POST "+path+"/comments",engineer,Map.of("text","private diagnostic","internal",true),204);
        assertFalse(call("GET "+path+"/history",employee,null,200).toString().contains("private diagnostic"));
        call(patch+"/action",employee,Map.of("action","REOPEN","reason","Regression"),200);
        call(patch+"/start",engineer,null,200);
        call(patch+"/action",engineer,Map.of("action","HOLD","reason","Waiting"),200);
        call(patch+"/action",engineer,Map.of("action","RESUME"),200);
        call(patch+"/resolve",engineer,resolution,200);
        call(patch+"/action",employee,Map.of("action","CLOSE"),200);
        call("POST admin/departments",admin,Map.of("name","Support","code","SUP","active",true),204);
        call("PUT admin/catalogue",admin,Map.of("kind","CATEGORY","code","TELEPHONY","active",true),204);
        call("PATCH admin/people/"+adminId,admin,Map.of("active",false),409);
        call("PATCH admin/people/"+employeeId,admin,Map.of("departmentId",1,"active",false),204);
        call("GET auth/me",employee,null,401);
        call("PATCH admin/people/"+employeeId,admin,Map.of("departmentId",1,"active",true),204);
        call("GET auth/me",employee,null,401);
        employee=login("employee");
        call("POST admin/assets",admin,Map.of("tag","LT-001","name","Laptop","type","LAPTOP"),204);
        call("PATCH admin/assets/1",admin,Map.of("action","ASSIGN","ownerId",employeeId),204);
        assertEquals(1,call("GET work/assets",employee,null,200).size());
        assertEquals(0,call("GET work/assets",other,null,200).size());
        call("PATCH admin/assets/1",admin,Map.of("action","MAINTENANCE","note","Repair","engineerId",otherId,"cost",25),204);
        assertEquals(2,call("GET admin/assets/1/history",admin,null,200).size());
        assertFalse(call("GET admin/audit?action=ROLE_CHANGE",admin,null,200).isEmpty());
        assertTrue(call("GET work/notifications/unread",employee,null,200).asInt()>0);
        call("PATCH users/"+engineerId+"/role", admin, Map.of("role","EMPLOYEE"), 200);
        call("GET tickets/assigned", engineer, null, 403);
        call("PUT admin/engineers/"+otherId,admin,Map.of("skills","VPN","specialty","VPN","capacity",1,"experience",1,"available",true),204);
        var input=Map.of("title","VPN","description","Disconnected","priority","CRITICAL");
        long a=call("POST tickets",employee,input,201).get("id").asLong();
        long b=call("POST tickets",employee,input,201).get("id").asLong();
        db.update("update tickets set response_due=? where id=?",java.sql.Timestamp.from(java.time.Instant.now().minusSeconds(60)),a);
        db.update("update tickets set response_due=? where id=?",java.sql.Timestamp.from(java.time.Instant.now().plusSeconds(300)),b);
        assertEquals(1,call("GET analytics/overview?priority=CRITICAL",admin,null,200).get("metrics").get("at_risk").asInt());
        var fixed=java.time.Clock.fixed(java.time.Instant.now(),java.time.ZoneOffset.UTC);
        var monitor=new com.servicedesk.service.Timeline(db,fixed,journal);
        transactions.executeWithoutResult(tx->monitor.monitor());
        transactions.executeWithoutResult(tx->monitor.monitor());
        assertEquals(1,db.queryForObject("select count(*) from activity where ticket_id=? and action='SLA_BREACHED'",Integer.class,a));
        assertEquals(1,db.queryForObject("select count(*) from activity where ticket_id=? and action='SLA_WARNING'",Integer.class,b));
        try(var pool=java.util.concurrent.Executors.newFixedThreadPool(2)) {
            var gate=new java.util.concurrent.CyclicBarrier(2);
            var futures=List.of(a,b).stream().map(ticket->pool.submit(()->{
                gate.await();
                return mvc.perform(request(HttpMethod.PATCH,"/api/tickets/"+ticket+"/assign")
                        .header("Authorization","Bearer "+admin).contentType("application/json")
                        .content(json.writeValueAsBytes(Map.of("engineerId",otherId)))).andReturn().getResponse().getStatus();
            })).toList();
            assertEquals(Set.of(200,409),Set.of(futures.get(0).get(),futures.get(1).get()));
        }
    }
}
