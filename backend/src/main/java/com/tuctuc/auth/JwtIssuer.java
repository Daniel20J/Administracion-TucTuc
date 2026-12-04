package com.tuctuc.auth;

import com.tuctuc.usuarios.UserRepository.Account;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.stereotype.Component;

@Component
public class JwtIssuer {
    private final JwtEncoder encoder;
    private final AuthSecurityProperties properties;
    private final Clock clock;

    public JwtIssuer(JwtEncoder encoder, AuthSecurityProperties properties, Clock clock) {
        this.encoder = encoder; this.properties = properties; this.clock = clock;
    }

    public IssuedToken issue(Account user, UUID sessionId, Instant sessionExpiry) {
        var now = clock.instant();
        var expires = now.plus(properties.getAccessTtl());
        if (sessionExpiry.isBefore(expires)) expires = sessionExpiry;
        var claims = JwtClaimsSet.builder().issuer(properties.getIssuer()).subject(user.id().toString())
                .audience(List.of(properties.getAudience())).issuedAt(now).expiresAt(expires)
                .claim("sid", sessionId.toString()).claim("tv", user.tokenVersion()).build();
        var token = encoder.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims));
        return new IssuedToken(token.getTokenValue(), Duration.between(now, expires).getSeconds());
    }

    public record IssuedToken(String value, long expiresIn) {
        @Override public String toString() { return "IssuedToken[redacted]"; }
    }
}
