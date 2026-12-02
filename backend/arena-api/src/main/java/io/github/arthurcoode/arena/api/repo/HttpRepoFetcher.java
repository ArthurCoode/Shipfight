package io.github.arthurcoode.arena.api.repo;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Arrays;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Busca o código no GitHub ou no GitLab em dois passos: descobre o commit atual do ramo e baixa
 * o zip DAQUELE commit. Assim o que é avaliado é exatamente o commit registrado.
 *
 * <p>Os endereços são montados aqui, sobre hosts fixos, com o caminho já validado pelo
 * {@link RepoRef}. Redirecionamentos não são seguidos: do redirecionamento do GitHub só se lê o
 * hash do commit, conferido por expressão regular.
 */
@Component
public class HttpRepoFetcher implements RepoFetcher {

    /** O zip do repositório inteiro pode ter README, imagens etc.; o que vai para o sandbox é filtrado depois. */
    static final int MAX_ARCHIVE_BYTES = 5 * 1024 * 1024;

    private static final Pattern SHA = Pattern.compile("[0-9a-f]{40}");
    private static final Pattern GITHUB_REDIRECT = Pattern.compile("^https://codeload\\.github\\.com/[^/]+/[^/]+/zip/([0-9a-f]{40})$");

    private final HttpClient http = HttpClient.newBuilder()
            .followRedirects(HttpClient.Redirect.NEVER)
            .connectTimeout(Duration.ofSeconds(5))
            .build();
    private final ObjectMapper json = new ObjectMapper();

    @Override
    public Archive fetch(RepoRef ref) {
        try {
            return switch (ref.host()) {
                case GITHUB -> github(ref);
                case GITLAB -> gitlab(ref);
            };
        } catch (IOException e) {
            throw unavailable(ref);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw unavailable(ref);
        }
    }

    private Archive github(RepoRef ref) throws IOException, InterruptedException {
        String target = ref.ref() == null ? "HEAD" : encodePath(ref.ref());
        HttpResponse<Void> head = http.send(request("https://github.com/" + ref.path() + "/archive/" + target + ".zip"),
                HttpResponse.BodyHandlers.discarding());
        if (head.statusCode() == 404) {
            throw notFound(ref);
        }
        String location = head.headers().firstValue("location").orElse("");
        Matcher matcher = GITHUB_REDIRECT.matcher(location);
        if (head.statusCode() != 302 || !matcher.matches()) {
            throw unavailable(ref);
        }
        String commit = matcher.group(1);
        return new Archive(download("https://codeload.github.com/" + ref.path() + "/zip/" + commit, ref), commit);
    }

    private Archive gitlab(RepoRef ref) throws IOException, InterruptedException {
        String project = URLEncoder.encode(ref.path(), StandardCharsets.UTF_8);
        String target = URLEncoder.encode(ref.ref() == null ? "HEAD" : ref.ref(), StandardCharsets.UTF_8);
        HttpResponse<String> response = http.send(
                request("https://gitlab.com/api/v4/projects/" + project + "/repository/commits/" + target),
                HttpResponse.BodyHandlers.ofString());
        // Projeto privado responde 404 a quem não está logado: para o jogador, é o mesmo caso.
        if (response.statusCode() == 404 || response.statusCode() == 401 || response.statusCode() == 403) {
            throw notFound(ref);
        }
        if (response.statusCode() != 200 || response.body().length() > 100_000) {
            throw unavailable(ref);
        }
        JsonNode id = json.readTree(response.body()).path("id");
        if (!id.isTextual() || !SHA.matcher(id.asText()).matches()) {
            throw unavailable(ref);
        }
        String commit = id.asText();
        // Pela API documentada: o endereço "/-/archive" da página responde 403 a clientes automáticos.
        return new Archive(download("https://gitlab.com/api/v4/projects/" + project + "/repository/archive.zip?sha=" + commit, ref), commit);
    }

    private byte[] download(String url, RepoRef ref) throws IOException, InterruptedException {
        HttpResponse<InputStream> response = http.send(request(url), HttpResponse.BodyHandlers.ofInputStream());
        try (InputStream body = response.body()) {
            if (response.statusCode() != 200) {
                throw unavailable(ref);
            }
            // Lê no máximo o teto + 1 byte: um repositório enorme não ocupa a memória da API.
            byte[] bytes = body.readNBytes(MAX_ARCHIVE_BYTES + 1);
            if (bytes.length > MAX_ARCHIVE_BYTES) {
                throw new RepoException("REPO_TOO_LARGE", "o repositório passa de 5 MB; deixe nele só o código do desafio");
            }
            return Arrays.copyOf(bytes, bytes.length);
        }
    }

    private static HttpRequest request(String url) {
        return HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofSeconds(15))
                .header("User-Agent", "Shipfight")
                .GET().build();
    }

    private static String encodePath(String ref) {
        StringBuilder out = new StringBuilder();
        for (String part : ref.split("/")) {
            if (!out.isEmpty()) {
                out.append('/');
            }
            out.append(URLEncoder.encode(part, StandardCharsets.UTF_8));
        }
        return out.toString();
    }

    private static RepoException notFound(RepoRef ref) {
        return new RepoException("REPO_NOT_FOUND", "repositório ou ramo não encontrado em " + ref.url()
                + "; confira o link e se ele é público");
    }

    private static RepoException unavailable(RepoRef ref) {
        return new RepoException("REPO_UNAVAILABLE", "não foi possível baixar " + ref.url() + " agora; tente de novo ou envie o .zip");
    }
}
