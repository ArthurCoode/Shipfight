package io.github.arthurcoode.arena.sandbox;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermission;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

/**
 * Pasta de um job no host: {@code <base>/<jobId>}, montada como {@code /app:ro} no container.
 *
 * <p>Permissões (POSIX; ADR 0022, que simplifica a ADR 0018):
 * <ul>
 *   <li>{@code <base>}: 0700, dono = usuário do worker. Outros usuários do host não atravessam a
 *       pasta, logo não leem nenhum job.</li>
 *   <li>pasta do job: 0755; arquivos: 0644. O processo do container (uid 10001) lê pelos bits
 *       de "outros". O daemon (root) resolve o bind mount sem precisar atravessar {@code <base>}
 *       como 10001.</li>
 * </ul>
 * No Windows (dev, Docker Desktop) as permissões POSIX não se aplicam.
 *
 * <p>{@link #close()} apaga tudo, com sucesso ou falha (seção 11.3).
 */
public final class JobWorkspace implements AutoCloseable {

    private static final Set<PosixFilePermission> BASE = PosixFilePermissions.fromString("rwx------");
    private static final Set<PosixFilePermission> DIR = PosixFilePermissions.fromString("rwxr-xr-x");
    private static final Set<PosixFilePermission> FILE = PosixFilePermissions.fromString("rw-r--r--");

    private final Path directory;

    private JobWorkspace(Path directory) {
        this.directory = directory;
    }

    public static JobWorkspace create(Path base, String jobId) {
        if (!jobId.matches("[A-Za-z0-9_-]{1,64}")) {
            throw new IllegalArgumentException("jobId inválido: " + jobId);
        }
        try {
            Files.createDirectories(base);
            setPermissions(base, BASE);
            Path directory = base.resolve(jobId);
            if (Files.exists(directory)) {
                deleteRecursively(directory); // resto de um job anterior que caiu
            }
            Files.createDirectory(directory);
            return new JobWorkspace(directory.toAbsolutePath().normalize());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    public Path directory() {
        return directory;
    }

    /** Aplica as permissões finais depois de extrair os arquivos. */
    public void seal() {
        try (Stream<Path> walk = Files.walk(directory)) {
            for (Path path : walk.toList()) {
                setPermissions(path, Files.isDirectory(path) ? DIR : FILE);
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @Override
    public void close() {
        try {
            deleteRecursively(directory);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    static boolean posixSupported() {
        return FileSystems.getDefault().supportedFileAttributeViews().contains("posix");
    }

    private static void setPermissions(Path path, Set<PosixFilePermission> permissions) throws IOException {
        if (posixSupported()) {
            Files.setPosixFilePermissions(path, permissions);
        }
    }

    private static void deleteRecursively(Path root) throws IOException {
        if (!Files.exists(root)) {
            return;
        }
        List<Path> paths;
        try (Stream<Path> walk = Files.walk(root)) {
            paths = walk.sorted(Comparator.reverseOrder()).toList();
        }
        for (Path path : paths) {
            Files.deleteIfExists(path);
        }
    }
}
