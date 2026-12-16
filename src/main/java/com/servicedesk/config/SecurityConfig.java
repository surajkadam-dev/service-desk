package com.servicedesk.config;

import com.servicedesk.exception.GlobalExceptionHandler;
import com.servicedesk.repository.UserRepository;
import jakarta.servlet.http.*;
import java.io.IOException;
import java.util.List;
import org.springframework.context.annotation.*;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.*;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.*;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.server.resource.InvalidBearerTokenException;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.security.web.*;
import org.springframework.security.web.access.AccessDeniedHandler;
import tools.jackson.databind.ObjectMapper;

@Configuration
@EnableMethodSecurity
public class SecurityConfig {
    @Bean
    org.springframework.boot.jackson.autoconfigure.JsonMapperBuilderCustomizer strictEnums() {
        return builder -> builder.enable(tools.jackson.databind.cfg.EnumFeature.FAIL_ON_NUMBERS_FOR_ENUMS);
    }

    @Bean
    PasswordEncoder passwordEncoder() { return new BCryptPasswordEncoder(12); }

    @Bean
    UserDetailsService details(UserRepository users) {
        return email -> users.findByEmail(email)
                .map(u -> User.withUsername(u.getId().toString()).password(u.getPasswordHash())
                        .roles(u.getRole().name()).build())
                .orElseThrow(() -> new UsernameNotFoundException("Invalid login"));
    }

    @Bean
    AuthenticationManager manager(UserDetailsService details, PasswordEncoder encoder) {
        var provider = new DaoAuthenticationProvider(details);
        provider.setPasswordEncoder(encoder);
        return new ProviderManager(provider);
    }

    private void error(ObjectMapper mapper, HttpServletRequest req, HttpServletResponse res, int code)
            throws IOException {
        res.setStatus(code);
        if (code == 401) res.setHeader("WWW-Authenticate", "Bearer");
        res.setContentType("application/json");
        mapper.writeValue(res.getOutputStream(), GlobalExceptionHandler.failure(code, req.getRequestURI(), java.util.Map.of()));
    }

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http, UserRepository users, ObjectMapper mapper) throws Exception {
        AuthenticationEntryPoint entry = (req,res,ex) -> error(mapper, req, res, 401);
        AccessDeniedHandler denied = (req,res,ex) -> error(mapper, req, res, 403);
        // Only explicit Authorization headers authenticate requests. No cookie credentials.
        return http.csrf(csrf -> csrf.disable())
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(a -> a
                        .requestMatchers(HttpMethod.POST, "/api/auth/register", "/api/auth/login").permitAll()
                        .requestMatchers("/api/users/**", "/api/dashboard/stats").hasRole("ADMIN")
                        .requestMatchers("/api/auth/me", "/api/tickets/**").authenticated()
                        .anyRequest().denyAll())
                .exceptionHandling(e -> e.authenticationEntryPoint(entry).accessDeniedHandler(denied))
                .oauth2ResourceServer(o -> o.authenticationEntryPoint(entry).accessDeniedHandler(denied)
                        .jwt(j -> j.jwtAuthenticationConverter(jwt -> {
                            var user = users.findById(Long.valueOf(jwt.getSubject()))
                                    .orElseThrow(() -> new InvalidBearerTokenException("Unknown subject"));
                            var authority = new SimpleGrantedAuthority("ROLE_" + user.getRole());
                            return new JwtAuthenticationToken(jwt, List.of(authority));
                        }))).build();
    }
}

