package com.servicedesk.security;

import com.nimbusds.jose.jwk.source.ImmutableSecret;
import java.time.*;
import java.util.*;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.*;
import org.springframework.security.oauth2.core.*;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.*;
import com.servicedesk.dto.auth.Login;

@Configuration(proxyBeanMethods=false)
public class Tokens {
    private final String issuer;
    private final String audience;
    private final long seconds;
    private final SecretKeySpec key;

    public Tokens(@Value("${JWT_SECRET}") String secret,
                  @Value("${JWT_ISSUER:service-desk}") String issuer,
                  @Value("${JWT_AUDIENCE:desk-api}") String audience,
                  @Value("${JWT_EXPIRATION:900}") long seconds) {
        byte[] bytes = Base64.getDecoder().decode(secret);
        if (bytes.length < 32 || seconds < 1 || seconds > 3600 || issuer.isBlank() || audience.isBlank())
            throw new IllegalArgumentException("Invalid token configuration");
        key = new SecretKeySpec(bytes, "HmacSHA256");
        this.issuer = issuer;
        this.audience = audience;
        this.seconds = seconds;
    }

    @Bean
    public JwtDecoder decoder() {
        NimbusJwtDecoder decoder = NimbusJwtDecoder.withSecretKey(key).macAlgorithm(MacAlgorithm.HS256).build();
        decoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(
                new JwtTimestampValidator(Duration.ZERO), new JwtIssuerValidator(issuer),
                jwt -> jwt.getExpiresAt() != null && jwt.getAudience() != null
                        && jwt.getAudience().contains(audience)
                        && jwt.getClaimAsString("sid") != null && jwt.getSubject() != null && jwt.getSubject().matches("[1-9][0-9]{0,17}")
                        ? OAuth2TokenValidatorResult.success()
                        : OAuth2TokenValidatorResult.failure(new OAuth2Error("invalid_token"))));
        return decoder;
    }

    public Login.Token issue(Long id) {
        return issue(id, UUID.randomUUID().toString());
    }

    public Login.Token issue(Long id, String session) {
        Instant now = Instant.now();
        JwtClaimsSet claims = JwtClaimsSet.builder().claim("sid",session).issuer(issuer).subject(id.toString())
                .audience(List.of(audience)).issuedAt(now).expiresAt(now.plusSeconds(seconds)).build();
        var header = JwsHeader.with(MacAlgorithm.HS256).build();
        var encoder = new NimbusJwtEncoder(new ImmutableSecret<>(key));
        return new Login.Token(encoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue(), seconds);
    }
}
