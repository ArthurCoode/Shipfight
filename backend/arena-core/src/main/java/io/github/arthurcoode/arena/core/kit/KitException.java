package io.github.arthurcoode.arena.core.kit;

import io.github.arthurcoode.arena.core.ArenaException;

/** Kit malformado: kit.yaml inválido, arquivo ausente, caso de teste mal escrito. */
public class KitException extends ArenaException {

    public KitException(String message) {
        super(message);
    }

    public KitException(String message, Throwable cause) {
        super(message, cause);
    }
}
