package lk.argus.api.auth;

import static org.springframework.http.HttpMethod.DELETE;
import static org.springframework.http.HttpMethod.GET;
import static org.springframework.http.HttpMethod.PATCH;
import static org.springframework.http.HttpMethod.POST;
import static org.springframework.http.HttpMethod.PUT;

import java.nio.charset.StandardCharsets;
import lk.argus.api.audit.AuditLog;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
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
import org.springframework.security.access.hierarchicalroles.RoleHierarchy;
import org.springframework.security.access.hierarchicalroles.RoleHierarchyImpl;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.web.authentication.logout.HttpStatusReturningLogoutSuccessHandler;
import org.springframework.security.web.context.SecurityContextHolderFilter;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.web.csrf.CsrfTokenRequestAttributeHandler;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;

/**
 * Who may do what. People sign in with a username and password and get a session cookie; machine clients send an
 * API key that can only post transactions. Every /api path is closed unless a rule below opens it.
 */
@Configuration
public class SecurityConfig {

    private static final Logger log = LoggerFactory.getLogger(SecurityConfig.class);

    @Bean
    PasswordEncoder passwordEncoder() { return new BCryptPasswordEncoder(); }

    @Bean
    RoleHierarchy roleHierarchy() {
        return RoleHierarchyImpl.fromHierarchy("""
                ROLE_ADMIN > ROLE_MANAGER
                ROLE_MANAGER > ROLE_ANALYST
                ROLE_ANALYST > ROLE_VIEWER""");
    }

    @Bean
    UserDetailsService userDetailsService(UserRepository users) {
        return username -> users.findPrincipal(username).orElseThrow(() -> new UsernameNotFoundException("unknown user"));
    }

    @Bean
    AuthenticationManager authenticationManager(UserDetailsService uds, PasswordEncoder encoder) {
        DaoAuthenticationProvider provider = new DaoAuthenticationProvider(uds);
        provider.setPasswordEncoder(encoder);
        return new ProviderManager(provider);
    }

    @Bean
    SecurityFilterChain filterChain(HttpSecurity http, UserRepository users, SecurityProperties props, AuditLog events) throws Exception {
        String ingestKey = props.ingestKey();
        if (ingestKey == null || ingestKey.isBlank()) {
            ingestKey = UserService.newIngestKey();
            log.warn("No ARGUS_INGEST_KEY set. This run's ingest key (for the simulator) is: {}", ingestKey);
        }
        var matchers = PathPatternRequestMatcher.withDefaults();
        CsrfTokenRequestAttributeHandler csrfHandler = new CsrfTokenRequestAttributeHandler();
        csrfHandler.setCsrfRequestAttributeName(null); // resolve the token on every request so the cookie is always set

        http
            .csrf(c -> c.csrfTokenRepository(CookieCsrfTokenRepository.withHttpOnlyFalse()).csrfTokenRequestHandler(csrfHandler)
                    // signing in has no session to protect yet; the ingest endpoint only accepts the API key, never a cookie
                    .ignoringRequestMatchers(matchers.matcher(POST, "/api/auth/login"), matchers.matcher(POST, "/api/transactions")))
            .httpBasic(AbstractHttpConfigurer::disable)
            .formLogin(AbstractHttpConfigurer::disable)
            .headers(h -> h.contentSecurityPolicy(csp -> csp.policyDirectives(
                    "default-src 'self'; img-src 'self' data:; style-src 'self' 'unsafe-inline'; frame-ancestors 'none'")))
            .logout(l -> l.logoutUrl("/api/auth/logout")
                    .logoutSuccessHandler((req, res, auth) -> {
                        if (auth != null) events.record(auth.getName(), "LOGOUT", "USER", auth.getName(), null);
                        new HttpStatusReturningLogoutSuccessHandler(HttpStatus.NO_CONTENT).onLogoutSuccess(req, res, auth);
                    }).deleteCookies("JSESSIONID"))
            .exceptionHandling(e -> e
                    .authenticationEntryPoint((req, res, ex) -> json(res, 401, "Sign in required"))
                    .accessDeniedHandler((req, res, ex) -> json(res, 403, "Your role does not allow this action")))
            .authorizeHttpRequests(a -> a
                    .requestMatchers(GET, "/actuator/health", "/actuator/health/**").permitAll()
                    .requestMatchers(POST, "/api/auth/login").permitAll()
                    .requestMatchers("/api/auth/**").authenticated()
                    .requestMatchers(POST, "/api/transactions").hasRole("INGEST")
                    .requestMatchers("/api/users", "/api/users/**").hasRole("ADMIN")
                    .requestMatchers(POST, "/api/vector/**").hasRole("ADMIN")
                    .requestMatchers(GET, "/api/audit", "/api/audit/**").hasRole("MANAGER")
                    .requestMatchers(POST, "/api/sar/*/approve").hasRole("MANAGER")
                    .requestMatchers(POST, "/api/policies").hasRole("MANAGER")
                    .requestMatchers(DELETE, "/api/policies/*").hasRole("MANAGER")
                    .requestMatchers(PATCH, "/api/cases/**").hasRole("ANALYST")
                    .requestMatchers(POST, "/api/cases/*/sar", "/api/copilot/chat").hasRole("ANALYST")
                    .requestMatchers(PUT, "/api/sar/*").hasRole("ANALYST")
                    .requestMatchers(GET, "/api/**").hasRole("VIEWER")
                    .requestMatchers("/api/**").denyAll()
                    .anyRequest().permitAll()) // the web app's own files; they hold no data
            .addFilterAfter(new FreshUserFilter(users), SecurityContextHolderFilter.class)
            .addFilterBefore(new ApiKeyFilter(ingestKey), UsernamePasswordAuthenticationFilter.class);
        return http.build();
    }

    private static void json(jakarta.servlet.http.HttpServletResponse res, int status, String message) throws java.io.IOException {
        res.setStatus(status);
        res.setContentType("application/json");
        res.setCharacterEncoding(StandardCharsets.UTF_8.name());
        res.getWriter().write("{\"error\":\"" + message + "\"}");
    }
}
