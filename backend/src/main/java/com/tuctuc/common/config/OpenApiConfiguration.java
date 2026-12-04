package com.tuctuc.common.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityScheme;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import java.util.List;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
public class OpenApiConfiguration {
    @Bean OpenAPI apiDescription() {
        return new OpenAPI().info(new Info().title("TucTuc Manager — Seguridad y flota")
                .version("v1").description("Contratos de las rutas implementadas. Los módulos financieros, taller y offline no están habilitados."))
                .components(new Components().addSecuritySchemes("bearerAuth", new SecurityScheme()
                        .type(SecurityScheme.Type.HTTP).scheme("bearer").bearerFormat("JWT")))
                .addSecurityItem(new SecurityRequirement().addList("bearerAuth"));
    }

    @Bean OpenApiCustomizer publicOperations() {
        return openApi -> {
            if (openApi.getPaths() == null) return;
            for (String path : List.of("/api/v1/health", "/api/v1/auth/csrf", "/api/v1/auth/login",
                    "/api/v1/auth/refresh", "/api/v1/auth/logout")) {
                var item = openApi.getPaths().get(path);
                if (item != null) item.readOperations().forEach(operation -> operation.setSecurity(List.of()));
            }
        };
    }
}
