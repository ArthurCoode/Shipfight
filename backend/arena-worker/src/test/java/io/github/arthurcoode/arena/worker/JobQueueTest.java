package io.github.arthurcoode.arena.worker;

import io.github.arthurcoode.arena.core.harness.CaseResult;
import io.github.arthurcoode.arena.core.harness.CaseStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.postgresql.PGConnection;
import org.postgresql.PGNotification;

import java.math.BigDecimal;
import java.sql.Connection;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

/** Critérios de aceite da Etapa 3 para a fila (seção 16), contra um PostgreSQL real. */
@Timeout(value = 60, unit = TimeUnit.SECONDS)
class JobQueueTest {

    private final JobQueue queue = new JobQueue(Database.JDBC, Database.TRANSACTIONS);
    private UUID match;

    @BeforeEach
    void setUp() {
        Database.clean();
        match = Database.match("a".repeat(64));
    }

    private static JobQueue.StoredResult result(int passed, int total) {
        List<CaseResult> cases = new ArrayList<>();
        for (int i = 0; i < total; i++) {
            cases.add(new CaseResult("caso_" + i, 1, i < passed ? CaseStatus.PASSED : CaseStatus.FAILED, 1, null));
        }
        return new JobQueue.StoredResult(passed, total, new BigDecimal("100.00"), 5, "1.0.0", "a".repeat(64),
                "img@sha256:x", "0.1.0", "0".repeat(64), "stderr secreto", cases, false);
    }

    private static void await(BooleanSupplier condition) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(30);
        while (!condition.getAsBoolean()) {
            if (System.nanoTime() > deadline) {
                throw new AssertionError("condição não atingida em 30 s");
            }
            Thread.sleep(50);
        }
    }

    // ---------- exatamente uma vez ----------

    @Test
    void doisWorkersE20JobsCadaJobEProcessadoExatamenteUmaVez() throws Exception {
        List<Long> jobs = new ArrayList<>();
        for (int i = 0; i < 20; i++) {
            jobs.add(Database.job(match, 1, new byte[] {1}));
        }
        Map<Long, List<String>> processedBy = new ConcurrentHashMap<>();
        JobExecutor recording = input -> {
            processedBy.computeIfAbsent(input.jobId(), id -> Collections.synchronizedList(new ArrayList<>()))
                    .add(Thread.currentThread().getName());
            Thread.sleep(20); // deixa a disputa pelos jobs acontecer de verdade
            return result(1, 1);
        };
        // 2 workers com 2 threads cada: 4 consumidores disputando a mesma fila.
        EvaluationWorker workerA = new EvaluationWorker(queue, recording,
                Database.properties(2, Duration.ofMinutes(5), Duration.ofSeconds(5)), "worker-a");
        EvaluationWorker workerB = new EvaluationWorker(queue, recording,
                Database.properties(2, Duration.ofMinutes(5), Duration.ofSeconds(5)), "worker-b");
        workerA.start();
        workerB.start();
        try {
            await(() -> Database.JDBC.queryForObject(
                    "SELECT count(*) FROM evaluation_jobs WHERE status = 'DONE'", Integer.class) == 20);
        } finally {
            workerA.stop();
            workerB.stop();
        }

        assertThat(processedBy.keySet()).containsExactlyInAnyOrderElementsOf(jobs);
        assertThat(processedBy.values()).allSatisfy(executions -> assertThat(executions).hasSize(1));
        assertThat(Database.JDBC.queryForList("SELECT attempts FROM evaluation_jobs", Integer.class)).containsOnly(1);
        assertThat(Database.JDBC.queryForObject("SELECT count(*) FROM evaluation_results", Integer.class)).isEqualTo(20);
        Set<String> owners = Set.copyOf(Database.JDBC.queryForList("SELECT locked_by FROM evaluation_jobs", String.class));
        assertThat(owners).as("os dois workers participaram").containsExactlyInAnyOrder("worker-a", "worker-b");
    }

    // ---------- worker cai no meio do job ----------

    /**
     * O worker A reserva o job e "trava" no meio (como um processo morto). O worker B percebe o job
     * parado há mais de {@code staleAfter}, devolve à fila e o conclui. Quando A finalmente termina,
     * o fencing descarta o resultado atrasado: um único resultado, do B.
     */
    @Test
    void workerQueCaiNoMeioDoJobTemOJobRetomadoPorOutro() throws Exception {
        long job = Database.job(match, 1, new byte[] {1});
        CountDownLatch aStarted = new CountDownLatch(1);
        CountDownLatch releaseA = new CountDownLatch(1);
        JobExecutor hanging = input -> {
            aStarted.countDown();
            while (true) {
                try {
                    if (releaseA.await(100, TimeUnit.MILLISECONDS)) {
                        break;
                    }
                } catch (InterruptedException ignored) {
                    // um processo morto não responde a interrupção: ignora de propósito
                }
            }
            return result(0, 1);
        };
        EvaluationWorker workerA = new EvaluationWorker(queue, hanging,
                Database.properties(1, Duration.ofMinutes(5), Duration.ofMinutes(5)), "worker-a");
        EvaluationWorker workerB = new EvaluationWorker(queue, input -> result(1, 1),
                Database.properties(1, Duration.ofSeconds(1), Duration.ofMillis(200)), "worker-b");

        workerA.start();
        assertThat(aStarted.await(10, TimeUnit.SECONDS)).isTrue();
        assertThat(Database.status(job)).isEqualTo("RUNNING");

        workerB.start();
        try {
            await(() -> Database.status(job).equals("DONE"));
            releaseA.countDown(); // A "acorda" e tenta gravar o resultado atrasado
            Thread.sleep(500);
        } finally {
            releaseA.countDown();
            workerB.stop();
            workerA.stop();
        }

        assertThat(Database.attempts(job)).isEqualTo(2);
        assertThat(Database.JDBC.queryForObject("SELECT locked_by FROM evaluation_jobs WHERE id = ?", String.class, job))
                .isEqualTo("worker-b");
        assertThat(Database.JDBC.queryForList("SELECT passed FROM evaluation_results", Integer.class))
                .as("só o resultado do worker B, nenhum duplicado").containsExactly(1);
    }

    @Test
    void jobTravadoVoltaParaAFilaOuViraFailedDepoisDe3Tentativas() {
        long retry = Database.job(match, 1, new byte[] {1});
        long exhausted = Database.job(match, 1, new byte[] {2});
        long recent = Database.job(match, 1, new byte[] {3});
        Database.JDBC.update("UPDATE evaluation_jobs SET status = 'RUNNING', locked_by = 'morto', "
                + "locked_at = now() - interval '2 minutes', attempts = 1 WHERE id = ?", retry);
        Database.JDBC.update("UPDATE evaluation_jobs SET status = 'RUNNING', locked_by = 'morto', "
                + "locked_at = now() - interval '2 minutes', attempts = 3 WHERE id = ?", exhausted);
        Database.JDBC.update("UPDATE evaluation_jobs SET status = 'RUNNING', locked_by = 'vivo', "
                + "locked_at = now(), attempts = 1 WHERE id = ?", recent);

        JobQueue.Recovery recovery = queue.recoverStale(Duration.ofSeconds(60), 3);

        assertThat(recovery).isEqualTo(new JobQueue.Recovery(1, 1));
        assertThat(Database.status(retry)).isEqualTo("PENDING");
        assertThat(Database.status(exhausted)).isEqualTo("FAILED");
        assertThat(Database.status(recent)).as("job ainda dentro do prazo não é tocado").isEqualTo("RUNNING");
    }

    // ---------- falhas na avaliação ----------

    @Test
    void falhaDeInfraestruturaVoltaParaAFilaAteEsgotarAsTentativas() {
        long job = Database.job(match, 1, new byte[] {1});
        EvaluationWorker worker = new EvaluationWorker(queue, input -> {
            throw new IllegalStateException("Docker fora do ar");
        }, Database.properties(1, Duration.ofMinutes(5), Duration.ofMinutes(5)), "worker-a");

        worker.processOne();
        assertThat(Database.status(job)).isEqualTo("PENDING");
        worker.processOne();
        worker.processOne();
        assertThat(Database.status(job)).isEqualTo("FAILED");
        assertThat(Database.attempts(job)).isEqualTo(3);
    }

    @Test
    void falhaPermanenteViraFailedNaHora() {
        long job = Database.job(match, 1, new byte[] {1});
        new EvaluationWorker(queue, input -> {
            throw new JobExecutor.PermanentFailure("kit divergente");
        }, Database.properties(1, Duration.ofMinutes(5), Duration.ofMinutes(5)), "worker-a").processOne();
        assertThat(Database.status(job)).isEqualTo("FAILED");
        assertThat(Database.attempts(job)).isEqualTo(1);
    }

    // ---------- resultado e aviso à API ----------

    @Test
    void conclusaoGravaResultadoCasosEAvisaComNotify() throws Exception {
        long job = Database.job(match, 1, new byte[] {1});
        try (Connection listener = Database.DATA_SOURCE.getConnection()) {
            listener.createStatement().execute("LISTEN evaluation_done");

            new EvaluationWorker(queue, input -> result(2, 3),
                    Database.properties(1, Duration.ofMinutes(5), Duration.ofMinutes(5)), "worker-a").processOne();

            PGNotification[] notifications = listener.unwrap(PGConnection.class).getNotifications(5000);
            assertThat(notifications).extracting(PGNotification::getParameter).containsExactly(String.valueOf(job));
        }
        assertThat(Database.status(job)).isEqualTo("DONE");
        Map<String, Object> stored = Database.JDBC.queryForMap("SELECT passed, total, stderr_excerpt FROM evaluation_results");
        assertThat(stored).containsEntry("passed", 2).containsEntry("total", 3);
        List<String> cases = Database.JDBC.queryForList(
                "SELECT case_name || '=' || status FROM test_case_results ORDER BY position", String.class);
        assertThat(cases).containsExactly("caso_0=PASSED", "caso_1=PASSED", "caso_2=FAILED");
    }

    @Test
    void filaVaziaNaoReservaNada() {
        assertThat(queue.claim("worker-a")).isEmpty();
        long job = Database.job(match, 1, new byte[] {1});
        Database.JDBC.update("UPDATE evaluation_jobs SET status = 'CANCELLED' WHERE id = ?", job);
        assertThat(queue.claim("worker-a")).as("jobs cancelados não são avaliados").isEmpty();
    }

    @Test
    void fifoPorOrdemDeCriacao() {
        List<Long> jobs = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            jobs.add(Database.job(match, 1, new byte[] {1}));
        }
        List<Long> claimed = jobs.stream().map(j -> queue.claim("worker-a").orElseThrow().id()).collect(Collectors.toList());
        assertThat(claimed).containsExactlyElementsOf(jobs);
    }
}
