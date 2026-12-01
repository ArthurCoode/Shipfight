package io.github.arthurcoode.arena.api.security;

import jakarta.servlet.http.HttpServletRequest;

import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.HexFormat;

/**
 * O IP do cliente como chave de limite. Vem de {@code getRemoteAddr()}, nunca do header
 * X-Forwarded-For lido aqui: qualquer um poderia inventá-lo. Atrás do proxy, quem o interpreta é o
 * Tomcat, e só vindo de um proxy confiável (ARENA_FORWARD_HEADERS=native).
 */
public final class ClientIp {

    private ClientIp() {
    }

    public static String of(HttpServletRequest request) {
        return key(request.getRemoteAddr());
    }

    /** IPv6 vira o /64: um único cliente costuma ter o /64 inteiro para trocar de endereço. */
    static String key(String address) {
        if (address == null || address.indexOf(':') < 0) {
            return String.valueOf(address);
        }
        try {
            InetAddress parsed = InetAddress.getByName(address); // literal: não consulta DNS
            return parsed instanceof Inet6Address
                    ? HexFormat.of().formatHex(parsed.getAddress(), 0, 8) + "/64"
                    : parsed.getHostAddress(); // IPv4 mapeado em IPv6
        } catch (UnknownHostException e) {
            return "invalido";
        }
    }
}
