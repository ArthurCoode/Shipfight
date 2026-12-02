package io.github.arthurcoode.arena.api.repo;

/** Baixa o código de um repositório público, fixado num commit. Interface para os testes. */
public interface RepoFetcher {

    /** O zip do repositório como o GitHub ou o GitLab o entregam, e o commit exato que ele contém. */
    record Archive(byte[] zip, String commit) {
    }

    Archive fetch(RepoRef ref);

    /** Falha com código estável, que a API devolve ao jogador. */
    final class RepoException extends RuntimeException {

        private final String code;

        public RepoException(String code, String message) {
            super(message);
            this.code = code;
        }

        public String code() {
            return code;
        }
    }
}
