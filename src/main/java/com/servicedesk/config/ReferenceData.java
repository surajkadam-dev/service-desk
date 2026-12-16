package com.servicedesk.config;

import com.servicedesk.enums.Category;
import com.servicedesk.enums.TicketPriority;
import java.util.List;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.core.Ordered;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Insert only missing keys. Existing administrator choices always take precedence. */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class ReferenceData implements ApplicationRunner {
    private record Target(TicketPriority priority, int response, int resolution) {}

    private static final List<Target> TARGETS = List.of(
            new Target(TicketPriority.LOW, 240, 2880),
            new Target(TicketPriority.MEDIUM, 120, 1440),
            new Target(TicketPriority.HIGH, 30, 240),
            new Target(TicketPriority.CRITICAL, 15, 120));

    private final JdbcTemplate db;
    private final Environment environment;

    public ReferenceData(JdbcTemplate db, Environment environment) {
        this.db = db;
        this.environment = environment;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (!environment.matchesProfiles("prod")) {
            for (Target target : TARGETS) {
                db.update("""
                    insert into sla_policies(priority,response_minutes,resolution_minutes) values(?,?,?)
                    on duplicate key update priority=priority
                    """, target.priority().name(), target.response(), target.resolution());
            }
            for (String kind : List.of("CATEGORY", "SKILL")) {
                for (Category category : Category.values()) {
                    db.update("""
                        insert into catalogue(kind,code,active) values(?,?,true)
                        on duplicate key update code=code
                        """, kind, category.name());
                }
            }
        }
        var valid = db.queryForList("""
                select priority from sla_policies
                where response_minutes>0 and resolution_minutes>=response_minutes
                """, String.class);
        if (TARGETS.stream().anyMatch(t -> !valid.contains(t.priority().name()))
                || db.queryForObject("select count(*) from catalogue where kind='CATEGORY' and code='OTHER' and active=true",
                    Integer.class) != 1) {
            throw new IllegalStateException("Review SLA targets and the required active OTHER category");
        }
    }
}
