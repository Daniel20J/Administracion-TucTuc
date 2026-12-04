package com.tuctuc.usuarios;

import com.tuctuc.common.api.ApiException;
import com.tuctuc.common.api.PageResponse;
import com.tuctuc.common.security.Role;
import com.tuctuc.common.security.UserSummary;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.net.URI;
import java.util.UUID;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/usuarios")
public class UserController {
    private final UserService service;
    public UserController(UserService service) { this.service = service; }

    @GetMapping
    public PageResponse<UserSummary> list(@RequestParam(defaultValue = "") String q,
                                        @RequestParam(required = false) Role rol,
                                        @RequestParam(required = false) Boolean activo,
                                        @RequestParam(defaultValue = "0") int page,
                                        @RequestParam(defaultValue = "20") int size,
                                        @RequestParam(defaultValue = "username,asc") String sort) {
        if (!sort.equals("username,asc")) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_SORT", "El orden permitido es username,asc");
        }
        return service.list(q, rol, activo, page, size);
    }

    @GetMapping("/{id}")
    public UserSummary get(@PathVariable UUID id) { return service.get(id); }

    @PostMapping
    public ResponseEntity<UserSummary> create(@Valid @RequestBody CreateUser request) {
        var user = service.create(request.username(), request.email(), request.password(), request.rol());
        return ResponseEntity.created(URI.create("/api/v1/usuarios/" + user.id())).cacheControl(CacheControl.noStore()).body(user);
    }

    @PutMapping("/{id}")
    public UserSummary update(@PathVariable UUID id, @Valid @RequestBody UpdateUser request) {
        return service.update(id, request.username(), request.email(), request.version());
    }

    @PatchMapping("/{id}/activo")
    public UserSummary active(@PathVariable UUID id, @Valid @RequestBody ActiveUser request) {
        return service.active(id, request.activo(), request.version());
    }

    public record CreateUser(@NotBlank(message = "El usuario es obligatorio") @Size(max = 80, message = "Máximo 80 caracteres") String username,
                             @NotBlank(message = "El correo es obligatorio") @Email(message = "El correo no es válido") @Size(max = 254, message = "Máximo 254 caracteres") String email,
                             @NotBlank(message = "La contraseña es obligatoria") @Size(max = 72, message = "La contraseña supera el límite permitido") String password,
                             @NotNull(message = "El rol es obligatorio") Role rol) {
        @Override public String toString() { return "CreateUser[credentials redacted]"; }
    }
    public record UpdateUser(@NotBlank(message = "El usuario es obligatorio") @Size(max = 80, message = "Máximo 80 caracteres") String username,
                             @NotBlank(message = "El correo es obligatorio") @Email(message = "El correo no es válido") @Size(max = 254, message = "Máximo 254 caracteres") String email,
                             @NotNull(message = "La versión es obligatoria") @Min(value = 0, message = "La versión no puede ser negativa") Long version) { }
    public record ActiveUser(@NotNull(message = "El estado es obligatorio") Boolean activo,
                             @NotNull(message = "La versión es obligatoria") @Min(value = 0, message = "La versión no puede ser negativa") Long version) { }
}
