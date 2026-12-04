package com.tuctuc.auth;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Profile;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

@Component
@Profile("bootstrap")
public class BootstrapAdminCommand implements ApplicationRunner {
    private final BootstrapAdminService service;
    private final Environment environment;
    private final ConfigurableApplicationContext context;
    public BootstrapAdminCommand(BootstrapAdminService service, Environment environment, ConfigurableApplicationContext context) {
        this.service = service; this.environment = environment; this.context = context;
    }
    @Override public void run(ApplicationArguments args) {
        service.bootstrap(environment.getProperty("tuctuc.bootstrap.username", ""),
                environment.getProperty("tuctuc.bootstrap.email", ""), environment.getProperty("tuctuc.bootstrap.password", ""));
        System.out.println("Administrador inicial creado; bootstrap finalizado sin publicar credenciales.");
        SpringApplication.exit(context);
    }
}
