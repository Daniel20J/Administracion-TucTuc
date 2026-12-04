package com.tuctuc.common.config;

import java.time.Clock;
import java.time.ZoneId;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
public class TimeConfiguration {
    @Bean
    Clock businessClock() {
        return Clock.system(ZoneId.of("America/Guatemala"));
    }
}
