package io.github.arthurcoode.arena.api.security;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Trilha de auditoria (Etapa 7), no logger {@code arena.audit}: quem fez o quê. Só ids, códigos e
 * IP. NUNCA e-mail, senha, código de convite, nome ou texto enviado pelo usuário: além de privado,
 * uma quebra de linha nele forjaria entradas do log.
 */
public final class AuditLog {

    private static final Logger LOG = LoggerFactory.getLogger("arena.audit");

    private AuditLog() {
    }

    public static void record(String event, Object user, String ip, String detail) {
        LOG.info("event={} user={} ip={} {}", event, user == null ? "-" : user, ip, detail);
    }
}
