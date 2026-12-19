package com.servicedesk.config;

import com.servicedesk.exception.GlobalExceptionHandler;
import com.servicedesk.repository.UserRepository;
import jakarta.servlet.http.*;
import java.io.IOException;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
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
    org.springframework.web.cors.UrlBasedCorsConfigurationSource corsConfigurationSource(
            @org.springframework.beans.factory.annotation.Value("${FRONTEND_ORIGIN:http://localhost:5173}") String origin) {
        var source=new org.springframework.web.cors.UrlBasedCorsConfigurationSource();
        if (!origin.isBlank()) {
            if (origin.contains("*") || !origin.matches("https?://[^/]+")) throw new IllegalArgumentException("Invalid origin");
            var config=new org.springframework.web.cors.CorsConfiguration();
            config.setAllowedOrigins(List.of(origin));
            config.setAllowedMethods(List.of("GET","POST","PUT","PATCH","DELETE","OPTIONS"));
            config.setAllowedHeaders(List.of("Authorization","Content-Type","X-Desk"));
            config.setExposedHeaders(List.of("Content-Disposition","X-Correlation-ID"));
            config.setAllowCredentials(true);
            source.registerCorsConfiguration("/api/**",config);
        }
        return source;
    }

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http, UserRepository users, JdbcTemplate db, ObjectMapper mapper) throws Exception {
        AuthenticationEntryPoint entry = (req,res,ex) -> error(mapper, req, res, 401);
        AccessDeniedHandler denied = (req,res,ex) -> error(mapper, req, res, 403);
        // Refresh alone uses a strict cookie plus a mandatory non-simple header.
        return http.cors(org.springframework.security.config.Customizer.withDefaults()).csrf(csrf -> csrf.disable())
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(a -> a
                        .requestMatchers(HttpMethod.POST, "/api/auth/register", "/api/auth/login", "/api/auth/refresh").permitAll()
                        .requestMatchers("/api/users/**", "/api/dashboard/stats").hasRole("ADMIN")
                        .requestMatchers("/actuator/health","/swagger-ui/**","/swagger-ui.html","/v3/api-docs/**").permitAll()
                        .requestMatchers("/api/admin/**","/api/analytics/**","/api/reports/**").hasRole("ADMIN")
                        .requestMatchers("/api/auth/**", "/api/tickets/**","/api/work/**").authenticated()
                        .anyRequest().denyAll())
                .exceptionHandling(e -> e.authenticationEntryPoint(entry).accessDeniedHandler(denied))
                .oauth2ResourceServer(o -> o.authenticationEntryPoint(entry).accessDeniedHandler(denied)
                        .jwt(j -> j.jwtAuthenticationConverter(jwt -> {
                            if (db.queryForObject("""
                                    select count(*) from sessions s join users u on s.user_id=u.id
                                    where s.id=? and u.id=? and s.revoked=false and u.active=true and s.expires_at>current_timestamp
                                    """,Integer.class,jwt.getClaimAsString("sid"),Long.valueOf(jwt.getSubject())) != 1)
                                throw new InvalidBearerTokenException("Inactive session");
                            var user = users.findById(Long.valueOf(jwt.getSubject()))
                                    .orElseThrow(() -> new InvalidBearerTokenException("Unknown subject"));
                            var authority = new SimpleGrantedAuthority("ROLE_" + user.getRole());
                            return new JwtAuthenticationToken(jwt, List.of(authority));
                        }))).build();
    }
}
