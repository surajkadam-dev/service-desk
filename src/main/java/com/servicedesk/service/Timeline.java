package com.servicedesk.service;

import com.servicedesk.dto.ticket.TicketData;
import java.time.*;
import java.sql.Timestamp;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.transaction.annotation.Transactional;

@Service
public class Timeline {
    public static final Duration WARNING_WINDOW = Duration.ofMinutes(10);
    private final JdbcTemplate db;
    private final Clock clock;
    private final Journal journal;

    public Timeline(JdbcTemplate db,Clock clock,Journal journal) {
        this.db=db;
        this.clock=clock;
        this.journal=journal;
    }

    public void record(TicketData data,long actor,String action,String text,boolean internal) {
        db.update("insert into activity(ticket_id,actor,action,note,internal) values(?,?,?,?,?)",
                data.id(),actor,action,text,internal);
        if (!internal) journal.notify(data.createdBy(),action,data.id());
        if (internal || !Objects.equals(data.assignedTo(),data.createdBy())) journal.notify(data.assignedTo(),action,data.id());
        journal.audit(actor,action,data.id(),data.status().name(),true);
    }

    public List<Map<String,Object>> read(long id,boolean staff,int page) {
        if (page<0 || page>100000) throw new IllegalArgumentException();
        return db.queryForList("""
                select id,actor,action,note,created_at from activity where ticket_id=? and (internal=false or ?=true)
                order by id desc limit 50 offset ?
                """,id,staff,page*50);
    }

    @Scheduled(fixedDelayString="${sla.interval:60000}",initialDelay=30000)
    @Transactional(isolation=org.springframework.transaction.annotation.Isolation.READ_COMMITTED)
    public void monitor() {
        Instant now=clock.instant();
        var admins=db.queryForList("select id from users where role='ADMIN' and active=true",Long.class);
        db.query("""
                select id,assigned_to_id,first_response,response_due,resolution_due from tickets
                where status in ('OPEN','ASSIGNED','REOPENED','IN_PROGRESS','ON_HOLD')
                and ((first_response is null and response_due<=?) or resolution_due<=?) order by id for update
                """,(org.springframework.jdbc.core.RowCallbackHandler) rs->{
            long id=rs.getLong(1);
            Long engineer=rs.getObject(2,Long.class);
            if (rs.getTimestamp(3)==null) check(id,engineer,admins,"Response",rs.getTimestamp(4),now);
            check(id,engineer,admins,"Resolution",rs.getTimestamp(5),now);
        },Timestamp.from(now.plus(WARNING_WINDOW)),Timestamp.from(now.plus(WARNING_WINDOW)));
    }

    private void check(long id,Long engineer,List<Long> admins,String kind,Timestamp due,Instant now) {
        if (due==null || due.toInstant().isAfter(now.plus(WARNING_WINDOW))) return;
        String action=due.toInstant().isAfter(now)?"SLA_WARNING":"SLA_BREACHED";
        String key=id+"-"+kind+"-"+due.getTime()+"-"+action;
        if (db.queryForObject("select count(*) from activity where event_key=?",Integer.class,key)>0) return;
        db.update("insert into activity(ticket_id,action,note,internal,event_key) values(?,?,?,false,?)",
                id,action,kind+" due "+due.toInstant(),key);
        admins.forEach(admin->journal.notify(admin,action,id));
        journal.notify(engineer,action,id);
    }
}
