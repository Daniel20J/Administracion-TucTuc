package com.tuctuc.auth;

import com.tuctuc.common.api.ApiException;
import com.tuctuc.common.audit.AuditWriter;
import com.tuctuc.common.ids.UuidGenerator;
import com.tuctuc.common.security.Role;
import com.tuctuc.usuarios.UserRepository;
import com.tuctuc.usuarios.UserService;
import java.time.Clock;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class BootstrapAdminService {
    private final UserRepository users;
    private final PasswordEncoder passwords;
    private final UuidGenerator ids;
    private final AuditWriter audit;
    private final Clock clock;
    public BootstrapAdminService(UserRepository users, PasswordEncoder passwords, UuidGenerator ids, AuditWriter audit, Clock clock) {
        this.users = users; this.passwords = passwords; this.ids = ids; this.audit = audit; this.clock = clock;
    }
    @Transactional public UUID bootstrap(String username, String email, String password) {
        UserService.validateIdentity(username, email); UserService.validatePassword(password);
        users.lockAdministration();
        if (users.allAdmins() > 0) {
            throw new ApiException(HttpStatus.CONFLICT, "BOOTSTRAP_ALREADY_COMPLETED", "Ya existe un administrador; no se modificaron sus credenciales");
        }
        var id = ids.newId();
        users.insert(id, username, email, passwords.encode(password), Role.ADMIN, clock.instant());
        audit.recordSystem("USUARIO", id, "ADMIN_BOOTSTRAPPED", 0L);
        return id;
    }
}
