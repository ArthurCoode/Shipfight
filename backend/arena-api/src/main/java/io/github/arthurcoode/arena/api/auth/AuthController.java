package io.github.arthurcoode.arena.api.auth;

import io.github.arthurcoode.arena.api.error.ApiException;
import io.github.arthurcoode.arena.api.security.AuditLog;
import io.github.arthurcoode.arena.api.security.ClientIp;
import io.github.arthurcoode.arena.api.security.LoginGuard;
import org.springframework.dao.DataIntegrityViolationException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.Locale;
import java.nio.charset.StandardCharsets;
import java.util.Map;

/** Seção 14.1: cadastro, login, logout (no SecurityConfig) e usuário atual. */
@RestController
@RequestMapping("/api")
public class AuthController {

    private final UserRepository users;
    private final PasswordEncoder passwordEncoder;
    private final AuthenticationManager authenticationManager;
    private final SecurityContextRepository securityContextRepository;
    private final LoginGuard guard;
    private final AccountService accounts;
    private final org.springframework.jdbc.core.JdbcTemplate jdbc;
    private final boolean inviteOnly;

    public AuthController(UserRepository users, PasswordEncoder passwordEncoder,
                          AuthenticationManager authenticationManager,
                          SecurityContextRepository securityContextRepository, LoginGuard guard,
                          AccountService accounts, org.springframework.jdbc.core.JdbcTemplate jdbc,
                          @org.springframework.beans.factory.annotation.Value("${arena.registration.invite-only:false}") boolean inviteOnly) {
        this.accounts = accounts;
        this.jdbc = jdbc;
        this.inviteOnly = inviteOnly;
        this.guard = guard;
        this.users = users;
        this.passwordEncoder = passwordEncoder;
        this.authenticationManager = authenticationManager;
        this.securityContextRepository = securityContextRepository;
    }

    public record RegisterRequest(
            @NotBlank @Email @Size(max = 255) String email,
            @NotBlank @Size(max = 60) String displayName,
            @NotBlank @Size(min = 8, max = 72) String password,
            String inviteCode) { // BCrypt usa no máximo 72 bytes
    }

    public record LoginRequest(@NotBlank String email, @NotBlank String password) {
    }

    public record UserView(Long id, String email, String displayName) {
        static UserView of(ArenaUser user) {
            return new UserView(user.id(), user.email(), user.displayName());
        }
    }

    @PostMapping("/auth/register")
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    public UserView register(@Valid @RequestBody RegisterRequest request, HttpServletRequest httpRequest) {
        // O @Size conta caracteres e o BCrypt, bytes: "é" ocupa dois.
        if (request.password().getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_FAILED", "password: no máximo 72 bytes");
        }
        String ip = ClientIp.of(httpRequest);
        guard.beforeRegister(ip);
        String email = request.email().strip().toLowerCase(Locale.ROOT);
        if (users.existsByEmailIgnoreCase(email)) {
            throw ApiException.conflict("EMAIL_TAKEN", "já existe uma conta com este e-mail");
        }
        UserEntity user;
        try {
            user = users.saveAndFlush(new UserEntity(email, request.displayName().strip(),
                    passwordEncoder.encode(request.password())));
        } catch (DataIntegrityViolationException e) { // dois cadastros simultâneos do mesmo e-mail
            throw ApiException.conflict("EMAIL_TAKEN", "já existe uma conta com este e-mail");
        }
        if (inviteOnly) {
            accounts.claimInvite(request.inviteCode(), user.getId()); // erro aqui desfaz o cadastro
        }
        AuditLog.record("register", user.getId(), ip, "");
        return UserView.of(ArenaUser.from(user));
    }

    /**
     * Login por JSON. O Spring Security 6 não grava a sessão sozinho quando a autenticação é feita
     * num controller: por isso o {@code saveContext} explícito. O {@code changeSessionId} evita
     * fixação de sessão (alguém plantar um id de sessão antes do login).
     */
    @PostMapping("/auth/login")
    public UserView login(@Valid @RequestBody LoginRequest request, HttpServletRequest httpRequest,
                          HttpServletResponse httpResponse) {
        String ip = ClientIp.of(httpRequest);
        guard.beforeLogin(request.email(), ip);
        Authentication authentication;
        try {
            authentication = authenticationManager.authenticate(UsernamePasswordAuthenticationToken.unauthenticated(
                    request.email().strip(), request.password()));
        } catch (AuthenticationException e) {
            AuditLog.record("login_failed", null, ip, "");
            // Mesma mensagem para e-mail inexistente e senha errada: não revela quais e-mails existem.
            throw new ApiException(HttpStatus.UNAUTHORIZED, "INVALID_CREDENTIALS", "e-mail ou senha inválidos");
        }
        guard.loginSucceeded(request.email(), ip);
        if (httpRequest.getSession(false) != null) {
            httpRequest.changeSessionId();
        }
        ArenaUser user = ((ArenaUser) authentication.getPrincipal()).withoutPassword();
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(user, null, user.getAuthorities()));
        SecurityContextHolder.setContext(context);
        securityContextRepository.saveContext(context, httpRequest, httpResponse);
        httpRequest.getSession().setAttribute(SessionVersionFilter.ATTRIBUTE,
                jdbc.queryForObject("SELECT session_version FROM users WHERE id = ?", Integer.class, user.id()));
        AuditLog.record("login", user.id(), ip, "");
        return UserView.of(user);
    }

    /** O front chama antes do primeiro POST para receber o cookie XSRF-TOKEN. */
    @GetMapping("/auth/csrf")
    public Map<String, String> csrf(CsrfToken token) {
        return Map.of("headerName", token.getHeaderName(), "token", token.getToken());
    }

    @GetMapping("/me")
    public UserView me(@AuthenticationPrincipal ArenaUser user) {
        return UserView.of(user);
    }
}
