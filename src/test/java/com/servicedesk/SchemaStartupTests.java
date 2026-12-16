package com.servicedesk;

import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.test.util.TestPropertyValues;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import static org.junit.jupiter.api.Assertions.*;

class SchemaStartupTests {
    private final String secret = System.getenv("DESK_UPGRADE_TEST_PASSWORD");
    private final boolean mysql = secret != null && !secret.isBlank();
    private final String url = mysql
            ? "jdbc:mysql://127.0.0.1:13317/desk_upgrade_test?connectionTimeZone=UTC&forceConnectionTimeZoneToSession=true"
            : "jdbc:h2:mem:upgrade;MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1";
    private final String login = mysql ? "desk_test" : "sa";
    private final String password = mysql ? secret : "";
    private final JdbcTemplate db = new JdbcTemplate(new DriverManagerDataSource(url,login,password));

    private ConfigurableApplicationContext start(String profile) {
        return new SpringApplicationBuilder(ServiceDeskApplication.class)
                .profiles(profile)
                .initializers(context -> TestPropertyValues.of(
                        "spring.datasource.url="+url, "spring.datasource.username="+login,
                        "spring.datasource.password="+password, "server.port=0", "server.address=127.0.0.1",
                        "ADMIN_ENABLED=false","DEMO_SEED=false",
                        "JWT_SECRET="+Base64.getEncoder().encodeToString(new byte[32]))
                        .applyTo(context))
                .run();
    }

    @Test
    void populatedFirstReleaseSurvivesUpdateRestartAndProductionValidation() {
        // Only an empty dedicated fixture is accepted. Never reset an existing schema.
        db.execute("""
            create table users (
                id bigint auto_increment primary key, name varchar(100) not null, email varchar(255) unique not null,
                role varchar(20) not null, password_hash varchar(255) not null,
                created_at datetime(6) not null, updated_at datetime(6) not null)
            """);
        db.execute("""
            create table tickets (
                id bigint auto_increment primary key, title varchar(150) not null, description varchar(4000) not null,
                priority varchar(30) not null, status %s not null, resolution varchar(4000),
                created_by_id bigint not null, assigned_to_id bigint, version bigint not null,
                created_at timestamp(6) not null, updated_at timestamp(6) not null, resolved_at timestamp(6) null,
                foreign key(created_by_id) references users(id), foreign key(assigned_to_id) references users(id))
            """.formatted(mysql ? "enum('ASSIGNED','IN_PROGRESS','OPEN','RESOLVED')" : "varchar(30)"));
        db.update("""
            insert into users(id,name,email,role,password_hash,created_at,updated_at)
            values(42,'Original','original@example.org','EMPLOYEE','preserve-me',current_timestamp,current_timestamp)
            """);
        db.update("""
            insert into tickets(id,title,description,priority,status,created_by_id,version,created_at,updated_at)
            values(73,'Keep','Original incident','HIGH','OPEN',42,8,current_timestamp,current_timestamp)
            """);

        try (var app=start("local")) {
            assertTrue(app.isActive());
            assertEquals(4, count("sla_policies"));
            assertEquals(18,count("catalogue"));
            assertEquals("OTHER", db.queryForObject("select category from tickets where id=73",String.class));
            assertEquals(Boolean.TRUE,db.queryForObject("select active from users where id=42",Boolean.class));
            assertEquals("OPEN",db.queryForObject("select status from tickets where id=73",String.class));
            db.update("update tickets set status='ON_HOLD' where id=73");
            db.update("update sla_policies set response_minutes=37 where priority='HIGH'");
            db.update("update catalogue set active=false where kind='CATEGORY' and code='VPN'");
            db.update("insert into catalogue(kind,code,active) values('SKILL','FIBRE',true)");
        }
        for (String profile:List.of("local","prod")) {
            try (var app=start(profile)) {
                assertTrue(app.isActive());
                assertEquals(profile.equals("prod")?"validate":"update",
                        app.getEnvironment().getProperty("spring.jpa.hibernate.ddl-auto"));
                checkDatabaseKeys();
                assertEquals(4,count("sla_policies"));
                assertEquals(19,count("catalogue"));
                assertEquals(37,db.queryForObject("select response_minutes from sla_policies where priority='HIGH'",Integer.class));
                assertEquals(Boolean.FALSE,db.queryForObject("select active from catalogue where kind='CATEGORY' and code='VPN'",Boolean.class));
                assertEquals("preserve-me",db.queryForObject("select password_hash from users where id=42",String.class));
                assertEquals(1,db.queryForObject("""
                        select count(*) from tickets where id=73 and version=8 and status='ON_HOLD'
                        and created_by_id=42 and description='Original incident' and resolution_due is null
                        """,Integer.class));
            }
        }
    }

    private void checkDatabaseKeys() {
        db.execute((org.springframework.jdbc.core.ConnectionCallback<Void>) connection -> {
            var metadata=connection.getMetaData();
            var indexes=new HashSet<String>();
            var foreignKeys=new HashSet<String>();
            for(String table:List.of("tickets","users","sessions","refresh_tokens","assets","engineer_profiles",
                    "activity","asset_history","audit_logs","notifications")) {
                try(var keys=metadata.getImportedKeys(connection.getCatalog(),null,table)) {
                    while(keys.next()) foreignKeys.add(table+"."+keys.getString("FKCOLUMN_NAME"));
                }
                try(var keys=metadata.getIndexInfo(connection.getCatalog(),null,table,false,false)) {
                    while(keys.next()) indexes.add(keys.getString("INDEX_NAME"));
                }
            }
            assertTrue(indexes.containsAll(Set.of("ticket_queue","ticket_period","deadlines","session_owner",
                    "timeline","audit_filter","inbox")),indexes.toString());
            assertEquals(Set.of("tickets.created_by_id","tickets.assigned_to_id","tickets.department_id",
                    "tickets.asset_id","users.department_id","sessions.user_id","refresh_tokens.session_id",
                    "assets.owner_id","assets.department_id","engineer_profiles.user_id","activity.actor",
                    "activity.ticket_id","asset_history.actor","asset_history.asset_id","asset_history.owner_id",
                    "asset_history.ticket_id","asset_history.engineer_id","notifications.recipient"),foreignKeys);
            return null;
        });
    }

    private int count(String table) {
        return db.queryForObject("select count(*) from "+table,Integer.class);
    }
}
