package com.servicedesk.config;

import java.time.*;
import java.sql.Timestamp;
import java.util.*;
import org.springframework.boot.*;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
@Profile("demo & !prod")
@ConditionalOnProperty(name="DEMO_SEED",havingValue="true")
public class DemoSeed implements ApplicationRunner {
    private final JdbcTemplate db;
    private final PasswordEncoder encoder;
    private final Clock clock;

    public DemoSeed(JdbcTemplate db,PasswordEncoder encoder,Clock clock) {
        this.db=db;
        this.encoder=encoder;
        this.clock=clock;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if(db.queryForObject("select count(*) from departments where code='DEMO_IT'",Integer.class)>0) return;
        if(db.queryForObject("select count(*) from tickets",Integer.class)>0
                ||db.queryForObject("select count(*) from users where role<>'ADMIN'",Integer.class)>0)
            throw new IllegalStateException("Use a fresh demo database");
        db.update("insert into departments(code,name) values('DEMO_IT','Demo IT'),('DEMO_OPS','Demo Operations')");
        Long it=id("departments","code","DEMO_IT"),ops=id("departments","code","DEMO_OPS");
        long employee=account("Asha","EMPLOYEE",ops);
        long first=account("Dev","ENGINEER",it),second=account("Mira","ENGINEER",it);
        db.update("insert into engineer_profiles(user_id,skills,specialty,capacity,available,experience) values(?,?,?,?,?,?),(?,?,?,?,?,?)",
                first,"VPN,NETWORKING","VPN",25,true,5,second,"HARDWARE,PRINTER","HARDWARE",25,true,3);
        db.update("""
                insert into assets(tag,name,asset_type,cost,warranty,department_id,owner_id,status)
                values('DEMO-LT','Demo Latitude','LAPTOP',58000,?,?,?,'ASSIGNED'),
                ('DEMO-PR','Demo LaserJet','PRINTER',18000,?,?,?,'ASSIGNED')
                """,LocalDate.now(clock).plusDays(14),ops,employee,LocalDate.now(clock).plusDays(90),ops,employee);
        long laptop=id("assets","tag","DEMO-LT"),printer=id("assets","tag","DEMO-PR");
        Instant now=clock.instant();
        for(int i=0;i<60;i++) {
            Instant created=now.minus(Duration.ofHours(i*11L+1));
            boolean network=i%3!=0;
            long asset=network?laptop:printer;
            long engineer=network?first:second;
            String status=i<8?List.of("OPEN","ASSIGNED","ON_HOLD","IN_PROGRESS","REOPENED","CANCELLED","RESOLVED","CLOSED").get(i)
                    :(i%3==0?"CLOSED":"RESOLVED");
            boolean done=status.equals("RESOLVED")||status.equals("CLOSED");
            boolean assigned=!status.equals("OPEN")&&!status.equals("CANCELLED");
            String title="Demo "+(network?"VPN timeout ":"Paper jam ")+i;
            Instant end=created.plusSeconds(i%5==0?18000:3600);
            db.update("""
                    insert into tickets(title,description,priority,status,category,created_by_id,assigned_to_id,asset_id,
                    department_id,created_at,updated_at,assigned_at,first_response,response_due,resolution_due,resolved_at,
                    closed_at,resolution,version) values(?,?,'HIGH',?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,0)
                    """,title,"Demo support incident",status,network?"VPN":"PRINTER",employee,assigned?engineer:null,
                    asset,ops,Timestamp.from(created),Timestamp.from(done?end:now),assigned?Timestamp.from(created.plusSeconds(120)):null,
                    assigned&&!status.equals("ASSIGNED")?Timestamp.from(created.plusSeconds(600)):null,
                    Timestamp.from(created.plusSeconds(1800)),Timestamp.from(created.plusSeconds(14400)),
                    done?Timestamp.from(end):null,status.equals("CLOSED")?Timestamp.from(end):null,done?"Demo repair verified":null);
            Long ticket=id("tickets","title",title);
            db.update("insert into activity(ticket_id,actor,action,note,internal,created_at) values(?,?,'COMMENT_ADDED',?,false,?)",
                    ticket,employee,"Demo: Issue reproduced",Timestamp.from(created));
            if(done && i%5==0) db.update("""
                    insert into activity(ticket_id,action,note,internal,event_key,created_at)
                    values(?,'SLA_BREACHED','Demo resolution overdue',false,?,?)
                    """,ticket,"demo-"+ticket,Timestamp.from(created.plusSeconds(14400)));
            if(status.equals("REOPENED")) db.update("insert into activity(ticket_id,actor,action,internal) values(?,?,'TICKET_REOPENED',false)",ticket,employee);
        }
        db.update("""
                insert into asset_history(asset_id,actor,action,note,cost,engineer_id,maintenance_date)
                values(?,?,'MAINTENANCE','Demo roller service',750,?,current_date)
                """,printer,second,second);
        db.update("insert into notifications(recipient,action,resource_id,message) values(?,'ASSET_ASSIGNED',?,'Demo laptop assigned')",
                employee,laptop);
    }

    private long account(String name,String role,long department) {
        String email=name.toLowerCase(Locale.ROOT)+"@demo.invalid";
        db.update("""
                insert into users(name,email,role,password_hash,department_id,created_at,updated_at)
                values(?,?,?,?,?,current_timestamp,current_timestamp)
                ""","Demo "+name,email,role,encoder.encode(UUID.randomUUID().toString()),department);
        return id("users","email",email);
    }

    private Long id(String table,String key,String value) {
        // Identifiers are private constants from calls above. Values always use JDBC bindings.
        return db.queryForObject("select id from "+table+" where "+key+"=?",Long.class,value);
    }
}
