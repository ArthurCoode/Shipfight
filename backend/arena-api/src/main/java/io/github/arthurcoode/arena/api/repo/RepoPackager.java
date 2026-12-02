package io.github.arthurcoode.arena.api.repo;

import io.github.arthurcoode.arena.core.kit.Language;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Locale;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/**
 * Do zip do repositório ao zip de submissão: tira a pasta que o GitHub e o GitLab põem por fora
 * ({@code nome-commit/}) e fica só com o código da linguagem da partida. README, .gitignore,
 * pastas ocultas, imagens e licença ficam de fora, para o repositório não precisar ser só o
 * código. O resultado ainda passa pelo {@code SubmissionExtractor}, com todas as regras do zip.
 */
public final class RepoPackager {

    /** Teto por arquivo e no total, lidos antes do extrator: um zip-bomba para aqui. */
    static final int MAX_FILE_BYTES = 1024 * 1024;
    static final int MAX_TOTAL_BYTES = 2 * 1024 * 1024;
    static final int MAX_ENTRIES = 5_000;

    public record Packed(byte[] zip, int files, int skipped) {
    }

    private RepoPackager() {
    }

    public static Packed pack(byte[] archive, Language language) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        int files = 0;
        int skipped = 0;
        int entries = 0;
        long total = 0;
        boolean main = false;
        try (ZipInputStream in = new ZipInputStream(new ByteArrayInputStream(archive));
             ZipOutputStream zip = new ZipOutputStream(out)) {
            ZipEntry entry;
            while ((entry = in.getNextEntry()) != null) {
                if (++entries > MAX_ENTRIES) {
                    throw new RepoFetcher.RepoException("REPO_TOO_LARGE", "o repositório tem arquivos demais");
                }
                if (entry.isDirectory()) {
                    continue;
                }
                String name = entry.getName().replace('\\', '/');
                int slash = name.indexOf('/');
                String path = slash < 0 ? "" : name.substring(slash + 1); // sem a pasta "nome-commit/"
                if (path.isEmpty()) {
                    continue;
                }
                if (!kept(path, language)) {
                    skipped++;
                    continue;
                }
                byte[] bytes = in.readNBytes(MAX_FILE_BYTES + 1);
                total += bytes.length;
                if (bytes.length > MAX_FILE_BYTES || total > MAX_TOTAL_BYTES) {
                    throw new RepoFetcher.RepoException("REPO_TOO_LARGE", "o código do repositório passa do tamanho aceito: " + path);
                }
                zip.putNextEntry(new ZipEntry(path));
                zip.write(bytes);
                zip.closeEntry();
                files++;
                main |= path.equals(language.mainFile());
            }
        } catch (IOException e) {
            throw new RepoFetcher.RepoException("REPO_UNAVAILABLE", "o arquivo baixado do repositório veio corrompido");
        }
        if (files == 0) {
            throw new RepoFetcher.RepoException("REPO_NO_CODE", "nenhum arquivo " + String.join(", ", language.extensions().stream().sorted().toList())
                    + " no repositório");
        }
        if (!main) {
            throw new RepoFetcher.RepoException("REPO_MISSING_MAIN", "falta o " + language.mainFile() + " na raiz do repositório");
        }
        return new Packed(out.toByteArray(), files, skipped);
    }

    /** Código da linguagem, fora de pastas e arquivos ocultos (.git, .github, .venv...). */
    static boolean kept(String path, Language language) {
        for (String segment : path.split("/")) {
            if (segment.startsWith(".") || segment.equals("node_modules") || segment.equals("__pycache__")) {
                return false;
            }
        }
        String lower = path.toLowerCase(Locale.ROOT);
        return language.extensions().stream().anyMatch(lower::endsWith);
    }
}
