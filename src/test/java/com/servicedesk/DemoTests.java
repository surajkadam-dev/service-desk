package com.servicedesk;

import com.servicedesk.config.DemoSeed;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(properties={"spring.datasource.url=jdbc:h2:mem:demo;MODE=MySQL;DATABASE_TO_LOWER=TRUE",
        "spring.jpa.hibernate.ddl-auto=update","spring.datasource.username=sa","spring.datasource.password=","ADMIN_ENABLED=false","DEMO_SEED=true",
        "JWT_SECRET=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA="})
@ActiveProfiles("demo")
class DemoTests {
    @Autowired DemoSeed seed;
    @Autowired JdbcTemplate db;

    @Test void sampleIsIdempotent() {
        seed.run(null);
        assertEquals(60,db.queryForObject("select count(*) from tickets",Integer.class));
    }
}
