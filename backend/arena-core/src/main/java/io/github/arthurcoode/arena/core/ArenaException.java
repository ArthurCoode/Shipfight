package io.github.arthurcoode.arena.core;

/**
 * Erro de uso ou de configuração da plataforma (kit inválido, arquivo ausente etc.).
 *
 * <p>É unchecked de propósito: quem chama normalmente não tem como se recuperar, só
 * mostrar a mensagem. Erros do <em>programa do jogador</em> não usam esta exceção:
 * eles viram um status de caso (TIMEOUT, CRASHED...), porque fazem parte do jogo.
 */
public class ArenaException extends RuntimeException {

    public ArenaException(String message) {
        super(message);
    }

    public ArenaException(String message, Throwable cause) {
        super(message, cause);
    }
}
