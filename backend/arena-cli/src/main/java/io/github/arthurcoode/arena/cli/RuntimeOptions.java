package io.github.arthurcoode.arena.cli;

import io.github.arthurcoode.arena.core.evaluation.SubmissionEvaluator;
import io.github.arthurcoode.arena.core.evaluation.SubmissionEvaluator.RoundEvaluation;
import io.github.arthurcoode.arena.core.harness.LocalProcessLauncher;
import io.github.arthurcoode.arena.core.harness.ProgramLauncher;
import io.github.arthurcoode.arena.core.kit.Kit;
import io.github.arthurcoode.arena.core.submission.DirectoryPackager;
import io.github.arthurcoode.arena.core.submission.SubmissionExtractor;
import io.github.arthurcoode.arena.core.ArenaException;
import io.github.arthurcoode.arena.sandbox.DockerSandboxLauncher;
import io.github.arthurcoode.arena.sandbox.JobWorkspace;
import io.github.arthurcoode.arena.sandbox.OrphanReaper;
import io.github.arthurcoode.arena.sandbox.SandboxConfig;
import io.github.arthurcoode.arena.sandbox.SandboxRuntime;
import picocli.CommandLine.Option;

import java.io.IOException;
import java.io.PrintWriter;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

/**
 * Opções de execução compartilhadas por evaluate e score, e o fluxo de uma avaliação:
 * <ol>
 *   <li>pasta ou .zip → bytes de um zip (a pasta é compactada de forma determinística);</li>
 *   <li>{@link SubmissionExtractor}: as MESMAS regras que a API vai aplicar (seção 11.3);</li>
 *   <li>pasta do job com permissões restritas, apagada no final;</li>
 *   <li>sandbox Docker (padrão) ou processo local ({@code --trusted}).</li>
 * </ol>
 */
final class RuntimeOptions {

    @Option(names = "--trusted",
            description = "Roda LOCALMENTE, sem sandbox. Só para código seu ou do kit.")
    boolean trusted;

    @Option(names = "--python", description = "Executável do Python no modo --trusted (padrão: ARENA_PYTHON, python ou python3).")
    String python = LocalProcessLauncher.defaultPython();

    @Option(names = "--image", description = "Imagem do sandbox (padrão: runtime_image do kit.yaml).")
    String image;

    record Evaluation(RoundEvaluation result, String submissionSha256) {
    }

    Evaluation evaluate(Kit kit, int round, Path submission, PrintWriter err) {
        byte[] zip = readSubmission(submission);
        SandboxConfig config = SandboxConfig.fromEnvironment();
        String jobId = "cli-" + UUID.randomUUID().toString().substring(0, 8);
        try (JobWorkspace workspace = JobWorkspace.create(config.workspaceBase(), jobId)) {
            SubmissionExtractor.Extracted extracted =
                    new SubmissionExtractor().extract(zip, kit.limits(), workspace.directory());
            workspace.seal();
            ProgramLauncher launcher = trusted
                    ? new LocalProcessLauncher(extracted.directory(), kit.entrypoint(), python)
                    : sandboxLauncher(kit, config, extracted.directory(), jobId, err);
            return new Evaluation(new SubmissionEvaluator().evaluate(kit, round, launcher), extracted.sha256());
        }
    }

    private DockerSandboxLauncher sandboxLauncher(Kit kit, SandboxConfig config, Path programDir, String jobId,
                                                  PrintWriter err) {
        if (!config.docker().available()) {
            throw new ArenaException("Docker não está disponível. Abra o Docker Desktop, ou use --trusted "
                    + "apenas para código seu ou do kit.");
        }
        SandboxRuntime runtime = SandboxRuntime.detect(config.docker(), config.environment());
        OrphanReaper.reap(config.docker(), config.workerId());
        String sandboxImage = image != null ? image : kit.runtimeImage();
        if (!config.docker().imageExists(sandboxImage)) {
            throw new ArenaException("imagem " + sandboxImage + " não encontrada. Construa com: "
                    + "docker build -t " + sandboxImage + " sandbox/python");
        }
        return new DockerSandboxLauncher(config.docker(), runtime, sandboxImage, kit.entrypoint(), kit.limits(),
                programDir, jobId, config.workerId(), message -> {
                    err.println(message);
                    err.flush();
                });
    }

    private static byte[] readSubmission(Path submission) {
        try {
            if (Files.isDirectory(submission)) {
                return DirectoryPackager.zip(submission);
            }
            if (Files.isRegularFile(submission) && submission.toString().toLowerCase().endsWith(".zip")) {
                return Files.readAllBytes(submission);
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        throw new ArenaException("--submission precisa ser uma pasta ou um .zip: " + submission);
    }
}
