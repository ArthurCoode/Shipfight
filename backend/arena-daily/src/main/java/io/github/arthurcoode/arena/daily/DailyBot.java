package io.github.arthurcoode.arena.daily;

import io.github.arthurcoode.arena.core.kit.KitLoader;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Random;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.Consumer;
import java.util.stream.Stream;

/**
 * O bot dos desafios diários (ADR 0030): 5 por faixa, novos a cada dia.
 *
 * <p>Nada vai ao ar sem prova. Cada desafio é gerado numa pasta de preparo, e a referência e o
 * starter de TODAS as linguagens rodam no sandbox. O dia só é publicado inteiro, com um rename
 * atômico: a API vê os 15 desafios ou nenhum.
 *
 * <p>O sorteio vem de HMAC(segredo, dia). Os modelos são código aberto; sem o segredo ninguém
 * sabe de antemão os temas, os parâmetros nem os testes ocultos.
 */
public final class DailyBot {

    public static final int PER_TIER = 5;
    private static final int TRIES = 5;

    private final Path directory;
    private final byte[] secret;
    private final DailyCheck.Prover prover;
    private final int threads;
    private final Consumer<String> log;

    public DailyBot(Path directory, String secret, DailyCheck.Prover prover, int threads, Consumer<String> log) {
        if (secret == null || secret.length() < 16) {
            throw new IllegalArgumentException("o segredo dos desafios diários precisa de 16 caracteres ou mais");
        }
        this.directory = directory;
        this.secret = secret.getBytes(StandardCharsets.UTF_8);
        this.prover = prover;
        this.threads = threads;
        this.log = log;
    }

    /** Garante os desafios do dia. @return true se publicou agora; false se já existiam ou outro bot está gerando */
    public boolean ensure(LocalDate day) {
        if (Files.isDirectory(directory.resolve(day.toString()))) {
            return false;
        }
        try {
            Files.createDirectories(directory);
            // Trava de arquivo: dois workers na mesma máquina não geram o mesmo dia.
            try (FileChannel channel = FileChannel.open(directory.resolve(".lock"), StandardOpenOption.CREATE, StandardOpenOption.WRITE);
                 FileLock lock = channel.tryLock()) {
                if (lock == null || Files.isDirectory(directory.resolve(day.toString()))) {
                    return false;
                }
                Path staging = directory.resolve(".staging-" + day);
                delete(staging); // resto de uma geração que caiu
                long started = System.nanoTime();
                generate(day, staging);
                Files.move(staging, directory.resolve(day.toString()), StandardCopyOption.ATOMIC_MOVE);
                log.accept("desafios de " + day + " publicados em " + (System.nanoTime() - started) / 1_000_000_000L + " s");
                return true;
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private void generate(LocalDate day, Path staging) {
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        try {
            List<Future<?>> jobs = new ArrayList<>();
            for (String tier : Library.TIERS) {
                int position = 0;
                for (Library.Template template : pick(day, tier)) {
                    int number = ++position;
                    jobs.add(pool.submit(() -> build(day, tier, number, template, staging)));
                }
            }
            for (Future<?> job : jobs) {
                job.get();
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("geração interrompida", e);
        } catch (ExecutionException e) {
            throw new IllegalStateException("desafios de " + day + " não publicados: " + e.getCause().getMessage(), e.getCause());
        } finally {
            pool.shutdownNow();
            try {
                // Sem esperar, uma thread ainda escreveria no preparo enquanto a próxima tentativa o apaga.
                pool.awaitTermination(3, java.util.concurrent.TimeUnit.MINUTES);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
    }

    /** Um modelo descansa por dia, em rodízio, e a ordem dos demais muda. */
    private List<Library.Template> pick(LocalDate day, String tier) {
        List<Library.Template> all = new ArrayList<>(Library.of(tier));
        List<Library.Template> out = new ArrayList<>();
        for (int i = 0; i < PER_TIER; i++) {
            out.add(all.get((int) Math.floorMod(day.toEpochDay() + 1 + i, (long) all.size())));
        }
        Collections.shuffle(out, new Random(seed(day + "/" + tier)));
        return out;
    }

    private void build(LocalDate day, String tier, int number, Library.Template template, Path staging) {
        String id = "d" + day.toString().replace("-", "") + "-" + tier.toLowerCase() + "-" + number;
        String problem = null;
        for (int attempt = 0; attempt < TRIES; attempt++) {
            long seed = seed(day + "/" + tier + "/" + number + "/" + attempt);
            // O tema avança um passo por dia: o mesmo modelo nunca volta no dia seguinte com a mesma cara.
            int variant = (int) Math.floorMod(day.toEpochDay() + number, (long) template.variants().size());
            Model model = template.build(variant, new Random(seed));
            CaseGenerator.Suite suite = new CaseGenerator(model, seed).generate();
            if (!suite.uncovered().isEmpty()) {
                problem = "regras sem teste: " + suite.uncovered();
                continue;
            }
            Path root = staging.resolve(id);
            delete(root);
            new KitWriter(root).write(id, day, tier, model, suite);
            List<String> problems = new DailyCheck(prover).check(KitLoader.load(root));
            if (problems.isEmpty()) {
                return;
            }
            problem = String.join("; ", problems);
            log.accept(id + " (" + model.id() + "), tentativa " + (attempt + 1) + " recusada: " + problem);
        }
        throw new IllegalStateException(id + ": " + problem);
    }

    private long seed(String what) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret, "HmacSHA256"));
            return ByteBuffer.wrap(mac.doFinal(what.getBytes(StandardCharsets.UTF_8))).getLong();
        } catch (java.security.GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void delete(Path root) {
        if (!Files.exists(root)) {
            return;
        }
        try (Stream<Path> walk = Files.walk(root)) {
            for (Path path : walk.sorted(Comparator.reverseOrder()).toList()) {
                Files.delete(path);
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
