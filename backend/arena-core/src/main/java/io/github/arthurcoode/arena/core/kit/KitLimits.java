package io.github.arthurcoode.arena.core.kit;

import java.math.BigDecimal;
import java.util.List;

/** Bloco {@code limits} do kit.yaml (seção 7.1). */
public record KitLimits(
        int totalTimeoutMs,
        int caseTimeoutMs,
        int memoryMb,
        BigDecimal cpus,
        int pids,
        int maxOutputBytes,
        int maxSubmissionBytes,
        int maxFiles,
        List<String> allowedExtensions) {

    public KitLimits {
        allowedExtensions = List.copyOf(allowedExtensions);
    }
}
