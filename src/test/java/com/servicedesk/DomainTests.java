package com.servicedesk;

import com.servicedesk.dto.auth.*;
import com.servicedesk.dto.ticket.TicketData;
import com.servicedesk.entity.*;
import com.servicedesk.enums.*;
import com.servicedesk.exception.DuplicateEmailException;
import com.servicedesk.repository.*;
import com.servicedesk.security.Tokens;
import com.servicedesk.service.*;
import java.util.Base64;
import org.junit.jupiter.api.Test;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.*;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class DomainTests {
    private final UserRepository users = mock(UserRepository.class);
    private final BCryptPasswordEncoder encoder = new BCryptPasswordEncoder(4);
    private final AuthService registration = new AuthService(users, encoder);
    private final RegisterRequest request = new RegisterRequest(" Sam ", "SAM@example.org", "test-pass");
    private final String key = Base64.getEncoder().encodeToString(new byte[32]);

    @Test
    void registrationHashesAndNormalizes() {
        when(users.saveAndFlush(any(User.class))).thenAnswer(invocation -> {
            User saved = invocation.getArgument(0);
            assertTrue(encoder.matches(request.password(), saved.getPasswordHash()));
            return saved;
        });
        var result = registration.register(request);
        assertEquals("sam@example.org", result.email());
        assertEquals(Role.EMPLOYEE, result.role());
    }

    @Test
    void rejectsDuplicatesAndLongUtf8() {
        when(users.existsByEmail("sam@example.org")).thenReturn(true);
        assertThrows(DuplicateEmailException.class, () -> registration.register(request));
        assertThrows(IllegalArgumentException.class, () -> registration.register(
                new RegisterRequest("Sam", request.email(), "\u00e9".repeat(37))));
    }

    @Test
    void loginAndTokenValidation() {
        var manager = mock(AuthenticationManager.class);
        var tokens = new Tokens(key, "issuer", "api", 900);
        var service = new Accounts(users, mock(TicketRepository.class), manager, tokens, mock(Journal.class));
        var input = new Login(request.email(), request.password());
        when(manager.authenticate(any())).thenReturn(UsernamePasswordAuthenticationToken.unauthenticated("7", null))
                .thenThrow(new BadCredentialsException("Invalid"));
        var token = service.login(input);
        assertEquals("7", tokens.decoder().decode(token.accessToken()).getSubject());
        assertThrows(org.springframework.security.oauth2.jwt.JwtException.class,
                () -> new Tokens(key, "issuer", "another", 900).decoder().decode(token.accessToken()));
        assertThrows(BadCredentialsException.class, () -> service.login(input));
    }

    @Test
    void transitionsRequireEngineerAndOwnership() {
        User owner = mock(User.class), engineer = mock(User.class);
        when(owner.getId()).thenReturn(1L);
        when(owner.getRole()).thenReturn(Role.EMPLOYEE);
        when(engineer.getId()).thenReturn(2L);
        when(engineer.getRole()).thenReturn(Role.ENGINEER);
        Ticket ticket = new Ticket(owner, new TicketData.Create("VPN", "Offline", TicketPriority.HIGH));
        assertEquals(TicketStatus.OPEN, ticket.data().status());
        assertThrows(AccessDeniedException.class, () -> ticket.checkRead(engineer));
        assertThrows(IllegalStateException.class, () -> ticket.assignEngineer(owner));
        ticket.assignEngineer(engineer);
        ticket.checkRead(engineer);
        assertThrows(IllegalStateException.class, () -> ticket.resolve(2, "Done"));
        ticket.startWork(2);
        ticket.resolve(2, "Done");
        assertNotNull(ticket.data().resolvedAt());
        assertThrows(IllegalStateException.class, () -> ticket.startWork(2));
    }
}
