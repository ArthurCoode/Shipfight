package io.github.arthurcoode.arena.worker;

import io.github.arthurcoode.arena.core.evaluation.SubmissionEvaluator;
import io.github.arthurcoode.arena.core.evaluation.SubmissionEvaluator.RoundEvaluation;
import io.github.arthurcoode.arena.core.kit.Kit;
import io.github.arthurcoode.arena.core.kit.KitLoader;
import io.github.arthurcoode.arena.core.kit.Language;
import io.github.arthurcoode.arena.daily.SandboxProver;
import io.github.arthurcoode.arena.core.submission.SubmissionExtractor;
import io.github.arthurcoode.arena.core.submission.SubmissionRejectedException;
import io.github.arthurcoode.arena.sandbox.DockerClient;
import io.github.arthurcoode.arena.sandbox.DockerSandboxLauncher;
import io.github.arthurcoode.arena.sandbox.JobWorkspace;
import io.github.arthurcoode.arena.sandbox.OrphanReaper;
import io.github.arthurcoode.arena.sandbox.SandboxRuntime;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

/**
 * Avaliação real: extrai o zip na pasta do job, sobe o sandbox e roda os testes ocultos.
 *
 * <p>Na criação, falha rápido se o ambiente não for seguro: sem gVisor (e sem a flag de dev),
 * o worker nem sobe (seção 11.3). Também remove containers órfãos deste worker.
 */
public class SandboxJobExecutor implements JobExecutor {

    private static final Logger log = LoggerFactory.getLogger(SandboxJobExecutor.class);

    private final DockerClient docker;
    private final SandboxRuntime runtime;
    private final String workerId;
    private final Path workspaceBase;
    private final Path dailyDir;
    private final Map<String, Kit> kits = new ConcurrentHashMap<>();
    private final Map<String, String> imageRefs = new ConcurrentHashMap<>();
    private final SubmissionEvaluator evaluator = new SubmissionEvaluator();
    private final SubmissionExtractor extractor = new SubmissionExtractor();

    public SandboxJobExecutor(DockerClient docker, Map<String, String> environment, String workerId,
                              Path kitsDir, Path dailyDir, Path workspaceBase) {
        this.dailyDir = dailyDir;
        this.docker = docker;
        this.workerId = workerId;
        this.workspaceBase = workspaceBase;
        if (!docker.available()) {
            throw new IllegalStateException("Docker indisponível: o worker não consegue avaliar submissões");
        }
        this.runtime = SandboxRuntime.detect(docker, environment); // recusa sem gVisor
        int orphans = OrphanReaper.reap(docker, workerId);
        if (orphans > 0) {
            log.warn("{} container(s) órfão(s) do worker {} removido(s)", orphans, workerId);
        }
        loadKits(kitsDir);
        log.info("Sandbox pronto: runtime={}, kits={}", runtime, kits.keySet());
    }

    @Override
    public JobQueue.StoredResult execute(JobQueue.JobInput input) throws Exception {
        Kit kit = kit(input.kitId());
        if (kit == null || !kit.version().equals(input.kitVersion())) {
            throw new PermanentFailure("kit " + input.kitId() + " " + input.kitVersion() + " não está disponível neste worker");
        }
        // Os testes em disco precisam ser EXATAMENTE os registrados na partida (seção 10.4).
        if (!kit.hiddenTestsHash().equals(input.hiddenTestsHash())) {
            throw new PermanentFailure("os testes ocultos do kit " + kit.id() + " " + kit.version()
                    + " no worker diferem dos registrados no banco");
        }

        Language language = Language.of(input.language());
        if (!kit.languages().contains(language)) {
            throw new PermanentFailure("o kit " + kit.id() + " não aceita " + language.label());
        }
        long started = System.nanoTime();
        String jobId = "job-" + input.jobId();
        try (JobWorkspace workspace = JobWorkspace.create(workspaceBase, jobId)) {
            SubmissionExtractor.Extracted extracted;
            try {
                extracted = extractor.extract(input.content(), kit.limits(), language, workspace.directory());
            } catch (SubmissionRejectedException e) {
                throw new PermanentFailure("zip inválido (a API deveria ter recusado): " + e.getMessage());
            }
            workspace.seal();
            String image = kit.image(language);
            DockerSandboxLauncher launcher = new DockerSandboxLauncher(docker, runtime, image, kit.command(language),
                    kit.limits(), extracted.directory(), jobId, workerId, log::warn);
            RoundEvaluation evaluation = input.practice()
                    ? evaluator.practice(kit, input.round(), launcher) : evaluator.evaluate(kit, input.round(), launcher);
            return new JobQueue.StoredResult(
                    evaluation.score().passed(), evaluation.score().total(), evaluation.score().displayPoints(),
                    TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started), evaluation.kitVersion(),
                    evaluation.hiddenTestsHash(), imageRef(image), evaluation.harnessVersion(), input.sha256(),
                    evaluation.result().stderr(), evaluation.result().cases(), input.practice());
        }
    }

    /** Imagem com o id do conteúdo (sha256): a tag sozinha pode apontar para outra imagem amanhã. */
    private String imageRef(String image) {
        return imageRefs.computeIfAbsent(image, name -> {
            DockerClient.Result result = docker.run("image", "inspect", "--format", "{{.Id}}", name);
            return result.ok() ? name + "@" + result.stdout().strip() : name;
        });
    }

    /** Os desafios diários são publicados com o worker no ar: carrega na primeira vez que precisar. */
    private Kit kit(String id) {
        Kit known = kits.get(id);
        if (known != null || dailyDir == null || !Files.isDirectory(dailyDir) || !id.matches("d\\d{8}-[a-z]+-\\d+")) {
            return known;
        }
        Path dir = dailyDir.resolve(id.substring(1, 5) + "-" + id.substring(5, 7) + "-" + id.substring(7, 9)).resolve(id);
        if (!Files.isRegularFile(dir.resolve("kit.yaml"))) {
            return null;
        }
        Kit loaded = KitLoader.load(dir);
        kits.put(id, loaded);
        return loaded;
    }

    /** O mesmo sandbox das submissões, para o bot provar os desafios antes de publicar. */
    public SandboxProver prover() {
        return new SandboxProver(docker, runtime, workspaceBase, workerId);
    }

    private void loadKits(Path kitsDir) {
        if (!Files.isDirectory(kitsDir)) {
            throw new IllegalStateException("pasta de kits não encontrada: " + kitsDir.toAbsolutePath());
        }
        try (Stream<Path> children = Files.list(kitsDir)) {
            children.filter(dir -> Files.isRegularFile(dir.resolve("kit.yaml")))
                    .map(KitLoader::load)
                    .forEach(kit -> kits.put(kit.id(), kit));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
