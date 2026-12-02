package io.github.arthurcoode.arena.worker;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.lang.management.ManagementFactory;
import java.net.InetAddress;
import java.nio.file.Path;
import java.time.Duration;
import java.time.ZoneId;

/** Prefixo {@code arena.worker} no application.yml. */
@ConfigurationProperties("arena.worker")
public record WorkerProperties(String id, int concurrency, Duration pollInterval, Duration staleAfter,
                               Duration recoveryInterval, int maxAttempts, Path kitsDir, Path dailyDir, String dailySecret,
                               ZoneId zone) {

    /** Identificador gravado em {@code locked_by} e na label dos containers. */
    public String resolvedId() {
        if (id != null && !id.isBlank()) {
            return id;
        }
        String host;
        try {
            host = InetAddress.getLocalHost().getHostName();
        } catch (Exception e) {
            host = "worker";
        }
        long pid = ManagementFactory.getRuntimeMXBean().getPid();
        return (host + "-" + pid).replaceAll("[^A-Za-z0-9_.-]", "-");
    }
}
