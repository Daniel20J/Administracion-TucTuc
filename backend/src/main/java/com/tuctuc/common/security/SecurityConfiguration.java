package com.tuctuc.common.security;

import com.tuctuc.auth.AuthSecurityProperties;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.net.URI;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.ObjectPostProcessor;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.web.csrf.CsrfTokenRepository;
import org.springframework.security.web.csrf.CsrfTokenRequestAttributeHandler;
import org.springframework.security.web.csrf.CsrfFilter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;
import tools.jackson.databind.ObjectMapper;

@Configuration(proxyBeanMethods = false)
@ConditionalOnWebApplication
public class SecurityConfiguration {
    @Bean
    CsrfTokenRepository csrfTokenRepository(AuthSecurityProperties properties) {
        var repository = CookieCsrfTokenRepository.withHttpOnlyFalse();
        repository.setCookieCustomizer(cookie -> cookie.path("/").sameSite("Strict").secure(properties.isCookieSecure()));
        return repository;
    }

    @Bean
    CorsConfigurationSource corsConfigurationSource(AuthSecurityProperties properties) {
        var configuration = new CorsConfiguration();
        configuration.setAllowedOrigins(properties.getAllowedOrigins());
        configuration.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "OPTIONS"));
        configuration.setAllowedHeaders(List.of("Authorization", "Content-Type", "X-XSRF-TOKEN", "Idempotency-Key"));
        configuration.setExposedHeaders(List.of("Location"));
        configuration.setAllowCredentials(true);
        var source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/api/**", configuration);
        return source;
    }

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http, ObjectMapper mapper, CsrfTokenRepository csrf,
                                           SessionJwtAuthenticationConverter converter) throws Exception {
        return http
                .csrf(config -> {
                    config.csrfTokenRepository(csrf).csrfTokenRequestHandler(new CsrfTokenRequestAttributeHandler());
                    // Resource Server otherwise adds an implicit CSRF exemption for Bearer requests.
                    // Restore the application's explicit policy after the filter is configured.
                    config.addObjectPostProcessor(new ObjectPostProcessor<CsrfFilter>() {
                        @Override public <O extends CsrfFilter> O postProcess(O filter) {
                            filter.setRequireCsrfProtectionMatcher(CsrfFilter.DEFAULT_CSRF_MATCHER);
                            return filter;
                        }
                    });
                })
                .cors(Customizer.withDefaults())
                .formLogin(AbstractHttpConfigurer::disable).httpBasic(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable).requestCache(AbstractHttpConfigurer::disable)
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(HttpMethod.GET, "/api/v1/health", "/actuator/health", "/api/v1/auth/csrf").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/v1/auth/login", "/api/v1/auth/refresh", "/api/v1/auth/logout").permitAll()
                        .requestMatchers("/api/v1/usuarios", "/api/v1/usuarios/**", "/api/v1/openapi", "/api/v1/openapi/**").hasRole("ADMIN")
                        .requestMatchers("/api/v1/motivos-no-entrega", "/api/v1/motivos-no-entrega/**").hasAnyRole("ADMIN", "PROPIETARIO")
                        .requestMatchers("/api/v1/cuotas", "/api/v1/cuotas/**").authenticated()
                        .requestMatchers(HttpMethod.GET, "/api/v1/auth/me").authenticated()
                        .requestMatchers(HttpMethod.PUT, "/api/v1/auth/change-password").authenticated()
                        .requestMatchers("/api/v1/propietarios", "/api/v1/propietarios/**", "/api/v1/pilotos", "/api/v1/pilotos/**",
                                "/api/v1/lineas", "/api/v1/lineas/**", "/api/v1/tuc-tucs", "/api/v1/tuc-tucs/**").authenticated()
                        .anyRequest().denyAll())
                .oauth2ResourceServer(resource -> resource.jwt(jwt -> jwt.jwtAuthenticationConverter(converter))
                        .authenticationEntryPoint((request, response, error) -> writeProblem(mapper, request, response,
                                401, "INVALID_SESSION", "La sesión no es válida"))
                        .accessDeniedHandler((request, response, error) -> writeProblem(mapper, request, response,
                                403, "ACCESS_DENIED", "Acceso denegado")))
                .exceptionHandling(errors -> errors
                        .authenticationEntryPoint((request, response, error) -> writeProblem(mapper, request, response,
                                401, "AUTHENTICATION_REQUIRED", "Se requiere autenticación"))
                        .accessDeniedHandler((request, response, error) -> writeProblem(mapper, request, response,
                                403, "ACCESS_DENIED", "Acceso denegado")))
                .build();
    }

    private static void writeProblem(ObjectMapper mapper, HttpServletRequest request, HttpServletResponse response,
                                     int status, String code, String message) throws IOException {
        var problem = ProblemDetail.forStatusAndDetail(HttpStatusCode.valueOf(status), message);
        problem.setTitle(message); problem.setInstance(URI.create(request.getRequestURI()));
        problem.setProperty("codigo", code); problem.setProperty("mensaje", message);
        problem.setProperty("errores", Map.of()); problem.setProperty("traceId", UUID.randomUUID().toString());
        response.setStatus(status); response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        response.setCharacterEncoding("UTF-8"); mapper.writeValue(response.getOutputStream(), problem);
    }
}
