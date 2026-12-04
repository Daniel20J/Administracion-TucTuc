package com.tuctuc.common.security;

import java.util.UUID;

/** Identity derived only from a verified JWT and live server-side session. */
public record AccessActor(UUID userId, UUID sessionId, Role role) { }
