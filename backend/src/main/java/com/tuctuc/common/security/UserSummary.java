package com.tuctuc.common.security;

import java.util.UUID;

/** Public account projection; never include credentials or session material. */
public record UserSummary(UUID id, String username, String email, Role rol, boolean activo, long version) { }
