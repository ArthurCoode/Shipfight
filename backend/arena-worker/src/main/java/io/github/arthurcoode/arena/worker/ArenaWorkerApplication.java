package io.github.arthurcoode.arena.worker;

import io.github.arthurcoode.arena.sandbox.DockerClient;
import io.micrometer.core.instrument.MeterRegistry;
import io.github.arthurcoode.arena.daily.DailyBot;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

import java.nio.file.Path;
import java.time.Clock;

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
    SandboxJobExecutor jobExecutor(WorkerProperties properties) {
        if (properties.id() == null || properties.id().isBlank()) {
            LoggerFactory.getLogger(ArenaWorkerApplication.class).warn("ARENA_WORKER_ID não definido: o id inclui o PID, "
                    + "então um worker reiniciado não reconhece os containers órfãos do anterior. Defina em produção.");
        }
        String env = System.getenv().getOrDefault("ARENA_WORKSPACE_DIR",
                Path.of(System.getProperty("java.io.tmpdir"), "arena").toString());
        return new SandboxJobExecutor(new DockerClient(System.getenv().getOrDefault("ARENA_DOCKER", "docker")),
                System.getenv(), properties.resolvedId(), properties.kitsDir(), properties.dailyDir(), Path.of(env));
    }

    /** Sem segredo configurado, o bot fica desligado e o worker só avalia submissões. */
    @Bean
    @ConditionalOnExpression("'${arena.worker.daily-secret:}' != ''")
    DailyScheduler dailyScheduler(SandboxJobExecutor executor, WorkerProperties properties, MeterRegistry registry) {
        DailyBot bot = new DailyBot(properties.dailyDir(), properties.dailySecret(), executor.prover(), 2,
                LoggerFactory.getLogger(DailyBot.class)::info);
        return new DailyScheduler(bot, Clock.system(properties.zone()), registry);
    }

    @Bean
    EvaluationWorker evaluationWorker(JobQueue queue, JobExecutor executor, WorkerProperties properties,
                                      MeterRegistry registry) {
        return new EvaluationWorker(queue, executor, properties, properties.resolvedId(), new WorkerMetrics(registry));
    }
}
