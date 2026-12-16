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
        "spring.datasource.url=jdbc:h2:mem:desk;MODE=MySQL;DB_CLOSE_DELAY=-1",
        "spring.datasource.username=sa", "spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=create", "JWT_SECRET=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
        "JWT_ISSUER=test", "JWT_AUDIENCE=desk", "JWT_EXPIRATION=900",
        "ADMIN_ENABLED=true", "ADMIN_EMAIL=root@example.org", "ADMIN_PASSWORD=test-only-123"})
@AutoConfigureMockMvc
class ServiceDeskApplicationTests {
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
        body.put("name", name);
        var result = call("POST auth/register", null, body, 201);
        assertEquals("EMPLOYEE", result.get("role").asString());
        assertFalse(result.has("passwordHash"));
        return result.get("id").asLong();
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
    void deskWorkflow() throws Exception {
        long employeeId = register("employee");
        var duplicate = credentials("EMPLOYEE");
        duplicate.put("name", "again");
        call("POST auth/register", null, duplicate, 409);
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
        call("PATCH users/"+engineerId+"/role", admin, Map.of("role","EMPLOYEE"), 200);
        call("GET tickets/assigned", engineer, null, 403);
    }
}


