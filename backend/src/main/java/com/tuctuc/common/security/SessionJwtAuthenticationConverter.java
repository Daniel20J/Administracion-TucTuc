package com.tuctuc.common.security;

import com.tuctuc.auth.AuthRepository;
import java.time.Clock;
import java.util.List;
import java.util.UUID;
import org.springframework.core.convert.converter.Converter;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Component;

@Component
public class SessionJwtAuthenticationConverter implements Converter<Jwt, AbstractAuthenticationToken> {
    private final AuthRepository sessions;
    private final Clock clock;
    public SessionJwtAuthenticationConverter(AuthRepository sessions, Clock clock) { this.sessions = sessions; this.clock = clock; }
    @Override public AbstractAuthenticationToken convert(Jwt jwt) {
        try {
            if (jwt.getExpiresAt() == null || !(jwt.getClaim("tv") instanceof Number version)) throw invalid();
            var actor = sessions.activeActor(UUID.fromString(jwt.getSubject()),
                    UUID.fromString(jwt.getClaimAsString("sid")), version.longValue(), clock.instant()).orElseThrow(SessionJwtAuthenticationConverter::invalid);
            return new SessionAuthentication(actor);
        } catch (OAuth2AuthenticationException failure) { throw failure; }
        catch (RuntimeException failure) { throw invalid(); }
    }
    private static OAuth2AuthenticationException invalid() {
        return new OAuth2AuthenticationException(new OAuth2Error("invalid_token"), "La sesión no es válida");
    }
    private static final class SessionAuthentication extends AbstractAuthenticationToken {
        private final AccessActor actor;
        SessionAuthentication(AccessActor actor) {
            super(List.of(new SimpleGrantedAuthority("ROLE_" + actor.role().name())));
            this.actor = actor; setAuthenticated(true);
        }
        @Override public Object getCredentials() { return ""; }
        @Override public Object getPrincipal() { return actor; }
        @Override public String getName() { return actor.userId().toString(); }
    }
}
