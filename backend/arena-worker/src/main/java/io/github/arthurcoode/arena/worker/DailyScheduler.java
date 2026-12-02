package io.github.arthurcoode.arena.worker;

import io.github.arthurcoode.arena.daily.DailyBot;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.SmartLifecycle;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;

/**
 * Acorda o bot. A cada 10 minutos confere se os desafios de HOJE e de AMANHÃ existem e gera o que
 * faltar. Gerar com um dia de antecedência dá mais de cem novas tentativas antes de alguém notar
 * uma falha, e faz a virada da meia-noite ser só uma troca de pasta já pronta.
 */
public class DailyScheduler implements SmartLifecycle {

    private static final Logger log = LoggerFactory.getLogger(DailyScheduler.class);
    private static final Duration INTERVAL = Duration.ofMinutes(10);

    private final DailyBot bot;
    private final Clock clock;
    private final Counter published;
    private final Counter failures;
    private volatile Thread thread;

    /** @param clock no fuso em que o dia vira (America/Sao_Paulo) */
    public DailyScheduler(DailyBot bot, Clock clock, MeterRegistry meters) {
        this.bot = bot;
        this.clock = clock;
        this.published = Counter.builder("arena_daily_published").description("Dias de desafios publicados").register(meters);
        this.failures = Counter.builder("arena_daily_failures").description("Gerações de desafios que falharam").register(meters);
    }

    /** Uma passada. Público para os testes. Uma falha hoje não impede tentar amanhã. */
    public void tick() {
        LocalDate today = LocalDate.now(clock);
        for (LocalDate day : new LocalDate[] {today, today.plusDays(1)}) {
            try {
                if (bot.ensure(day)) {
                    published.increment();
                }
            } catch (RuntimeException e) {
                failures.increment();
                log.error("Bot diário: {}", e.getMessage());
            }
        }
    }

    @Override
    public void start() {
        thread = Thread.ofPlatform().daemon().name("arena-daily").start(() -> {
            while (!Thread.currentThread().isInterrupted()) {
                tick();
                try {
                    Thread.sleep(INTERVAL);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
        });
        log.info("Bot dos desafios diários ligado");
    }

    @Override
    public void stop() {
        Thread running = thread;
        if (running != null) {
            running.interrupt();
        }
        thread = null;
    }

    @Override
    public boolean isRunning() {
        return thread != null;
    }
}
