package io.github.arthurcoode.arena.worker;

/**
 * Avalia um job. A implementação real ({@link SandboxJobExecutor}) roda no sandbox; os testes
 * da fila usam uma implementação falsa, porque o que se testa ali é a FILA, não a avaliação.
 */
public interface JobExecutor {

    JobQueue.StoredResult execute(JobQueue.JobInput input) throws Exception;

    /** Erro que não melhora tentando de novo (kit divergente, zip inválido): o job vira FAILED. */
    class PermanentFailure extends Exception {
        public PermanentFailure(String message) {
            super(message);
        }
    }
}
