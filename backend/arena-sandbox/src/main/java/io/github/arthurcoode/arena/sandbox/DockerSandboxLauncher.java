package io.github.arthurcoode.arena.sandbox;

import io.github.arthurcoode.arena.core.ArenaException;
import io.github.arthurcoode.arena.core.harness.PlayerEnvironment;
import io.github.arthurcoode.arena.core.harness.PlayerProcess;
import io.github.arthurcoode.arena.core.harness.ProgramLauncher;
import io.github.arthurcoode.arena.core.kit.KitLimits;
import io.github.arthurcoode.arena.core.kit.Language;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Consumer;

/**
 * Sobe o programa do jogador num container efêmero e isolado (seção 11.2).
 *
 * <p>Por que cada flag existe (detalhe em docs/decisions/0022):
 * <ul>
 *   <li>{@code --runtime=runsc}: gVisor, um kernel em espaço de usuário entre o jogador e o host;</li>
 *   <li>{@code --network=none}: sem rede, sem exfiltração nem ataques a terceiros;</li>
 *   <li>{@code --read-only} + {@code --tmpfs /tmp:noexec}: nada persiste e nada gravado executa;</li>
 *   <li>{@code --memory} = {@code --memory-swap}: limite de memória sem swap extra;</li>
 *   <li>{@code --cpus}: um jogador não monopoliza a máquina;</li>
 *   <li>{@code --pids-limit}: barra fork bomb;</li>
 *   <li>{@code --cap-drop=ALL} + {@code no-new-privileges}: sem capabilities e sem escalar via setuid;</li>
 *   <li>{@code --user=10001}: nunca root dentro do container;</li>
 *   <li>{@code --ulimit nofile}: poucos arquivos abertos;</li>
 *   <li>bind mount {@code :ro}: o jogador lê o próprio código e nada mais.</li>
 *   <li>{@code --ipc=none}: sem {@code /dev/shm}, que seria um segundo lugar gravável;</li>
 *   <li>{@code --log-driver=none}: a saída hostil não vai para o disco do host (o attach continua);</li>
 *   <li>{@code --pull=never}: nunca baixa uma imagem desconhecida com o nome da nossa.</li>
 * </ul>
 * Limites de recurso vêm do kit.yaml. As flags de isolamento são fixas aqui e o kit NÃO pode
 * mudá-las (ADR 0018).
 *
 * <p>Nunca são repassados ao container: socket do Docker, variáveis de ambiente do worker,
 * credenciais ou pastas de outros jobs (seção 11.3).
 */
public final class DockerSandboxLauncher implements ProgramLauncher {

    public static final Duration BOOT_ALLOWANCE = Duration.ofSeconds(3);
    private static final String RED = "\u001B[31m";
    private static final String RESET = "\u001B[0m";

    private final DockerClient docker;
    private final SandboxRuntime runtime;
    private final String image;
    private final List<String> entrypoint;
    private final KitLimits limits;
    private final Path programDir;
    private final String jobId;
    private final String workerId;
    private int attempt;

    public DockerSandboxLauncher(DockerClient docker, SandboxRuntime runtime, String image, List<String> entrypoint,
                                 KitLimits limits, Path programDir, String jobId, String workerId,
                                 Consumer<String> warnings) {
        this.docker = docker;
        this.runtime = runtime;
        this.image = image;
        this.entrypoint = List.copyOf(entrypoint);
        this.limits = limits;
        this.programDir = programDir.toAbsolutePath().normalize();
        this.jobId = jobId;
        this.workerId = workerId;
        if (runtime.insecure()) {
            // Seção 11.3: aviso em vermelho a CADA job quando o runtime inseguro está ligado.
            warnings.accept(RED + "AVISO: job " + jobId + " rodando SEM gVisor (" + SandboxRuntime.INSECURE_FLAG
                    + "=true). Aceitável só em desenvolvimento." + RESET);
        }
    }

    /** Nome do container da n-ésima subida deste job (o harness reinicia após crash/timeout). */
    String containerName(int attemptNumber) {
        return "arena-job-" + jobId + "-" + attemptNumber;
    }

    /** O comando completo do {@code docker run}. Público no pacote para teste. */
    List<String> command(String containerName) {
        String memory = limits.memoryMb() + "m";
        List<String> command = new ArrayList<>(List.of(docker.executable(), "run", "--rm", "-i"));
        if (runtime.dockerRuntime() != null) {
            command.add("--runtime=" + runtime.dockerRuntime());
        }
        command.addAll(List.of(
                "--network=none",
                "--read-only",
                "--ipc=none",
                "--log-driver=none",
                "--pull=never",
                "--tmpfs", "/tmp:rw,size=16m,noexec",
                "--memory=" + memory, "--memory-swap=" + memory,
                "--cpus=" + limits.cpus().toPlainString(),
                "--pids-limit=" + limits.pids(),
                "--cap-drop=ALL",
                "--security-opt=no-new-privileges",
                "--user=10001:10001",
                "--ulimit", "nofile=64:64",
                "-v", programDir + ":/app:ro",
                "-w", "/app",
                "--name", containerName,
                "--label", "arena.job=" + jobId,
                "--label", "arena.worker=" + workerId));
        // Só as variáveis fixas do jogador (ADR 0016), em ordem estável. Nada do ambiente do worker.
        for (Map.Entry<String, String> variable : new TreeMap<>(PlayerEnvironment.of(entrypoint)).entrySet()) {
            command.add("-e");
            command.add(variable.getKey() + "=" + variable.getValue());
        }
        command.add(image);
        command.addAll(entrypoint);
        return command;
    }

    @Override
    public PlayerProcess start(int maxOutputBytes) {
        if (!Files.isRegularFile(programDir.resolve(entrypoint.getLast()))) {
            throw new ArenaException(entrypoint.getLast() + " não encontrado em " + programDir);
        }
        String name = containerName(++attempt);
        try {
            Process process = new ProcessBuilder(command(name)).start();
            // Matar o processo `docker run` NÃO para o container: o killHook faz docker kill.
            return new PlayerProcess(process, maxOutputBytes, () -> docker.killAndRemove(name));
        } catch (IOException e) {
            throw new ArenaException("não foi possível iniciar o container: " + e.getMessage(), e);
        }
    }

    @Override
    public Duration bootAllowance() {
        return entrypoint.getFirst().equals("java") ? Language.JAVA.bootAllowance() : BOOT_ALLOWANCE;
    }

    @Override
    public String describe() {
        return "docker " + image + (runtime.insecure() ? " [runc, SEM gVisor]" : " [gVisor (runsc)]");
    }
}
