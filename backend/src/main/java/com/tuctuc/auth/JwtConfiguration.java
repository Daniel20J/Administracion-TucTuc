package com.tuctuc.auth;

import java.time.Clock;
import java.time.Duration;
import java.util.Base64;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.*;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(AuthSecurityProperties.class)
public class JwtConfiguration {
    @Bean
    PasswordEncoder passwordEncoder() { return new BCryptPasswordEncoder(12); }

    @Bean
    SecretKeySpec jwtSecretKey(AuthSecurityProperties properties) {
        byte[] secret;
        try { secret = Base64.getDecoder().decode(properties.getJwtSecret()); }
        catch (RuntimeException failure) { throw new IllegalStateException("AUTH_JWT_SECRET debe ser Base64 válido"); }
        if (secret.length < 32) throw new IllegalStateException("AUTH_JWT_SECRET debe contener al menos 32 bytes aleatorios");
        if (properties.getIssuer() == null || properties.getIssuer().isBlank()
                || properties.getAudience() == null || properties.getAudience().isBlank()
                || properties.getAllowedOrigins().contains("*")) {
            throw new IllegalStateException("El emisor, audiencia u orígenes de seguridad no son válidos");
        }
        if (properties.getAccessTtl().isNegative() || properties.getAccessTtl().isZero()
                || properties.getAccessTtl().compareTo(Duration.ofMinutes(30)) > 0
                || properties.getRefreshTtl().compareTo(properties.getAccessTtl()) <= 0
                || properties.getLoginMaxAttempts() < 1 || properties.getLoginIpMaxAttempts() < 1
                || properties.getLoginWindow().isNegative()
                || properties.getLoginWindow().isZero()) {
            throw new IllegalStateException("Los intervalos de seguridad no son válidos");
        }
        return new SecretKeySpec(secret, "HmacSHA256");
    }

    @Bean
    JwtEncoder jwtEncoder(SecretKeySpec key) {
        return NimbusJwtEncoder.withSecretKey(key).algorithm(MacAlgorithm.HS256).build();
    }

    @Bean
    JwtDecoder jwtDecoder(SecretKeySpec key, AuthSecurityProperties properties, Clock clock) {
        var decoder = NimbusJwtDecoder.withSecretKey(key).macAlgorithm(MacAlgorithm.HS256).build();
        var timestamps = new JwtTimestampValidator(Duration.ofSeconds(30));
        timestamps.setClock(clock);
        OAuth2TokenValidator<Jwt> audience = jwt -> jwt.getAudience().contains(properties.getAudience())
                ? OAuth2TokenValidatorResult.success()
                : OAuth2TokenValidatorResult.failure(new OAuth2Error("invalid_token", "Audiencia inválida", null));
        decoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(timestamps,
                new JwtIssuerValidator(properties.getIssuer()), audience));
        return decoder;
    }
}
