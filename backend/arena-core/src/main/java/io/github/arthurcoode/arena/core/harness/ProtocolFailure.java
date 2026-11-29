package io.github.arthurcoode.arena.core.harness;

/** O programa quebrou o protocolo (não respondeu, morreu, respondeu lixo). */
public final class ProtocolFailure extends Exception {

    private final CaseStatus status;
    private final String detail;

    public ProtocolFailure(CaseStatus status, String detail) {
        super(detail, null, false, false); // sem stack trace: é fluxo esperado, não bug
        this.status = status;
        this.detail = detail;
    }

    public CaseStatus status() {
        return status;
    }

    public String detail() {
        return detail;
    }
}
