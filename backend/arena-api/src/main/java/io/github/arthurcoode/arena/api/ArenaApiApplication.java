package io.github.arthurcoode.arena.api;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.context.annotation.Bean;
import org.springframework.scheduling.annotation.EnableScheduling;

import java.time.Clock;

@SpringBootApplication
@ConfigurationPropertiesScan
@EnableScheduling
public class ArenaApiApplication {

    public static void main(String[] args) {
        SpringApplication.run(ArenaApiApplication.class, args);
    }

    /**
     * O relógio do SERVIDOR é a única fonte de tempo (seção 10.3). Injetá-lo como bean, em vez
     * de chamar Instant.now() espalhado, permite testar prazos vencidos sem esperar 15 minutos.
     */
    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }
}
