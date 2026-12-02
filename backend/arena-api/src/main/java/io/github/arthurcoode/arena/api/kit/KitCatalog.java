package io.github.arthurcoode.arena.api.kit;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.yaml.YAMLMapper;
import io.github.arthurcoode.arena.api.ArenaProperties;
import io.github.arthurcoode.arena.api.error.ApiException;
import io.github.arthurcoode.arena.core.kit.Kit;
import io.github.arthurcoode.arena.core.kit.KitLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Stream;

/**
 * Carrega os kits do disco na inicialização e os registra no banco ({@code kits} e
 * {@code kit_versions}).
 *
 * <p><b>Trava de integridade:</b> se já existe a versão X de um kit com OUTRO hash de testes
 * ocultos, a API não sobe. Mudar testes sem mudar a versão quebraria a reprodutibilidade de
 * todas as partidas antigas (seção 7.1: "qualquer mudança em testes = nova versão").
 *
 * <p>A API não executa a validação completa do kit (reference 100% etc.): isso roda código e
 * fica no CLI/CI (`arena validate`).
 */
@Component
public class KitCatalog implements InitializingBean {

    private static final Logger log = LoggerFactory.getLogger(KitCatalog.class);

    private final ArenaProperties properties;
    private final JdbcTemplate jdbc;
    private final ObjectMapper json = new ObjectMapper();
    private final Map<String, LoadedKit> byId = new ConcurrentHashMap<>();
    private final Map<Long, LoadedKit> byVersionId = new ConcurrentHashMap<>();

    /** Um kit carregado do disco e o id da sua versão no banco. */
    public record LoadedKit(Kit kit, long versionId) {
    }

    public KitCatalog(ArenaProperties properties, JdbcTemplate jdbc) {
        this.properties = properties;
        this.jdbc = jdbc;
    }

    /**
     * Roda na criação do bean, ANTES de o servidor aceitar requisições (um ApplicationRunner
     * deixaria uma janela com o catálogo vazio). O Spring Boot garante que o Flyway já migrou:
     * quem depende do JdbcTemplate espera a inicialização do banco.
     */
    @Override
    public void afterPropertiesSet() {
        Path dir = properties.kitsDir().toAbsolutePath().normalize();
        if (!Files.isDirectory(dir)) {
            throw new IllegalStateException("pasta de kits não encontrada: " + dir + " (configure ARENA_KITS_DIR)");
        }
        try (Stream<Path> children = Files.list(dir)) {
            for (Path kitDir : children.filter(path -> Files.isRegularFile(path.resolve("kit.yaml"))).sorted().toList()) {
                register(KitLoader.load(kitDir));
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        log.info("Kits carregados: {}", byId.keySet());
    }

    /** Registra um kit com a API no ar (desafio diário). */
    public LoadedKit add(Kit kit) {
        register(kit);
        return byId.get(kit.id());
    }

    public Optional<LoadedKit> find(String kitId) {
        return Optional.ofNullable(byId.get(kitId));
    }

    private void register(Kit kit) {
        String hash = kit.hiddenTestsHash();
        jdbc.update("INSERT INTO kits (id, title) VALUES (?, ?) ON CONFLICT (id) DO UPDATE SET title = EXCLUDED.title",
                kit.id(), kit.title());

        List<Map<String, Object>> existing = jdbc.queryForList(
                "SELECT id, hidden_tests_hash FROM kit_versions WHERE kit_id = ? AND version = ?",
                kit.id(), kit.version());
        long versionId;
        if (existing.isEmpty()) {
            versionId = jdbc.queryForObject("""
                    INSERT INTO kit_versions (kit_id, version, hidden_tests_hash, runtime_image, config_json)
                    VALUES (?, ?, ?, ?, ?::jsonb) RETURNING id
                    """, Long.class, kit.id(), kit.version(), hash, kit.runtimeImage(), configJson(kit));
        } else {
            String storedHash = ((String) existing.getFirst().get("hidden_tests_hash")).strip();
            if (!storedHash.equals(hash)) {
                throw new IllegalStateException("o kit " + kit.id() + " " + kit.version()
                        + " mudou os testes ocultos sem mudar a versão (hash no banco " + storedHash
                        + ", no disco " + hash + "). Publique como uma versão nova.");
            }
            versionId = ((Number) existing.getFirst().get("id")).longValue();
        }
        // Só a versão em disco aceita partidas novas; as antigas continuam valendo para as partidas delas.
        jdbc.update("UPDATE kit_versions SET active = (id = ?) WHERE kit_id = ?", versionId, kit.id());

        LoadedKit loaded = new LoadedKit(kit, versionId);
        byId.put(kit.id(), loaded);
        byVersionId.put(versionId, loaded);
    }

    /** O {@code kit.yaml} convertido para JSON (coluna config_json). */
    private String configJson(Kit kit) {
        try {
            return json.writeValueAsString(new YAMLMapper().readTree(kit.root().resolve("kit.yaml").toFile()));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    public List<LoadedKit> all() {
        return byId.values().stream().sorted((a, b) -> a.kit().id().compareTo(b.kit().id())).toList();
    }

    public LoadedKit active(String kitId) {
        return Optional.ofNullable(byId.get(kitId))
                .orElseThrow(() -> ApiException.notFound("KIT_NOT_FOUND", "kit não encontrado: " + kitId));
    }

    /**
     * O kit de uma partida pela versão gravada nela. Se a versão não está mais em disco, a partida
     * não pode continuar: avaliar com outros testes quebraria a reprodutibilidade.
     */
    public LoadedKit byVersionId(long versionId) {
        LoadedKit kit = byVersionId.get(versionId);
        if (kit == null) {
            throw ApiException.conflict("KIT_VERSION_UNAVAILABLE", "a versão do kit desta partida não está mais disponível");
        }
        return kit;
    }
}
