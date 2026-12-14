package com.asgbak.gst.security;

import com.asgbak.gst.common.Db;
import com.asgbak.gst.common.Json;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Map;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.DisabledException;
import org.springframework.security.authentication.InternalAuthenticationServiceException;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;

/**
 * Spring Security: form login against the Oracle table app_user (BCrypt), roles ADMIN and ACCOUNTANT.
 * Every page and API except the login page requires a session. Role rules are enforced on the server.
 * CSRF tokens are disabled on purpose: the session cookie is HttpOnly + SameSite=Lax and the API only
 * accepts JSON or same-site form posts. (A CSRF token filter is a possible future hardening step.)
 */
@Configuration
@EnableWebSecurity
public class SecurityConfig {

    private static void json(HttpServletResponse res, int status, String body) throws IOException {
        res.setStatus(status);
        res.setContentType("application/json;charset=UTF-8");
        res.getWriter().write(body);
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    public UserDetailsService userDetailsService(Db db) {
        return username -> {
            String key = username == null ? "" : username.trim().toLowerCase();
            Map<String, Object> u = db.one(
                    "SELECT username, password_hash, role, enabled FROM app_user "
                    + "WHERE username = ? OR LOWER(email) = ?", key, key);
            if (u == null) {
                throw new UsernameNotFoundException("Unknown user");
            }
            return User.withUsername((String) u.get("username"))
                    .password((String) u.get("password_hash"))
                    .roles((String) u.get("role"))
                    .disabled(!"Y".equals(u.get("enabled")))
                    .build();
        };
    }

    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http, UserDetailsService users, Db db,
                                           @Value("${gst.security.remember-key:}") String configuredKey) throws Exception {
        final String rememberKey = configuredKey == null || configuredKey.isBlank()
                ? UUID.randomUUID().toString() : configuredKey;

        http
            .csrf(csrf -> csrf.disable())
            .authorizeHttpRequests(auth -> auth
                .requestMatchers("/login.html", "/css/**", "/js/**", "/img/**", "/favicon.ico", "/error").permitAll()
                .requestMatchers("/api/auth/login").permitAll()
                .requestMatchers("/api/users/**", "/api/audit/**", "/api/settings/**").hasRole("ADMIN")
                .requestMatchers(HttpMethod.POST, "/api/clients/**").hasRole("ADMIN")
                .requestMatchers(HttpMethod.PUT, "/api/clients/**").hasRole("ADMIN")
                .requestMatchers("/users.html", "/audit.html", "/settings.html").hasRole("ADMIN")
                .requestMatchers("/api/**").authenticated()
                .anyRequest().authenticated())
            .formLogin(form -> form
                .loginPage("/login.html")
                .loginProcessingUrl("/api/auth/login")
                .usernameParameter("username")
                .passwordParameter("password")
                .successHandler((req, res, auth) -> {
                    String role = auth.getAuthorities().iterator().next().getAuthority().replace("ROLE_", "");
                    try {
                        db.update("UPDATE app_user SET last_login = SYSTIMESTAMP WHERE username = ?", auth.getName());
                    } catch (DataAccessException ignored) {
                        // a failed timestamp update must not block the sign-in
                    }
                    json(res, 200, "{\"ok\":true,\"username\":" + Json.quote(auth.getName())
                            + ",\"role\":" + Json.quote(role) + "}");
                })
                .failureHandler((req, res, ex) -> {
                    if (ex instanceof DisabledException) {
                        json(res, 403, Json.error("This account is disabled. Please contact your administrator."));
                    } else if (ex instanceof InternalAuthenticationServiceException) {
                        json(res, 503, Json.error("Sign-in is unavailable. Check the database connection and "
                                + "that sql/07_auth.sql has been run."));
                    } else {
                        json(res, 401, Json.error("Invalid username or password"));
                    }
                })
                .permitAll())
            .rememberMe(r -> r
                .key(rememberKey)
                .userDetailsService(users)
                .rememberMeParameter("remember")
                .tokenValiditySeconds(14 * 24 * 60 * 60))
            .logout(l -> l
                .logoutUrl("/api/auth/logout")
                .invalidateHttpSession(true)
                .deleteCookies("JSESSIONID", "remember-me")
                .logoutSuccessHandler((req, res, auth) -> json(res, 200, "{\"ok\":true}")))
            .exceptionHandling(e -> e
                .authenticationEntryPoint((req, res, ex) -> {
                    if (req.getRequestURI().startsWith("/api/")) {
                        json(res, 401, Json.error("Please sign in to continue"));
                    } else {
                        res.sendRedirect("/login.html");
                    }
                })
                .accessDeniedHandler((req, res, ex) -> {
                    if (req.getRequestURI().startsWith("/api/")) {
                        json(res, 403, Json.error("You do not have permission to perform this action"));
                    } else {
                        res.sendRedirect("/index.html?denied=1");
                    }
                }));
        return http.build();
    }
}
