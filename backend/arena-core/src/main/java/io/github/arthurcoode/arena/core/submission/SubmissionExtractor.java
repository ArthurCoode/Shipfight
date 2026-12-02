package io.github.arthurcoode.arena.core.submission;

import io.github.arthurcoode.arena.core.kit.KitLimits;
import io.github.arthurcoode.arena.core.kit.Language;
import io.github.arthurcoode.arena.core.kit.TreeHash;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Valida e extrai o zip de uma submissão (seção 11.3 + ADR 0018), com as mesmas regras e os
 * mesmos códigos de recusa do avaliador Python. Nada é executado: isto roda antes do runner.
 *
 * <p>Ordem das checagens:
 * <ol>
 *   <li>tamanho do zip ({@code max_submission_bytes});</li>
 *   <li>cada entrada: sem '\', sem symlink, sem caminho absoluto, sem '..', sem repetição;</li>
 *   <li>main.py na raiz ou numa única pasta raiz (o prefixo é removido);</li>
 *   <li>quantidade de arquivos e extensões permitidas;</li>
 *   <li>extração com limite de 1 MB descompactado (zip bomb).</li>
 * </ol>
 */
public final class SubmissionExtractor {

    public static final int MAX_UNCOMPRESSED_BYTES = 1024 * 1024;

    /** @param files caminhos relativos extraídos, em ordem */
    public record Extracted(Path directory, String sha256, List<String> files) {
    }

    private record Item(ZipArchive.Entry entry, List<String> parts) {
    }

    /** Kit só de Python: as extensões são as do kit.yaml. */
    public Extracted extract(byte[] zip, KitLimits limits, Path destination) {
        return extract(zip, limits, Language.PYTHON, destination);
    }

    public Extracted extract(byte[] zip, KitLimits limits, Language language, Path destination) {
        if (zip.length > limits.maxSubmissionBytes()) {
            throw new SubmissionRejectedException("TOO_LARGE",
                    "zip com " + zip.length + " bytes; limite " + limits.maxSubmissionBytes());
        }
        String sha256 = TreeHash.sha256(zip);
        ZipArchive archive = ZipArchive.read(zip);

        List<Item> items = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (ZipArchive.Entry entry : archive.entries()) {
            String name = entry.name();
            if (name.contains("\\")) {
                throw new SubmissionRejectedException("INVALID_PATH", "caminho com '\\': " + name);
            }
            if (entry.isDirectory()) {
                continue;
            }
            if (entry.isSymlink()) {
                throw new SubmissionRejectedException("SYMLINK", "links simbólicos não são permitidos: " + name);
            }
            List<String> parts = posixParts(name);
            if (name.startsWith("/") || parts.contains("..") || (!parts.isEmpty() && parts.getFirst().contains(":"))) {
                throw new SubmissionRejectedException("INVALID_PATH", "caminho não permitido: " + name);
            }
            if (!seen.add(name)) {
                throw new SubmissionRejectedException("DUPLICATE_ENTRY", "entrada repetida: " + name);
            }
            items.add(new Item(entry, parts));
        }
        if (items.isEmpty()) {
            throw new SubmissionRejectedException("EMPTY", "o zip está vazio");
        }
        items = normalizeRoot(items, language.mainFile());

        if (items.size() > limits.maxFiles()) {
            throw new SubmissionRejectedException("TOO_MANY_FILES",
                    items.size() + " arquivos; limite " + limits.maxFiles());
        }
        Set<String> allowed = new HashSet<>();
        limits.allowedExtensions().forEach(ext -> allowed.add(ext.toLowerCase(Locale.ROOT)));
        allowed.addAll(language.extensions());
        for (Item item : items) {
            if (!allowed.contains(suffix(item.parts().getLast()).toLowerCase(Locale.ROOT))) {
                String hint = item.parts().contains("__pycache__")
                        ? " (apague a pasta __pycache__ antes de compactar)" : "";
                throw new SubmissionRejectedException("EXTENSION_NOT_ALLOWED", String.join("/", item.parts()) + hint);
            }
        }

        Path root = destination.toAbsolutePath().normalize();
        List<String> files = new ArrayList<>();
        int total = 0;
        try {
            Files.createDirectories(root);
            for (Item item : items) {
                byte[] content = archive.read(item.entry(), MAX_UNCOMPRESSED_BYTES - total);
                total += content.length;
                if (total > MAX_UNCOMPRESSED_BYTES) {
                    throw new SubmissionRejectedException("UNCOMPRESSED_TOO_LARGE",
                            "mais de " + MAX_UNCOMPRESSED_BYTES + " bytes descompactados");
                }
                Path target = root.resolve(String.join("/", item.parts())).normalize();
                if (!target.startsWith(root)) { // defesa em profundidade: o filtro de '..' já barrou
                    throw new SubmissionRejectedException("INVALID_PATH", "caminho fora da pasta: " + item.entry().name());
                }
                Files.createDirectories(target.getParent());
                Files.write(target, content);
                files.add(String.join("/", item.parts()));
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return new Extracted(root, sha256, List.copyOf(files));
    }

    /** main.py na raiz, OU todas as entradas dentro de uma única pasta que contém main.py. */
    private static List<Item> normalizeRoot(List<Item> items, String main) {
        if (items.stream().anyMatch(item -> item.parts().equals(List.of(main)))) {
            return items;
        }
        Set<String> tops = new HashSet<>();
        items.forEach(item -> tops.add(item.parts().getFirst()));
        boolean nested = items.stream().allMatch(item -> item.parts().size() > 1);
        boolean hasMain = items.stream().anyMatch(item -> item.parts().size() == 2 && item.parts().get(1).equals(main));
        if (tops.size() == 1 && nested && hasMain) {
            return items.stream()
                    .map(item -> new Item(item.entry(), item.parts().subList(1, item.parts().size())))
                    .toList();
        }
        throw new SubmissionRejectedException("MISSING_MAIN",
                main + " precisa estar na raiz do zip (ou numa única pasta raiz)");
    }

    /** Partes do caminho como o PurePosixPath do Python: ignora '' e '.'. */
    private static List<String> posixParts(String name) {
        List<String> parts = new ArrayList<>();
        for (String part : name.split("/")) {
            if (!part.isEmpty() && !part.equals(".")) {
                parts.add(part);
            }
        }
        return parts;
    }

    /** Extensão como o {@code PurePosixPath.suffix} do Python: ".py"; arquivos ".x" não têm extensão. */
    private static String suffix(String fileName) {
        int dot = fileName.lastIndexOf('.');
        return dot <= 0 || dot == fileName.length() - 1 ? "" : fileName.substring(dot);
    }
}
