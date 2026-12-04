package com.tuctuc.common;

import com.tuctuc.common.health.HealthController;
import com.tuctuc.common.security.SecurityConfiguration;
import com.tuctuc.common.security.SessionJwtAuthenticationConverter;
import com.tuctuc.auth.AuthSecurityProperties;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.boot.security.autoconfigure.UserDetailsServiceAutoConfiguration;
import org.springframework.context.annotation.Import;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(controllers = HealthController.class, excludeAutoConfiguration = UserDetailsServiceAutoConfiguration.class)
@Import(SecurityConfiguration.class)
@EnableConfigurationProperties(AuthSecurityProperties.class)
class HealthSecurityTest {
    @Autowired MockMvc mvc;
    @MockitoBean JwtDecoder decoder;
    @MockitoBean SessionJwtAuthenticationConverter converter;

    @Test void healthIsPublicAndMinimal() throws Exception {
        mvc.perform(get("/api/v1/health")).andExpect(status().isOk())
                .andExpect(content().json("{\"status\":\"UP\"}"));
    }
    @Test void businessAccessRequiresAuthentication() throws Exception {
        mvc.perform(get("/api/v1/lineas")).andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
                .andExpect(jsonPath("codigo").value("AUTHENTICATION_REQUIRED"))
                .andExpect(jsonPath("traceId").isNotEmpty());
    }
    @Test @WithMockUser(roles = "ADMIN") void evenAdminCannotUseFutureFinancialRoutes() throws Exception {
        mvc.perform(post("/api/v1/compensaciones").with(csrf())).andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/ingresos-taller")).andExpect(status().isForbidden());
    }
    @Test void unsafeRequestsKeepCsrfProtection() throws Exception {
        mvc.perform(post("/api/v1/auth/login")).andExpect(status().isForbidden());
    }
    @Test void actuatorDetailsAndOtherMethodsAreNotPublic() throws Exception {
        mvc.perform(get("/actuator/env")).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/v1/health").with(csrf())).andExpect(status().isUnauthorized());
    }
}
