package com.servicedesk.service;

import com.servicedesk.entity.*;
import com.servicedesk.enums.*;
import com.servicedesk.dto.ticket.TicketData;
import java.time.*;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.beans.factory.annotation.Value;

@Service
public class Dispatch {
    static final Set<TicketStatus> ACTIVE=EnumSet.of(TicketStatus.ASSIGNED,TicketStatus.IN_PROGRESS,
            TicketStatus.ON_HOLD,TicketStatus.REOPENED);
    private final JdbcTemplate db;
    private final double skillWeight;
    private final double capacityWeight;
    private final boolean automatic;

    public boolean automatic() { return automatic; }

    public Dispatch(JdbcTemplate db,@Value("${ranking.skill:40}") double skillWeight,
                    @Value("${ranking.capacity:25}") double capacityWeight,
                    @Value("${dispatch.automatic:false}") boolean automatic) {
        this.automatic=automatic;
        this.db=db;
        this.skillWeight=skillWeight;
        this.capacityWeight=capacityWeight;
    }

    public record Candidate(long id,String name,String skills,String specialty,boolean available,
                            int capacity,int workload,int years,int completed,int onTime) {}
    public record Match(long id,String name,String matchingSkills,int workload,int remaining,long score,String explanation) {}

    public List<Match> rank(List<Candidate> candidates,String category,TicketPriority priority) {
        return candidates.stream().filter(c->c.available && c.workload<c.capacity)
                .map(c->{
                    boolean skill=Arrays.stream(c.skills.split(",")).anyMatch(x->x.strip().equalsIgnoreCase(category));
                    boolean specialist=category.equalsIgnoreCase(c.specialty);
                    double free=1.0-c.workload/(double)c.capacity;
                    double history=c.completed>=5 ? 10.0*c.onTime/c.completed : 0;
                    long score=Math.round((skill?skillWeight:0)+(specialist?15:0)+free*capacityWeight
                            +Math.min(c.years,10)*(priority==TicketPriority.CRITICAL?2:1)+history);
                    return new Match(c.id,c.name,skill?category:"",c.workload,c.capacity-c.workload,score,
                            (skill?"Skill match":"Generalist")+(specialist?", specialist":"")+", "+c.years+
                            " years, "+(c.capacity-c.workload)+" free slots, history +"+Math.round(history));
                }).sorted(Comparator.comparingLong(Match::score).reversed().thenComparingLong(Match::id)).toList();
    }

    public List<Match> recommend(TicketData ticket,Long target) {
        var candidates=db.query("""
            select u.id,u.name,coalesce(p.skills,''),coalesce(p.specialty,''),coalesce(p.available,true),
              coalesce(p.capacity,5),coalesce(w.busy,0),coalesce(p.experience,0),coalesce(w.done,0),coalesce(w.timely,0)
            from users u left join engineer_profiles p on p.user_id=u.id left join (
              select assigned_to_id,
                sum(case when status in ('ASSIGNED','IN_PROGRESS','ON_HOLD','REOPENED') then 1 else 0 end) busy,
                count(case when resolved_at is not null and resolution_due is not null then 1 end) done, sum(case when resolved_at<=resolution_due then 1 else 0 end) timely
              from tickets group by assigned_to_id
            ) w on w.assigned_to_id=u.id where u.active=true and u.role='ENGINEER' and (? is null or u.id=?)
            """,(rs,i)->new Candidate(rs.getLong(1),rs.getString(2),rs.getString(3),rs.getString(4),
                    rs.getBoolean(5),rs.getInt(6),rs.getInt(7),rs.getInt(8),rs.getInt(9),rs.getInt(10)),target,target);
        return rank(candidates,ticket.category(),ticket.priority());
    }

    public void eligible(TicketData ticket,Long target) {
        if (recommend(ticket,target).isEmpty()) throw new IllegalStateException("No capacity");
    }

    public void deadlines(Ticket ticket,Instant start) {
        db.query("select response_minutes,resolution_minutes from sla_policies where priority=?",
                (org.springframework.jdbc.core.RowCallbackHandler) rs->ticket.deadlines(
                        start.plus(Duration.ofMinutes(rs.getInt(1))),start.plus(Duration.ofMinutes(rs.getInt(2)))),
                ticket.data().priority().name());
    }
}
