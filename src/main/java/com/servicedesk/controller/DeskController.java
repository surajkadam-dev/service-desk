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
                                      @RequestParam(required=false) TicketPriority priority, @RequestParam(required=false) String q) {
        return tickets.list(TicketService.Scope.ALL, options, status, priority,q);
    }

    @GetMapping("/tickets/me")
    public Listing<TicketData> mine(Listing.Options options, @RequestParam(required=false) TicketStatus status,
                                      @RequestParam(required=false) TicketPriority priority, @RequestParam(required=false) String q) {
        return tickets.list(TicketService.Scope.MINE, options, status, priority,q);
    }

    @GetMapping("/tickets/assigned")
    public Listing<TicketData> assigned(Listing.Options options, @RequestParam(required=false) TicketStatus status,
                                      @RequestParam(required=false) TicketPriority priority, @RequestParam(required=false) String q) {
        return tickets.list(TicketService.Scope.ASSIGNED, options, status, priority,q);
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

    public record Change(@jakarta.validation.constraints.NotNull TicketService.Action action,
                         @jakarta.validation.constraints.Size(max=1000) String reason) {}
    public record Comment(@jakarta.validation.constraints.NotBlank @jakarta.validation.constraints.Size(max=2000) String text,
                          boolean internal) {}

    @GetMapping("/tickets/{id}/recommendations")
    public java.util.List<Dispatch.Match> recommendations(@PathVariable long id) { return tickets.recommendations(id); }

    @PatchMapping("/tickets/{id}/reassign")
    public TicketData reassign(@PathVariable long id,@Valid @RequestBody TicketData.Assign input) {
        return tickets.reassign(id,input.engineerId());
    }

    @PatchMapping("/tickets/{id}")
    public TicketData edit(@PathVariable long id,@Valid @RequestBody TicketData.Create input) { return tickets.edit(id,input); }

    @PatchMapping("/tickets/{id}/action")
    public TicketData act(@PathVariable long id,@Valid @RequestBody Change input) {
        return tickets.act(id,input.action(),input.reason());
    }

    @GetMapping("/tickets/{id}/history")
    public java.util.List<java.util.Map<String,Object>> history(@PathVariable long id,@RequestParam(defaultValue="0") int page) {
        return tickets.history(id,page);
    }

    @PostMapping("/tickets/{id}/comments")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void comment(@PathVariable long id,@Valid @RequestBody Comment input) {
        tickets.comment(id,input.text(),input.internal());
    }

    @GetMapping("/dashboard/stats")
    public Stats stats() { return tickets.stats(); }
}
