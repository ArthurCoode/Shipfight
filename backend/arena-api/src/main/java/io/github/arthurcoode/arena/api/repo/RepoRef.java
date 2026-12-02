package io.github.arthurcoode.arena.api.repo;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Um repositório público no GitHub ou no GitLab (ADR 0032), lido do link que o jogador cola.
 *
 * <p>Daqui sai só o caminho (dono/nome) e o ramo, validados por expressão regular. O servidor
 * nunca acessa o endereço digitado: monta os endereços a partir destes dois campos, sempre nos
 * mesmos hosts fixos. Isso é o que impede o envio de virar um proxy para a rede interna (SSRF).
 */
public record RepoRef(Host host, String path, String ref) {

    public enum Host {
        GITHUB("github.com"), GITLAB("gitlab.com");

        private final String domain;

        Host(String domain) {
            this.domain = domain;
        }

        public String domain() {
            return domain;
        }
    }

    private static final Pattern SEGMENT = Pattern.compile("[A-Za-z0-9_.-]{1,100}");
    private static final Pattern REF = Pattern.compile("[A-Za-z0-9_./-]{1,100}");

    public RepoRef {
        if (ref != null && (!REF.matcher(ref).matches() || ref.contains("..") || ref.startsWith("/")
                || ref.startsWith("-") || ref.endsWith("/"))) {
            throw new IllegalArgumentException("ramo inválido");
        }
    }

    /** O link canônico, para gravar e mostrar. */
    public String url() {
        return "https://" + host.domain() + "/" + path;
    }

    /** O último segmento: o nome do repositório. */
    public String name() {
        return path.substring(path.lastIndexOf('/') + 1);
    }

    /**
     * Aceita {@code https://github.com/dono/nome}, com ou sem {@code .git}, barra final,
     * {@code /tree/ramo} ou o esquema; e o equivalente no GitLab, com subgrupos e {@code /-/tree/ramo}.
     *
     * @throws IllegalArgumentException com uma mensagem para o jogador
     */
    public static RepoRef parse(String input) {
        if (input == null || input.isBlank() || input.length() > 300) {
            throw new IllegalArgumentException("cole o link do repositório");
        }
        String text = input.strip();
        if (!text.contains("://")) {
            text = "https://" + text;
        }
        URI uri;
        try {
            uri = new URI(text);
        } catch (URISyntaxException e) {
            throw new IllegalArgumentException("link inválido");
        }
        if (!"https".equalsIgnoreCase(uri.getScheme()) || uri.getRawUserInfo() != null || uri.getPort() != -1
                || uri.getHost() == null || uri.getRawPath() == null) {
            throw new IllegalArgumentException("use o link https do repositório");
        }
        String domain = uri.getHost().toLowerCase(Locale.ROOT);
        Host host = switch (domain) {
            case "github.com", "www.github.com" -> Host.GITHUB;
            case "gitlab.com", "www.gitlab.com" -> Host.GITLAB;
            default -> throw new IllegalArgumentException("só repositórios públicos do GitHub ou do GitLab");
        };
        String path = uri.getPath().replaceAll("/+$", "");
        List<String> parts = List.of(path.replaceFirst("^/", "").split("/"));

        String ref = null;
        List<String> repo = parts;
        if (host == Host.GITHUB) {
            int tree = parts.indexOf("tree");
            if (tree == 2 && parts.size() > 3) {
                ref = String.join("/", parts.subList(3, parts.size()));
                repo = parts.subList(0, 2);
            }
            if (repo.size() != 2) {
                throw new IllegalArgumentException("o link precisa ser github.com/dono/repositório");
            }
        } else {
            int dash = parts.indexOf("-");
            if (dash >= 0) {
                if (dash + 2 < parts.size() && parts.get(dash + 1).equals("tree")) {
                    ref = String.join("/", parts.subList(dash + 2, parts.size()));
                }
                repo = parts.subList(0, dash);
            }
            if (repo.size() < 2 || repo.size() > 6) {
                throw new IllegalArgumentException("o link precisa ser gitlab.com/grupo/repositório");
            }
        }
        List<String> cleaned = new java.util.ArrayList<>(repo);
        int last = cleaned.size() - 1;
        if (cleaned.get(last).endsWith(".git")) {
            cleaned.set(last, cleaned.get(last).substring(0, cleaned.get(last).length() - 4));
        }
        for (String segment : cleaned) {
            if (!SEGMENT.matcher(segment).matches() || segment.equals(".") || segment.equals("..")) {
                throw new IllegalArgumentException("link inválido");
            }
        }
        try {
            return new RepoRef(host, String.join("/", cleaned), ref);
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("nome de ramo inválido no link");
        }
    }
}
