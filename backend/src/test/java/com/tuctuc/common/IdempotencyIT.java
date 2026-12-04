package com.tuctuc.common;

import com.tuctuc.common.api.ApiException;
import com.tuctuc.common.idempotency.IdempotencyService;
import com.tuctuc.common.ids.UuidGenerator;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.junit.jupiter.SpringExtension;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;
import static org.junit.jupiter.api.Assertions.*;

@Testcontainers
@ExtendWith(SpringExtension.class)
@ContextConfiguration(classes = IdempotencyIT.Infrastructure.class)
class IdempotencyIT {
    @Container static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:16-alpine");
    @DynamicPropertySource static void properties(DynamicPropertyRegistry registry) {
        registry.add("test.jdbc.url", POSTGRES::getJdbcUrl);
        registry.add("test.jdbc.user", POSTGRES::getUsername);
        registry.add("test.jdbc.password", POSTGRES::getPassword);
    }
    @Configuration(proxyBeanMethods = false)
    @EnableTransactionManagement
    static class Infrastructure {
        @Bean DataSource dataSource(Environment environment) {
            return new DriverManagerDataSource(environment.getRequiredProperty("test.jdbc.url"),
                    environment.getRequiredProperty("test.jdbc.user"), environment.getRequiredProperty("test.jdbc.password"));
        }
        @Bean JdbcTemplate jdbc(DataSource dataSource) { return new JdbcTemplate(dataSource); }
        @Bean PlatformTransactionManager transactions(DataSource dataSource) { return new DataSourceTransactionManager(dataSource); }
        @Bean ObjectMapper mapper() { return JsonMapper.builder().build(); }
        @Bean IdempotencyService idempotency(JdbcTemplate jdbc, ObjectMapper mapper) { return new IdempotencyService(jdbc, mapper); }
    }
    @Autowired IdempotencyService idempotency;
    @Autowired JdbcTemplate jdbc;
    private final UuidGenerator ids = new UuidGenerator();

    @BeforeEach void migrate() {
        Flyway.configure().dataSource(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword())
                .defaultSchema("tuctuc").cleanDisabled(true).load().migrate();
    }

    @Test void replayKeepsOneEffectAndChangedPayloadIsRejected() {
        var actor = ids.newId(); var operation = ids.newId(); var resource = ids.newId();
        var count = new AtomicInteger();
        assertEquals(resource, idempotency.execute(actor, operation, "test.create", Map.of("nombre", "Unidad"), () -> {
            count.incrementAndGet(); return resource;
        }));
        assertEquals(resource, idempotency.execute(actor, operation, "test.create", Map.of("nombre", "Unidad"), () -> {
            fail("Replay must not execute again"); return resource;
        }));
        assertEquals(1, count.get());
        var conflict = assertThrows(ApiException.class, () -> idempotency.execute(actor, operation,
                "test.create", Map.of("nombre", "Otra"), () -> resource));
        assertEquals("IDEMPOTENCY_KEY_REUSED", conflict.code());
        assertEquals("{\"id\": \"" + resource + "\"}", jdbc.queryForObject(
                "SELECT response_body::text FROM tuctuc.idempotency_record WHERE actor_id=? AND operation_id=?",
                String.class, actor, operation));
    }

    @Test void failureRollsBackReceiptTogetherWithItsBusinessEffect() {
        var actor = ids.newId(); var operation = ids.newId(); var auditId = ids.newId();
        assertThrows(IllegalStateException.class, () -> idempotency.execute(actor, operation, "test.rollback", Map.of(), () -> {
            jdbc.update("INSERT INTO tuctuc.audit_log(id,entity_type,action,origin,trace_id) VALUES (?,'TEST','CREATE','SYSTEM',?)",
                    auditId, ids.newId());
            throw new IllegalStateException("Rollback expected");
        }));
        assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM tuctuc.audit_log WHERE id=?", Integer.class, auditId));
        assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM tuctuc.idempotency_record WHERE actor_id=? AND operation_id=?",
                Integer.class, actor, operation));
    }

    @Test void concurrentRequestsConfirmOnlyOneSupplier() throws Exception {
        var actor = ids.newId(); var operation = ids.newId(); var resource = ids.newId();
        var start = new CountDownLatch(1); var effects = new AtomicInteger();
        java.util.concurrent.Callable<UUID> request = () -> {
            assertTrue(start.await(10, TimeUnit.SECONDS));
            return idempotency.execute(actor, operation, "test.concurrent", Map.of("registro", "igual"), () -> {
                effects.incrementAndGet(); return resource;
            });
        };
        try (var workers = Executors.newFixedThreadPool(2)) {
            var first = workers.submit(request); var second = workers.submit(request); start.countDown();
            assertEquals(resource, first.get(20, TimeUnit.SECONDS));
            assertEquals(resource, second.get(20, TimeUnit.SECONDS));
            assertEquals(1, effects.get());
        }
    }
}
