package io.github.arthurcoode.arena.core.kit;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.stream.Stream;

/**
 * Hash SHA-256 estável de uma pasta: para cada arquivo, em ordem de caminho relativo,
 * {@code <tamanho do caminho>:<caminho><tamanho do conteúdo>:<conteúdo>}.
 *
 * <p>O prefixo de tamanho evita ambiguidade (dois conjuntos de arquivos diferentes não podem
 * gerar a mesma sequência de bytes). O algoritmo é idêntico ao {@code tree_sha256} do
 * avaliador Python, e um teste garante isso.
 */
public final class TreeHash {

    private TreeHash() {
    }

    public static String sha256(Path root) {
        if (!Files.isDirectory(root)) {
            throw new KitException("pasta não encontrada: " + root);
        }
        List<Path> files;
        try (Stream<Path> walk = Files.walk(root)) {
            files = walk.filter(Files::isRegularFile)
                    .filter(path -> !isInPycache(root.relativize(path)))
                    .sorted(Comparator.comparing(path -> posix(root.relativize(path))))
                    .toList();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }

        MessageDigest digest = newDigest();
        for (Path file : files) {
            byte[] relative = posix(root.relativize(file)).getBytes(StandardCharsets.UTF_8);
            byte[] content;
            try {
                content = Files.readAllBytes(file);
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
            digest.update((relative.length + ":").getBytes(StandardCharsets.US_ASCII));
            digest.update(relative);
            digest.update((content.length + ":").getBytes(StandardCharsets.US_ASCII));
            digest.update(content);
        }
        return HexFormat.of().formatHex(digest.digest());
    }

    public static String sha256(byte[] data) {
        return HexFormat.of().formatHex(newDigest().digest(data));
    }

    private static MessageDigest newDigest() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 indisponível", e);
        }
    }

    private static boolean isInPycache(Path relative) {
        for (Path part : relative) {
            if (part.toString().equals("__pycache__")) {
                return true;
            }
        }
        return false;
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
