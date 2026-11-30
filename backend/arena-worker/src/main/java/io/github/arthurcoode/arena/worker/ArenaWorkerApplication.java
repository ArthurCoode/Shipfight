package io.github.arthurcoode.arena.worker;

import io.github.arthurcoode.arena.sandbox.DockerClient;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

import java.nio.file.Path;

/**
 * O worker: consome a fila e avalia no sandbox. Roda no HOST (ADR 0017), porque controla o
 * Docker. A ligação entre as peças fica explícita aqui, em vez de anotações espalhadas.
 */
@SpringBootApplication
@EnableConfigurationProperties(WorkerProperties.class)
public class ArenaWorkerApplication {

    public static void main(String[] args) {
        SpringApplication.run(ArenaWorkerApplication.class, args);
    }

    @Bean
    JobQueue jobQueue(JdbcTemplate jdbc, TransactionTemplate transactions) {
        return new JobQueue(jdbc, transactions);
    }

    @Bean
    JobExecutor jobExecutor(WorkerProperties properties) {
        String env = System.getenv().getOrDefault("ARENA_WORKSPACE_DIR",
                Path.of(System.getProperty("java.io.tmpdir"), "arena").toString());
        return new SandboxJobExecutor(new DockerClient(System.getenv().getOrDefault("ARENA_DOCKER", "docker")),
                System.getenv(), properties.resolvedId(), properties.kitsDir(), Path.of(env));
    }

    @Bean
    EvaluationWorker evaluationWorker(JobQueue queue, JobExecutor executor, WorkerProperties properties,
                                      MeterRegistry registry) {
        return new EvaluationWorker(queue, executor, properties, properties.resolvedId(), new WorkerMetrics(registry));
    }
}
