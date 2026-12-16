package com.servicedesk.config;

import com.servicedesk.dto.auth.RegisterRequest;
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
    @Bean
    ApplicationRunner initialize(Environment env, Validator validator, TransactionTemplate tx,
                                 UserRepository users, AuthService auth) {
        return args -> {
            var input = new RegisterRequest("Administrator",
                    env.getRequiredProperty("ADMIN_EMAIL").strip().toLowerCase(Locale.ROOT),
                    env.getRequiredProperty("ADMIN_PASSWORD"));
            if (!validator.validate(input).isEmpty()) throw new IllegalArgumentException("Invalid bootstrap settings");
            tx.executeWithoutResult(status -> {
                var existing = users.findByEmail(input.email());
                if (existing.isPresent()) {
                    if (existing.get().getRole() != Role.ADMIN) throw new IllegalStateException("Bootstrap email occupied");
                    return;
                }
                Long id = auth.register(input).id();
                users.findById(id).orElseThrow().changeRole(Role.ADMIN);
            });
        };
    }
}
