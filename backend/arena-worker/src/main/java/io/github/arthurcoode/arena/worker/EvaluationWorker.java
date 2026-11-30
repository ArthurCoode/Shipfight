package io.github.arthurcoode.arena.worker;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.SmartLifecycle;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * O laço do worker: {@code concurrency} threads, cada uma reservando e avaliando um job por vez,
 * mais uma thread que recupera jobs travados a cada {@code recoveryInterval}.
 *
 * <p>Fila vazia → espera {@code pollInterval}. (LISTEN/NOTIFY para acordar na hora fica para
 * depois: com 500 ms de espera máxima, a latência já é pequena perto dos ~2 s de uma avaliação.)
 */
public class EvaluationWorker implements SmartLifecycle {

    private static final Logger log = LoggerFactory.getLogger(EvaluationWorker.class);

    private final JobQueue queue;
    private final JobExecutor executor;
    private final WorkerProperties properties;
    private final String workerId;
    private final AtomicBoolean running = new AtomicBoolean();
    private final List<Thread> threads = new ArrayList<>();
    private final WorkerMetrics metrics;

    public EvaluationWorker(JobQueue queue, JobExecutor executor, WorkerProperties properties, String workerId,
                            WorkerMetrics metrics) {
        this.queue = queue;
        this.executor = executor;
        this.properties = properties;
        this.workerId = workerId;
        this.metrics = metrics;
    }

    /** Sem métricas exportadas (registro em memória): usado nos testes da fila. */
    public EvaluationWorker(JobQueue queue, JobExecutor executor, WorkerProperties properties, String workerId) {
        this(queue, executor, properties, workerId, new WorkerMetrics(new SimpleMeterRegistry()));
    }

    @Override
    public void start() {
        if (!running.compareAndSet(false, true)) {
            return;
        }
        for (int i = 1; i <= properties.concurrency(); i++) {
            threads.add(Thread.ofPlatform().name("arena-worker-" + i).start(this::loop));
        }
        threads.add(Thread.ofPlatform().name("arena-recovery").start(this::recoveryLoop));
        log.info("Worker {} iniciado com {} thread(s)", workerId, properties.concurrency());
    }

    @Override
    public void stop() {
        running.set(false);
        threads.forEach(Thread::interrupt);
        for (Thread thread : threads) {
            try {
                thread.join(30_000);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
        threads.clear();
    }

    @Override
    public boolean isRunning() {
        return running.get();
    }

    /** Processa no máximo um job. Público para os testes dirigirem o worker passo a passo. */
    public boolean processOne() {
        Optional<JobQueue.ClaimedJob> claimed = queue.claim(workerId);
        if (claimed.isEmpty()) {
            return false;
        }
        JobQueue.ClaimedJob job = claimed.get();
        metrics.queueWait(job.waitSeconds());
        long started = System.nanoTime();
        try {
            JobQueue.StoredResult result = executor.execute(queue.load(job));
            metrics.recordEvaluation(Duration.ofNanos(System.nanoTime() - started));
            if (queue.complete(job, result)) {
                metrics.outcome(WorkerMetrics.Outcome.DONE);
                metrics.cases(result.cases());
            } else {
                log.warn("Job {} foi reassumido por outro worker; resultado descartado", job.id());
            }
        } catch (JobExecutor.PermanentFailure e) {
            log.error("Job {} falhou de forma permanente: {}", job.id(), e.getMessage());
            queue.fail(job);
            metrics.outcome(WorkerMetrics.Outcome.FAILED);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            release(job);
        } catch (Exception e) {
            log.error("Job {} falhou (tentativa {}): {}", job.id(), job.attempts(), e.toString());
            release(job);
        }
        return true;
    }

    private void release(JobQueue.ClaimedJob job) {
        queue.release(job, properties.maxAttempts());
        metrics.outcome(job.attempts() >= properties.maxAttempts()
                ? WorkerMetrics.Outcome.FAILED : WorkerMetrics.Outcome.RETRIED);
    }

    private void loop() {
        while (running.get() && !Thread.currentThread().isInterrupted()) {
            try {
                if (!processOne()) {
                    Thread.sleep(properties.pollInterval());
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } catch (RuntimeException e) {
                log.error("Erro no laço do worker (banco fora?)", e);
                sleepQuietly();
            }
        }
    }

    private void recoveryLoop() {
        while (running.get() && !Thread.currentThread().isInterrupted()) {
            try {
                JobQueue.Recovery recovery = queue.recoverStale(properties.staleAfter(), properties.maxAttempts());
                if (recovery.requeued() + recovery.failed() > 0) {
                    log.warn("Jobs travados: {} devolvido(s) à fila, {} marcado(s) como FAILED",
                            recovery.requeued(), recovery.failed());
                }
                Thread.sleep(properties.recoveryInterval());
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } catch (RuntimeException e) {
                log.error("Erro na recuperação de jobs travados", e);
                sleepQuietly();
            }
        }
    }

    private void sleepQuietly() {
        try {
            Thread.sleep(properties.pollInterval());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
