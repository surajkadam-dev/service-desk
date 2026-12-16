package com.servicedesk.service;

import com.servicedesk.dto.Listing;
import com.servicedesk.dto.auth.*;
import com.servicedesk.entity.User;
import com.servicedesk.enums.*;
import com.servicedesk.repository.*;
import com.servicedesk.security.Tokens;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import org.springframework.security.authentication.*;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class Accounts {
    private final UserRepository users;
    private final TicketRepository tickets;
    private final AuthenticationManager manager;
    private final Tokens tokens;
    private final Journal journal;

    public Accounts(UserRepository users, TicketRepository tickets, AuthenticationManager manager, Tokens tokens, Journal journal) {
        this.users = users;
        this.tickets = tickets;
        this.manager = manager;
        this.tokens = tokens;
        this.journal=journal;
    }

    public Login.Token login(Login input) {
        return tokens.issue(authenticate(input));
    }

    public Long authenticate(Login input) {
        if (input.password().getBytes(StandardCharsets.UTF_8).length > 72) throw new IllegalArgumentException();
        var result = manager.authenticate(UsernamePasswordAuthenticationToken.unauthenticated(
                input.email().strip().toLowerCase(Locale.ROOT), input.password()));
        return Long.valueOf(result.getName());
    }

    public User current() {
        String id = SecurityContextHolder.getContext().getAuthentication().getName();
        return users.findById(Long.valueOf(id)).orElseThrow();
    }

    private RegisterResponse profile(User u) {
        return new RegisterResponse(u.getId(), u.getName(), u.getEmail(), u.getRole(), u.getCreatedAt());
    }

    public RegisterResponse me() { return profile(current()); }

    @PreAuthorize("hasRole('ADMIN')")
    public Listing<RegisterResponse> list(Listing.Options options, boolean engineers) {
        var page = options.pageable("id", "name", "createdAt");
        var result = engineers ? users.findByRole(Role.ENGINEER, page) : users.findAll(page);
        return Listing.of(result.map(this::profile));
    }

    @Transactional
    @PreAuthorize("hasRole('ADMIN')")
    public RegisterResponse change(long id, Role next) {
        // Serialize role updates before counting admins or checking assignments.
        var admins = users.findByRoleOrderById(Role.ADMIN);
        var user = users.lockUser(id).orElseThrow();
        if (next != Role.ADMIN && user.getRole() == Role.ADMIN && user.isActive() && admins.stream().filter(User::isActive).count() <= 1)
            throw new IllegalStateException("Last administrator");
        if (next != Role.ENGINEER && tickets.existsByAssignedToIdAndStatusIn(id, Dispatch.ACTIVE))
            throw new IllegalStateException("Active assignment");
        journal.audit(current().getId(),"ROLE_CHANGE",id,user.getRole()+" -> "+next,true);
        user.changeRole(next);
        return profile(user);
    }
}
