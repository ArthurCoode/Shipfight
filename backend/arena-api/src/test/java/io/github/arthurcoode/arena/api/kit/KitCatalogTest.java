package io.github.arthurcoode.arena.api.kit;

import io.github.arthurcoode.arena.api.ApiTestSupport;
import io.github.arthurcoode.arena.api.ArenaProperties;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class KitCatalogTest extends ApiTestSupport {

    @Autowired
    ArenaProperties properties;

    @Test
    void registraAVersaoDoKitComOHashDosTestesOcultos() {
        String hash = jdbc.queryForObject(
                "SELECT hidden_tests_hash FROM kit_versions WHERE kit_id = 'api-tarefas' AND version = '1.0.0'",
                String.class);
        assertThat(hash).isEqualTo("b9a7094f0f9f329b3eb398da3d9fc33a253f719dbf8a84fb84ca2db0b611bb9d");
        assertThat(jdbc.queryForObject("SELECT config_json->>'title' FROM kit_versions WHERE kit_id = 'api-tarefas'",
                String.class)).isEqualTo("API de Tarefas");
    }

    @Test
    void recusaSubirSeOsTestesMudaramSemMudarAVersao() {
        String original = jdbc.queryForObject(
                "SELECT hidden_tests_hash FROM kit_versions WHERE kit_id = 'api-tarefas' AND version = '1.0.0'",
                String.class);
        jdbc.update("UPDATE kit_versions SET hidden_tests_hash = ? WHERE kit_id = 'api-tarefas'", "f".repeat(64));
        try {
            assertThatThrownBy(() -> new KitCatalog(properties, jdbc).afterPropertiesSet())
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("mudou os testes ocultos sem mudar a versão");
        } finally {
            jdbc.update("UPDATE kit_versions SET hidden_tests_hash = ? WHERE kit_id = 'api-tarefas'", original);
        }
    }
}
