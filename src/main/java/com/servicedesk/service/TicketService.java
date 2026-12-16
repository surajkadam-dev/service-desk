package com.servicedesk.service;

import com.servicedesk.dto.Listing;
import com.servicedesk.dto.dashboard.Stats;
import com.servicedesk.dto.ticket.TicketData;
import com.servicedesk.entity.Ticket;
import com.servicedesk.enums.*;
import com.servicedesk.repository.*;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
public class TicketService {
    private final TicketRepository tickets;
    private final UserRepository users;
    private final Accounts accounts;

    private final Dispatch dispatch;
    private final Timeline timeline;
    private final java.time.Clock clock;
    private final org.springframework.jdbc.core.JdbcTemplate db;

    public TicketService(TicketRepository tickets, UserRepository users, Accounts accounts, Dispatch dispatch, Timeline timeline,
                         java.time.Clock clock,org.springframework.jdbc.core.JdbcTemplate db) {
        this.dispatch=dispatch;
        this.timeline=timeline;
        this.clock=clock;
        this.db=db;
        this.tickets = tickets;
        this.users = users;
        this.accounts = accounts;
    }

    @Transactional(isolation=org.springframework.transaction.annotation.Isolation.READ_COMMITTED)
    public TicketData create(TicketData.Create input) {
        var user=accounts.current();
        validateCategory(input.category()==null?"OTHER":input.category());
        if (input.assetId()!=null && db.queryForList("select id from assets where id=? and owner_id=? and status='ASSIGNED' for update",
                Long.class,input.assetId(),user.getId()).isEmpty()) throw new org.springframework.security.access.AccessDeniedException("Asset");
        Ticket ticket=new Ticket(user,input);
        ticket.initialize(user.getDepartmentId(),clock.instant());
        dispatch.deadlines(ticket,ticket.data().createdAt());
        tickets.saveAndFlush(ticket);
        TicketData created=changed(ticket,"TICKET_CREATED","OPEN");
        if(dispatch.automatic()) {
            for(var candidate:dispatch.recommend(created,null)) {
                var engineer=users.lockUser(candidate.id()).orElseThrow();
                if(dispatch.recommend(created,candidate.id()).isEmpty()) continue;
                ticket.assignEngineer(engineer);
                return changed(ticket,"TICKET_ASSIGNED","Automatic assignment to "+candidate.id());
            }
        }
        return created;
    }

    private void validateCategory(String category) {
        if(db.queryForObject("select count(*) from catalogue where kind='CATEGORY' and active=true and code=?",
                Integer.class,category)==0) throw new IllegalArgumentException();
    }

    private Ticket find(long id) { return tickets.findById(id).orElseThrow(); }

    @Transactional(readOnly=true)
    public TicketData get(long id) {
        Ticket ticket = find(id);
        ticket.checkRead(accounts.current());
        return ticket.data();
    }

    private TicketData changed(Ticket ticket,String action,String note) {
        tickets.flush();
        var data=ticket.data();
        timeline.record(data,accounts.current().getId(),action,note,false);
        return data;
    }

    @PreAuthorize("hasRole('ADMIN')")
    public java.util.List<Dispatch.Match> recommendations(long id) {
        return dispatch.recommend(find(id).data(),null);
    }

    @PreAuthorize("hasRole('ADMIN')")
    public TicketData reassign(long id,long engineer) {
        var user=users.lockUser(engineer).orElseThrow();
        var ticket=find(id);
        dispatch.eligible(ticket.data(),engineer);
        Long previous=ticket.data().assignedTo();
        ticket.reassign(user);
        return changed(ticket,"TICKET_REASSIGNED",previous+" -> "+engineer);
    }

    public TicketData edit(long id,TicketData.Create input) {
        var ticket=find(id);
        var before=ticket.data();
        if(input.category()!=null) validateCategory(input.category());
        ticket.edit(accounts.current().getId(),input);
        if (before.priority()!=input.priority()) dispatch.deadlines(ticket,before.createdAt());
        return changed(ticket,"EDIT",before.priority()+" -> "+input.priority());
    }

    private boolean staff(TicketData data) {
        var actor=accounts.current();
        return actor.getRole()==Role.ADMIN || actor.getRole()==Role.ENGINEER && actor.getId().equals(data.assignedTo());
    }

    public java.util.List<java.util.Map<String,Object>> history(long id,int page) {
        return timeline.read(id,staff(get(id)),page);
    }

    public void comment(long id,String text,boolean internal) {
        var ticket=get(id);
        if (internal && !staff(ticket)) throw new org.springframework.security.access.AccessDeniedException("Private");
        timeline.record(ticket,accounts.current().getId(),internal?"INTERNAL_NOTE":"COMMENT_ADDED",text,internal);
    }

    public enum Action { HOLD, RESUME, CANCEL, CLOSE, REOPEN }

    @Transactional(isolation=org.springframework.transaction.annotation.Isolation.READ_COMMITTED)
    public TicketData act(long id,Action action,String reason) {
        var ticket=find(id);
        var before=ticket.data();
        var user=accounts.current();
        long actor=user.getId();
        if ((action==Action.HOLD || action==Action.RESUME) && user.getRole()!=Role.ENGINEER)
            throw new org.springframework.security.access.AccessDeniedException("Engineer only");
        if (action!=Action.CLOSE && action!=Action.RESUME && (reason==null || reason.isBlank()))
            throw new IllegalArgumentException();
        switch(action) {
            case HOLD -> ticket.hold(actor,reason);
            case RESUME -> ticket.resume(actor);
            case CANCEL -> ticket.cancel(actor,reason);
            case CLOSE -> ticket.close(actor);
            case REOPEN -> {
                if (!before.createdBy().equals(actor)) throw new org.springframework.security.access.AccessDeniedException("Owner");
                if (before.status()!=TicketStatus.RESOLVED) throw new IllegalStateException();
                users.lockUser(before.assignedTo()).orElseThrow();
                dispatch.eligible(before,before.assignedTo());
                ticket.reopen(actor,reason);
                dispatch.deadlines(ticket,clock.instant());
            }
        }
        return changed(ticket,"TICKET_"+ticket.data().status(),before.status()+" -> "+ticket.data().status()
                +(reason==null?"":" · "+reason));
    }

    public enum Scope { ALL, MINE, ASSIGNED }

    @Transactional(readOnly=true)
    @PreAuthorize("#scope.name() == 'MINE' or (#scope.name() == 'ALL' and hasRole('ADMIN')) "
            + "or (#scope.name() == 'ASSIGNED' and hasRole('ENGINEER'))")
    public Listing<TicketData> list(Scope scope, Listing.Options options, TicketStatus status, TicketPriority priority,String q) {
        Long creator = scope == Scope.MINE ? accounts.current().getId() : null;
        Long engineer = scope == Scope.ASSIGNED ? accounts.current().getId() : null;
        return Listing.of(tickets.search(creator, engineer, status, priority,q,
                options.pageable("id", "createdAt", "updatedAt", "title")).map(Ticket::data));
    }

    @PreAuthorize("hasRole('ADMIN')")
    public TicketData assign(long id, long engineer) {
        var assignee = users.lockUser(engineer).orElseThrow();
        Ticket ticket = find(id);
        dispatch.eligible(ticket.data(),engineer);
        ticket.assignEngineer(assignee);
        return changed(ticket,"TICKET_ASSIGNED",ticket.data().status()+" · engineer "+ticket.data().assignedTo());
    }

    @PreAuthorize("hasRole('ENGINEER')")
    public TicketData start(long id) {
        Ticket ticket = find(id);
        ticket.startWork(accounts.current().getId());
        return changed(ticket,"TICKET_STARTED",ticket.data().status()+" · engineer "+ticket.data().assignedTo());
    }

    @PreAuthorize("hasRole('ENGINEER')")
    public TicketData resolve(long id, String resolution) {
        Ticket ticket = find(id);
        ticket.resolve(accounts.current().getId(), resolution);
        return changed(ticket,"TICKET_RESOLVED",ticket.data().status()+" · engineer "+ticket.data().assignedTo());
    }

    @PreAuthorize("hasRole('ADMIN')")
    @Transactional(readOnly=true)
    public Stats stats() {
        return new Stats(tickets.countByStatus(TicketStatus.OPEN), tickets.countByStatus(TicketStatus.ASSIGNED),
                tickets.countByStatus(TicketStatus.IN_PROGRESS), tickets.countByStatus(TicketStatus.RESOLVED));
    }
}
