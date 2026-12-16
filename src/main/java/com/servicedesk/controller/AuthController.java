package com.servicedesk.controller;

import com.servicedesk.dto.auth.RegisterRequest;
import com.servicedesk.service.Sessions;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseCookie;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.constraints.*;
import java.util.*;
import com.servicedesk.dto.auth.RegisterResponse;
import com.servicedesk.service.AuthService;

import jakarta.validation.Valid;
import com.servicedesk.dto.auth.Login;
import com.servicedesk.service.Accounts;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AuthService authService;

    private final Accounts accounts;

    private final Sessions sessions;
    private final boolean secure;

    private void cookie(HttpServletResponse response,String value) {
        response.addHeader("Set-Cookie",ResponseCookie.from("desk_refresh",value).path("/api/auth/refresh")
                .sameSite("Strict").httpOnly(true).secure(secure).maxAge(value.isEmpty()?0:604800).build().toString());
    }

    @PostMapping("/refresh")
    public Login.Token refresh(@CookieValue(defaultValue="") String desk_refresh,
                               @RequestHeader(value="X-Desk",defaultValue="") String proof,HttpServletResponse response) {
        if (!"refresh".equals(proof)) throw new org.springframework.security.access.AccessDeniedException("CSRF");
        var grant=sessions.rotate(desk_refresh);
        cookie(response,grant.refresh());
        return grant.token();
    }

    @GetMapping("/sessions")
    public List<Map<String,Object>> list() { return sessions.list(accounts.current().getId()); }

    @DeleteMapping("/sessions/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void revoke(@PathVariable UUID id) { sessions.revoke(accounts.current().getId(),id.toString()); }

    @PostMapping("/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void logout(@AuthenticationPrincipal Jwt jwt,@RequestParam(defaultValue="false") boolean all,
                       HttpServletResponse response) {
        sessions.logout(accounts.current().getId(),jwt.getClaimAsString("sid"),all);
        cookie(response,"");
    }

    public record Password(@NotBlank String current,@NotBlank @Size(min=8,max=72) String next) {
        public String toString() { return "Password[redacted]"; }
    }

    @PostMapping("/password")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void password(@Valid @RequestBody Password input,HttpServletResponse response) {
        sessions.password(input.current(),input.next());
        cookie(response,"");
    }

    @PostMapping("/login")
    public Login.Token login(@Valid @RequestBody Login input,HttpServletResponse response) {
        var grant=sessions.login(input);
        cookie(response,grant.refresh());
        return grant.token();
    }

    @GetMapping("/me")
    public RegisterResponse me() { return accounts.me(); }

    public AuthController(AuthService authService, Accounts accounts, Sessions sessions,
                          @Value("${COOKIE_SECURE:true}") boolean secure) {
        this.sessions=sessions;
        this.secure=secure;
        this.accounts = accounts;

        this.authService = authService;
    }

    @PostMapping("/register")
    public ResponseEntity<RegisterResponse> register(

            @Valid @RequestBody RegisterRequest request

    ) {

        RegisterResponse response =
                authService.register(request);

        return ResponseEntity
                .status(HttpStatus.CREATED)
                .body(response);
    }
}
