package com.servicedesk.service;

import com.servicedesk.dto.auth.RegisterRequest;
import com.servicedesk.dto.auth.RegisterResponse;
import com.servicedesk.entity.User;
import com.servicedesk.enums.Role;
import com.servicedesk.repository.UserRepository;
import java.nio.charset.StandardCharsets;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuthService {
    private final UserRepository users;
    private final PasswordEncoder passwordEncoder;
    private final EmployeeRegistrationService registrations;

    public AuthService(UserRepository users, PasswordEncoder passwordEncoder,
                       EmployeeRegistrationService registrations) {
        this.users = users;
        this.passwordEncoder = passwordEncoder;
        this.registrations = registrations;
    }

    @Transactional
    public RegisterResponse register(RegisterRequest request) {
        var registration = registrations.verify(request.employeeId(), request.email(), request.registrationCode());
        var user = createUser(request.name(), registration.getEmail(), request.password(), registration.getEmployeeId());
        registrations.complete(registration, user.getId());
        return new RegisterResponse(user.getId(), user.getName(), user.getEmail(), user.getRole(), user.getCreatedAt());
    }

    // Called only by the environment-controlled startup runner, never by the public controller.
    @Transactional
    public void createBootstrapAdmin(String email, String password) {
        createUser("Administrator", email, password, null).changeRole(Role.ADMIN);
    }

    private User createUser(String name, String email, String password, String employeeId) {
        if (password.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new IllegalArgumentException("Password exceeds BCrypt byte limit");
        }
        var user = new User(name.strip(), email, passwordEncoder.encode(password), employeeId);
        return users.saveAndFlush(user);
    }
}
