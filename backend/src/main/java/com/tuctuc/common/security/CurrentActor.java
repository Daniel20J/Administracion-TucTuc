package com.tuctuc.common.security;

import com.tuctuc.common.api.ApiException;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

@Component
public class CurrentActor {
    public AccessActor require() {
        var authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !authentication.isAuthenticated()
                || !(authentication.getPrincipal() instanceof AccessActor actor)) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "AUTHENTICATION_REQUIRED", "Se requiere autenticación");
        }
        return actor;
    }

    public AccessActor requireAdmin() {
        var actor = require();
        if (actor.role() != Role.ADMIN) {
            throw new ApiException(HttpStatus.FORBIDDEN, "ACCESS_DENIED", "Acceso denegado");
        }
        return actor;
    }
}
