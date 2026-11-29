package io.github.arthurcoode.arena.api.auth;

import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

import java.io.Serializable;
import java.util.Collection;
import java.util.List;

/**
 * O usuário logado, guardado na sessão. Carrega o {@code id} para que os serviços filtrem tudo
 * por dono ("um jogador só acessa o que é dele", seção 11.5) sem consultar o banco de novo.
 */
public record ArenaUser(Long id, String email, String displayName, String passwordHash)
        implements UserDetails, Serializable {

    static ArenaUser from(UserEntity user) {
        return new ArenaUser(user.getId(), user.getEmail(), user.getDisplayName(), user.getPasswordHash());
    }

    /** Cópia para guardar na sessão: o hash só é necessário durante o login. */
    public ArenaUser withoutPassword() {
        return new ArenaUser(id, email, displayName, null);
    }

    @Override
    public Collection<? extends GrantedAuthority> getAuthorities() {
        return List.of(new SimpleGrantedAuthority("ROLE_PLAYER"));
    }

    @Override
    public String getPassword() {
        return passwordHash;
    }

    @Override
    public String getUsername() {
        return email;
    }

    /** O hash não aparece em logs nem em toString. */
    @Override
    public String toString() {
        return "ArenaUser[id=" + id + ", email=" + email + "]";
    }
}
