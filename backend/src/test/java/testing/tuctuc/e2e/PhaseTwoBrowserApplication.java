package testing.tuctuc.e2e;

import com.tuctuc.TucTucApplication;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.context.annotation.Profile;

/** Test-classpath launcher only: this class and its clock are absent from the production JAR. */
public final class PhaseTwoBrowserApplication {
    private PhaseTwoBrowserApplication() { }

    public static void main(String[] args) {
        var application = new SpringApplication(TucTucApplication.class, BrowserClockConfiguration.class);
        application.setAdditionalProfiles("e2e-clock");
        application.setDefaultProperties(Map.of("server.address", "127.0.0.1", "server.port", "8098",
                "tuctuc.quotas.scheduler-enabled", "false"));
        application.run(args);
    }

    @TestConfiguration(proxyBeanMethods = false)
    @Profile("e2e-clock")
    public static class BrowserClockConfiguration {
        @Bean @Primary
        Clock controlledBrowserClock(@Value("${e2e.clock-file}") String file) {
            return new FileClock(Path.of(file).toAbsolutePath().normalize(), ZoneId.of("America/Guatemala"));
        }
    }

    private static final class FileClock extends Clock {
        private final Path file;
        private final ZoneId zone;
        FileClock(Path file, ZoneId zone) { this.file = file; this.zone = zone; instant(); }
        @Override public ZoneId getZone() { return zone; }
        @Override public Clock withZone(ZoneId requested) { return new FileClock(file, requested); }
        @Override public Instant instant() {
            try { return Instant.parse(Files.readString(file).trim()); }
            catch (IOException | RuntimeException failure) { throw new IllegalStateException("Reloj exclusivo de pruebas no disponible"); }
        }
    }
}
