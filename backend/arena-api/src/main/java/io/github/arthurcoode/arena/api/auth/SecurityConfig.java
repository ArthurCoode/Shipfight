package io.github.arthurcoode.arena.api.auth;

import io.github.arthurcoode.arena.api.events.MatchEventBus;
import io.github.arthurcoode.arena.api.security.AuditLog;
import io.github.arthurcoode.arena.api.security.ClientIp;
import io.github.arthurcoode.arena.api.security.RateLimitFilter;
import jakarta.servlet.DispatcherType;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.web.authentication.AnonymousAuthenticationFilter;
import org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter;

import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.ProviderManager;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;
import org.springframework.security.web.authentication.logout.HttpStatusReturningLogoutSuccessHandler;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;

/**
 * Sessão com cookie (ADR 0004): o EventSource do navegador não envia headers customizados,
 * então um JWT no header não funcionaria com SSE. O cookie vai sozinho.
 *
 * <ul>
 *   <li>CSRF ligado no modo SPA: cookie {@code XSRF-TOKEN} legível pelo JavaScript, que o
 *       devolve no header {@code X-XSRF-TOKEN}. Sem isso, outro site poderia submeter em nome do
 *       jogador usando o cookie de sessão.</li>
 *   <li>Sem form login nem redirecionamento: não autenticado → 401 em JSON.</li>
 * </ul>
 */
@Configuration
public class SecurityConfig {

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http, Clock clock, MatchEventBus bus,
                                            org.springframework.jdbc.core.JdbcTemplate jdbc,
                                            @Value("${arena.rate-limit.enabled:true}") boolean rateLimit) throws Exception {
        if (rateLimit) {
            // Depois da autenticação (o limite é por usuário) e antes da autorização e do controller.
            http.addFilterAfter(new RateLimitFilter(clock), AnonymousAuthenticationFilter.class);
        }
        http.addFilterAfter(new SessionVersionFilter(jdbc), AnonymousAuthenticationFilter.class);
        http
                // A API só devolve dados: nada dela pode virar página, script ou frame. O CSP do
                // frontend fica no proxy que o serve (deploy/Caddyfile).
                .headers(headers -> headers
                        .contentSecurityPolicy(csp -> csp.policyDirectives("default-src 'none'; frame-ancestors 'none'"))
                        .referrerPolicy(r -> r.policy(ReferrerPolicyHeaderWriter.ReferrerPolicy.NO_REFERRER))
                        .permissionsPolicyHeader(p -> p.policy("camera=(), microphone=(), geolocation=()")))
                .csrf(csrf -> csrf
                        .csrfTokenRepository(CookieCsrfTokenRepository.withHttpOnlyFalse())
                        .csrfTokenRequestHandler(new SpaCsrfTokenRequestHandler()))
                .formLogin(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                .authorizeHttpRequests(auth -> auth
                        // SSE: as escritas assíncronas do SseEmitter passam de novo pelo filtro
                        // (dispatch ASYNC). A requisição original JÁ foi autorizada; sem isto o
                        // Spring Security barraria o próprio fluxo de eventos.
                        .dispatcherTypeMatchers(DispatcherType.ASYNC, DispatcherType.ERROR).permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/auth/register", "/api/auth/login", "/api/auth/password-reset").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/auth/csrf", "/api/auth/config", "/api/kits", "/api/kits/daily", "/api/kits/*/starter.zip").permitAll()
                        // Métricas: sem login para o Prometheus coletar, mas numa porta de gestão
                        // separada (8082), que nunca é publicada. Na porta da API elas não existem.
                        .requestMatchers("/actuator/health", "/actuator/prometheus", "/error").permitAll()
                        .anyRequest().authenticated())
                .exceptionHandling(errors -> errors.authenticationEntryPoint(new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED)))
                .logout(logout -> logout
                        .logoutUrl("/api/auth/logout")
                        // A conexão SSE já autorizada sobreviveria à sessão.
                        .addLogoutHandler((request, response, authentication) -> {
                            if (authentication != null && authentication.getPrincipal() instanceof ArenaUser user) {
                                bus.disconnect(user.id());
                                AuditLog.record("logout", user.id(), ClientIp.of(request), "");
                            }
                        })
                        .logoutSuccessHandler(new HttpStatusReturningLogoutSuccessHandler(HttpStatus.NO_CONTENT)));
        return http.build();
    }

    @Bean
    PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    UserDetailsService userDetailsService(UserRepository users) {
        return email -> users.findByEmailIgnoreCase(email)
                .filter(user -> user.getDeletedAt() == null)
                .map(ArenaUser::from)
                .orElseThrow(() -> new UsernameNotFoundException("usuário não encontrado"));
    }

    @Bean
    AuthenticationManager authenticationManager(UserDetailsService userDetailsService, PasswordEncoder encoder) {
        DaoAuthenticationProvider provider = new DaoAuthenticationProvider(userDetailsService);
        provider.setPasswordEncoder(encoder);
        return new ProviderManager(provider);
    }

    /** Onde o login grava o usuário autenticado: na sessão HTTP. */
    @Bean
    SecurityContextRepository securityContextRepository() {
        return new HttpSessionSecurityContextRepository();
    }
}
