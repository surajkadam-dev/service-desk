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

    public TicketService(TicketRepository tickets, UserRepository users, Accounts accounts) {
        this.tickets = tickets;
        this.users = users;
        this.accounts = accounts;
    }

    public TicketData create(TicketData.Create input) {
        return tickets.saveAndFlush(new Ticket(accounts.current(), input)).data();
    }

    private Ticket find(long id) { return tickets.findById(id).orElseThrow(); }

    @Transactional(readOnly=true)
    public TicketData get(long id) {
        Ticket ticket = find(id);
        ticket.checkRead(accounts.current());
        return ticket.data();
    }

    public enum Scope { ALL, MINE, ASSIGNED }

    @Transactional(readOnly=true)
    @PreAuthorize("#scope.name() == 'MINE' or (#scope.name() == 'ALL' and hasRole('ADMIN')) "
            + "or (#scope.name() == 'ASSIGNED' and hasRole('ENGINEER'))")
    public Listing<TicketData> list(Scope scope, Listing.Options options, TicketStatus status, TicketPriority priority) {
        Long creator = scope == Scope.MINE ? accounts.current().getId() : null;
        Long engineer = scope == Scope.ASSIGNED ? accounts.current().getId() : null;
        return Listing.of(tickets.search(creator, engineer, status, priority,
                options.pageable("id", "createdAt", "updatedAt", "title")).map(Ticket::data));
    }

    @PreAuthorize("hasRole('ADMIN')")
    public TicketData assign(long id, long engineer) {
        var assignee = users.lockUser(engineer).orElseThrow();
        Ticket ticket = find(id);
        ticket.assignEngineer(assignee);
        tickets.flush();
        return ticket.data();
    }

    @PreAuthorize("hasRole('ENGINEER')")
    public TicketData start(long id) {
        Ticket ticket = find(id);
        ticket.startWork(accounts.current().getId());
        tickets.flush();
        return ticket.data();
    }

    @PreAuthorize("hasRole('ENGINEER')")
    public TicketData resolve(long id, String resolution) {
        Ticket ticket = find(id);
        ticket.resolve(accounts.current().getId(), resolution);
        tickets.flush();
        return ticket.data();
    }

    @PreAuthorize("hasRole('ADMIN')")
    @Transactional(readOnly=true)
    public Stats stats() {
        return new Stats(tickets.countByStatus(TicketStatus.OPEN), tickets.countByStatus(TicketStatus.ASSIGNED),
                tickets.countByStatus(TicketStatus.IN_PROGRESS), tickets.countByStatus(TicketStatus.RESOLVED));
    }
}
