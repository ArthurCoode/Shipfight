package io.github.arthurcoode.arena.sandbox;

import io.github.arthurcoode.arena.core.ArenaException;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Trava de segurança da seção 11.3: sem gVisor, recusa, a menos que a flag de dev esteja ligada. */
class SandboxRuntimeTest {

    @Test
    void comGvisorUsaGvisorMesmoComAFlagLigada() {
        assertThat(SandboxRuntime.resolve(true, Map.of())).isEqualTo(SandboxRuntime.GVISOR);
        assertThat(SandboxRuntime.resolve(true, Map.of(SandboxRuntime.INSECURE_FLAG, "true")))
                .isEqualTo(SandboxRuntime.GVISOR);
    }

    @Test
    void semGvisorESemFlagRecusa() {
        assertThatThrownBy(() -> SandboxRuntime.resolve(false, Map.of()))
                .isInstanceOf(ArenaException.class)
                .hasMessageContaining("se recusa")
                .hasMessageContaining(SandboxRuntime.INSECURE_FLAG);
    }

    @Test
    void flagPrecisaSerExatamenteTrue() {
        for (String value : new String[] {"1", "yes", "", "false"}) {
            assertThatThrownBy(() -> SandboxRuntime.resolve(false, Map.of(SandboxRuntime.INSECURE_FLAG, value)))
                    .isInstanceOf(ArenaException.class);
        }
    }

    @Test
    void semGvisorComFlagUsaRuncInseguro() {
        SandboxRuntime runtime = SandboxRuntime.resolve(false, Map.of(SandboxRuntime.INSECURE_FLAG, "TRUE"));
        assertThat(runtime).isEqualTo(SandboxRuntime.INSECURE_RUNC);
        assertThat(runtime.insecure()).isTrue();
        assertThat(runtime.dockerRuntime()).isNull();
    }
}
