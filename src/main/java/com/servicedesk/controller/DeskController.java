package com.servicedesk.controller;

import com.servicedesk.dto.Listing;
import com.servicedesk.dto.auth.RegisterResponse;
import com.servicedesk.dto.dashboard.Stats;
import com.servicedesk.dto.ticket.TicketData;
import com.servicedesk.dto.user.RoleRequest;
import com.servicedesk.enums.*;
import com.servicedesk.service.*;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api")
public class DeskController {
    private final Accounts accounts;
    private final TicketService tickets;

    public DeskController(Accounts accounts, TicketService tickets) {
        this.accounts = accounts;
        this.tickets = tickets;
    }

    @GetMapping("/users")
    public Listing<RegisterResponse> users(Listing.Options options) { return accounts.list(options, false); }

    @GetMapping("/users/engineers")
    public Listing<RegisterResponse> engineers(Listing.Options options) { return accounts.list(options, true); }

    @PatchMapping("/users/{id}/role")
    public RegisterResponse role(@PathVariable long id, @Valid @RequestBody RoleRequest input) {
        return accounts.change(id, input.role());
    }

    @PostMapping("/tickets")
    @ResponseStatus(HttpStatus.CREATED)
    public TicketData create(@Valid @RequestBody TicketData.Create input) { return tickets.create(input); }

    @GetMapping("/tickets")
    public Listing<TicketData> all(Listing.Options options, @RequestParam(required=false) TicketStatus status,
                                      @RequestParam(required=false) TicketPriority priority) {
        return tickets.list(TicketService.Scope.ALL, options, status, priority);
    }

    @GetMapping("/tickets/me")
    public Listing<TicketData> mine(Listing.Options options, @RequestParam(required=false) TicketStatus status,
                                      @RequestParam(required=false) TicketPriority priority) {
        return tickets.list(TicketService.Scope.MINE, options, status, priority);
    }

    @GetMapping("/tickets/assigned")
    public Listing<TicketData> assigned(Listing.Options options, @RequestParam(required=false) TicketStatus status,
                                      @RequestParam(required=false) TicketPriority priority) {
        return tickets.list(TicketService.Scope.ASSIGNED, options, status, priority);
    }

    @GetMapping("/tickets/{id}")
    public TicketData get(@PathVariable long id) { return tickets.get(id); }

    @PatchMapping("/tickets/{id}/assign")
    public TicketData assign(@PathVariable long id, @Valid @RequestBody TicketData.Assign input) {
        return tickets.assign(id, input.engineerId());
    }

    @PatchMapping("/tickets/{id}/start")
    public TicketData start(@PathVariable long id) { return tickets.start(id); }

    @PatchMapping("/tickets/{id}/resolve")
    public TicketData resolve(@PathVariable long id, @Valid @RequestBody TicketData.Resolve input) {
        return tickets.resolve(id, input.resolution());
    }

    @GetMapping("/dashboard/stats")
    public Stats stats() { return tickets.stats(); }
}
