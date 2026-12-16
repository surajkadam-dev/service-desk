package com.servicedesk.config;

import java.util.*;
import java.util.stream.Collectors;
import org.springframework.boot.hibernate.autoconfigure.HibernatePropertiesCustomizer;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import com.servicedesk.enums.TicketStatus;

/** The first Hibernate release could create a four-value native MySQL enum.
 * Hibernate does not reliably expand existing enum literals during update. */
@Component
public class SchemaCompatibility implements HibernatePropertiesCustomizer {
    private final JdbcTemplate db;
    private final Environment environment;

    public SchemaCompatibility(JdbcTemplate db, Environment environment) {
        this.db = db;
        this.environment = environment;
    }

    @Override
    public void customize(Map<String,Object> properties) {
        String mode = String.valueOf(properties.get("hibernate.hbm2ddl.auto"));
        boolean production = environment.matchesProfiles("prod");
        if (production && !"validate".equalsIgnoreCase(mode)) {
            throw new IllegalStateException("The prod profile requires Hibernate validation");
        }
        if (!production && !"update".equalsIgnoreCase(mode)) return;
        if (!Boolean.TRUE.equals(db.execute((org.springframework.jdbc.core.ConnectionCallback<Boolean>)
                connection -> "MySQL".equals(connection.getMetaData().getDatabaseProductName())))) return;

        var columns = db.queryForList("""
                select column_type, is_nullable, column_default, extra, column_comment
                from information_schema.columns where table_schema=database()
                and table_name='tickets' and column_name='status' and data_type='enum'
                """);
        if (columns.isEmpty()) return;
        var column = columns.getFirst();
        String type = column.get("column_type").toString();
        var states = Arrays.stream(type.substring(5,type.length()-1).split(","))
                .map(token -> token.replace("'","")).collect(Collectors.toSet());
        var current = Arrays.stream(TicketStatus.values()).map(Enum::name).collect(Collectors.toSet());
        if (states.equals(current)) return;
        if (production || !states.equals(Set.of("OPEN","ASSIGNED","IN_PROGRESS","RESOLVED"))
                || !"NO".equals(column.get("is_nullable")) || column.get("column_default") != null
                || !"".equals(column.get("extra")) || !"".equals(column.get("column_comment"))
                || db.queryForObject("select count(*) from tickets where status+0=0", Long.class) != 0) {
            throw new IllegalStateException("Review tickets.status manually before enabling the expanded workflow");
        }
        // Only the known first-release enum qualifies. MySQL casts each label to its text value.
        db.execute("alter table tickets modify column status varchar(30) not null");
    }
}
