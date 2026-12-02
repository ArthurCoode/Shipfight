package io.github.arthurcoode.arena.daily;

import io.github.arthurcoode.arena.core.harness.EvaluationResult;
import io.github.arthurcoode.arena.core.harness.Harness;
import io.github.arthurcoode.arena.core.kit.Kit;
import io.github.arthurcoode.arena.core.kit.Language;
import io.github.arthurcoode.arena.core.testcase.TestCase;
import io.github.arthurcoode.arena.sandbox.DockerClient;
import io.github.arthurcoode.arena.sandbox.DockerSandboxLauncher;
import io.github.arthurcoode.arena.sandbox.JobWorkspace;
import io.github.arthurcoode.arena.sandbox.SandboxRuntime;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

/** Roda a prova nas MESMAS condições de uma submissão: pasta de job, permissões e sandbox iguais. */
public final class SandboxProver implements DailyCheck.Prover {

    private final DockerClient docker;
    private final SandboxRuntime runtime;
    private final Path workspaceBase;
    private final String workerId;
    private final Harness harness = new Harness();

    public SandboxProver(DockerClient docker, SandboxRuntime runtime, Path workspaceBase, String workerId) {
        this.docker = docker;
        this.runtime = runtime;
        this.workspaceBase = workspaceBase;
        this.workerId = workerId;
        for (Language language : Language.values()) {
            if (!docker.imageExists(language.image())) {
                throw new IllegalStateException("imagem " + language.image() + " não existe; construa as imagens em sandbox/");
            }
        }
    }

    @Override
    public EvaluationResult run(Kit kit, Language language, Path program, List<TestCase> cases, String job) {
        try (JobWorkspace workspace = JobWorkspace.create(workspaceBase, job); Stream<Path> files = Files.list(program)) {
            for (Path file : files.toList()) {
                Files.copy(file, workspace.directory().resolve(file.getFileName()));
            }
            workspace.seal();
            return harness.run(cases, new DockerSandboxLauncher(docker, runtime, kit.image(language), kit.command(language),
                    kit.limits(), workspace.directory(), job, workerId, message -> { }), kit.limits());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
