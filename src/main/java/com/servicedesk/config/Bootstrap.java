package com.servicedesk.config;

import jakarta.validation.constraints.*;
import com.servicedesk.enums.Role;
import com.servicedesk.repository.UserRepository;
import com.servicedesk.service.AuthService;
import jakarta.validation.Validator;
import java.util.Locale;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.*;
import org.springframework.core.env.Environment;
import org.springframework.transaction.support.TransactionTemplate;

@Configuration
@ConditionalOnProperty(name="ADMIN_ENABLED", havingValue="true")
public class Bootstrap {
    private record Credentials(@NotBlank @Email @Size(max = 255) String email,
                               @NotBlank @Size(min = 8, max = 72) String password) {
        @Override public String toString() { return "Credentials[redacted]"; }
    }

    @Bean
    ApplicationRunner initialize(Environment env, Validator validator, TransactionTemplate tx,
                                 UserRepository users, AuthService auth) {
        return args -> {
            var input = new Credentials(
                    env.getRequiredProperty("ADMIN_EMAIL").strip().toLowerCase(Locale.ROOT),
                    env.getRequiredProperty("ADMIN_PASSWORD"));
            if (!validator.validate(input).isEmpty()) throw new IllegalArgumentException("Invalid bootstrap settings");
            tx.executeWithoutResult(status -> {
                var existing = users.findByEmail(input.email());
                if (existing.isPresent()) {
                    if (existing.get().getRole() != Role.ADMIN) throw new IllegalStateException("Bootstrap email occupied");
                    return;
                }
                auth.createBootstrapAdmin(input.email(), input.password());
            });
        };
    }
}
