package com.servicedesk.controller;

import com.servicedesk.dto.auth.RegisterRequest;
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

    @PostMapping("/login")
    public Login.Token login(@Valid @RequestBody Login input) {
        return accounts.login(input);
    }

    @GetMapping("/me")
    public RegisterResponse me() { return accounts.me(); }

    public AuthController(AuthService authService, Accounts accounts) {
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
