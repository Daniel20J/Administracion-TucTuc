package com.tuctuc.common.security;

import com.tuctuc.common.api.ApiException;
import com.tuctuc.usuarios.UserRepository;
import com.tuctuc.usuarios.UserService;
import java.util.Optional;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** The only account boundary consumed by fleet modules. */
@Service
public class UserDirectory {
    private final UserRepository repository;
    private final UserService service;
    public UserDirectory(UserRepository repository, UserService service) { this.repository = repository; this.service = service; }

    @Transactional(readOnly = true)
    public Optional<UserSummary> findById(UUID id) { return repository.find(id, false).map(UserRepository.Account::summary); }

    @Transactional(propagation = Propagation.MANDATORY)
    public UserSummary requireActive(UUID id, Role role) {
        var user = repository.find(id, true).orElseThrow(() ->
                new ApiException(HttpStatus.NOT_FOUND, "USER_NOT_FOUND", "Usuario no encontrado"));
        if (!user.active() || user.role() != role) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "USER_ROLE_MISMATCH", "El usuario debe estar activo y tener el rol requerido");
        }
        return user.summary();
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void deactivate(UUID id) { service.deactivate(id); }
}
