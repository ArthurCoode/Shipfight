package io.github.arthurcoode.arena.api;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.autoconfigure.actuate.observability.AutoConfigureObservability;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.hamcrest.Matchers.containsString;

/**
 * Critério de aceite da Etapa 5: métricas visíveis em /actuator/prometheus (sem login, para o Prometheus).
 *
 * <p>{@code @AutoConfigureObservability}: em testes, o Spring Boot desliga a exportação de métricas
 * por padrão (o endpoint daria 404). Aqui ela é religada de propósito, só nesta classe.
 */
@AutoConfigureObservability
class MetricsEndpointTest extends ApiTestSupport {

    @Test
    void metricasDaApiNoFormatoDoPrometheus() throws Exception {
        mvc.perform(get("/actuator/prometheus"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("arena_queue_pending")))
                .andExpect(content().string(containsString("arena_rounds_evaluation_timeout_total")));
    }
}
