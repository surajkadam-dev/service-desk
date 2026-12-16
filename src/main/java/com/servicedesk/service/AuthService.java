package com.servicedesk.service;

import com.servicedesk.dto.auth.RegisterRequest;
import com.servicedesk.dto.auth.RegisterResponse;

import com.servicedesk.entity.User;
import com.servicedesk.exception.DuplicateEmailException;
import com.servicedesk.repository.UserRepository;

import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.util.Locale;

@Service
public class AuthService {

    private final UserRepository userRepository;

    private final PasswordEncoder passwordEncoder;

    public AuthService(
            UserRepository userRepository,
            PasswordEncoder passwordEncoder
    ) {

        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
    }

    @Transactional
    public RegisterResponse register(
            RegisterRequest request
    ) {

        // 1. Normalise name
        String name = request.name().strip();

        // 2. Normalise email
        String email = request.email()
                .strip()
                .toLowerCase(Locale.ROOT);

        if (request.password()
                .getBytes(StandardCharsets.UTF_8).length > 72) {

            throw new IllegalArgumentException(
                    "Password exceeds BCrypt byte limit"
            );
        }

        // 4. Check duplicate email
        if (userRepository.existsByEmail(email)) {

            throw new DuplicateEmailException(
                    "Email is already registered"
            );
        }

        // 5. Hash password
        String passwordHash =
                passwordEncoder.encode(request.password());

        // 6. Create User entity
        User user = new User(
                name,
                email,
                passwordHash
        );

        // 7. Persist user in database
        User savedUser =
                userRepository.saveAndFlush(user);

        // 8. Convert entity into response DTO
        return new RegisterResponse(
                savedUser.getId(),
                savedUser.getName(),
                savedUser.getEmail(),
                savedUser.getRole(),
                savedUser.getCreatedAt()
        );
    }
}