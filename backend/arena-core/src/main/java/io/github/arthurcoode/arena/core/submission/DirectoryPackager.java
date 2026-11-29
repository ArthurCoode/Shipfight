package io.github.arthurcoode.arena.core.submission;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * Compacta uma pasta num zip em memória, de forma DETERMINÍSTICA (ordem fixa, data fixa).
 *
 * <p>Usado pelo CLI: uma submissão em pasta passa pelo mesmo {@link SubmissionExtractor} que
 * um zip enviado. Um único caminho de validação, e o sha256 da mesma pasta é sempre o mesmo.
 * A pasta {@code __pycache__} é ignorada: é gerada pelo Python, não faz parte da solução.
 */
public final class DirectoryPackager {

    private static final FileTime FIXED_TIME = FileTime.fromMillis(315_532_800_000L); // 1980-01-01, mínimo do zip

    private DirectoryPackager() {
    }

    public static byte[] zip(Path directory) {
        List<Path> files;
        try (Stream<Path> walk = Files.walk(directory)) {
            files = walk.filter(Files::isRegularFile)
                    .filter(path -> !directory.relativize(path).toString().contains("__pycache__"))
                    .sorted(Comparator.comparing(path -> posix(directory.relativize(path))))
                    .toList();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(bytes)) {
            for (Path file : files) {
                ZipEntry entry = new ZipEntry(posix(directory.relativize(file)));
                entry.setLastModifiedTime(FIXED_TIME);
                zip.putNextEntry(entry);
                zip.write(Files.readAllBytes(file));
                zip.closeEntry();
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return bytes.toByteArray();
    }

    private static String posix(Path relative) {
        StringBuilder text = new StringBuilder();
        for (Path part : relative) {
            if (!text.isEmpty()) {
                text.append('/');
            }
            text.append(part);
        }
        return text.toString();
    }
}
