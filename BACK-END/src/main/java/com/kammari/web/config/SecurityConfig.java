
package com.kammari.web.config;

import java.util.List;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

@Configuration
public class SecurityConfig {

    // =====================================================
    // 1. PASSWORD ENCODER
    // =====================================================

    @Bean
    PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    // =====================================================
    // 2. ADMIN AUTHENTICATION
    // Login menggunakan email atau username.
    // Hanya akun ADMIN aktif yang diperbolehkan.
    // =====================================================

    @Bean
    UserDetailsService adminDetails(JdbcTemplate jdbc) {

        return identifier -> jdbc.query("""
                SELECT
                    email,
                    username,
                    password AS password_hash,
                    role
                FROM users
                WHERE (
                    LOWER(email) = LOWER(?)
                    OR LOWER(username) = LOWER(?)
                )
                AND role = 'ADMIN'
                AND COALESCE(is_active, 1) = 1
                LIMIT 1
                """,

                (row, rowNumber) -> User
                    .withUsername(identifier)
                    .password(row.getString("password_hash"))
                    .roles(row.getString("role"))
                    .build(),

                identifier,
                identifier

        ).stream().findFirst().orElseThrow(() ->
            new UsernameNotFoundException(
                "Akun Admin tidak ditemukan atau tidak aktif."
            )
        );
    }

    // =====================================================
    // 3. CORS CONFIGURATION
    // =====================================================

    @Bean
    CorsConfigurationSource corsConfigurationSource() {

        CorsConfiguration configuration = new CorsConfiguration();

        configuration.setAllowedOrigins(List.of(
            "http://localhost:8080",
            "http://127.0.0.1:8080",
            "http://localhost",
            "http://127.0.0.1"
        ));

        configuration.setAllowedMethods(List.of(
            "GET",
            "POST",
            "PUT",
            "PATCH",
            "DELETE",
            "OPTIONS"
        ));

        configuration.setAllowedHeaders(List.of("*"));

        configuration.setAllowCredentials(true);

        configuration.setMaxAge(3600L);

        UrlBasedCorsConfigurationSource source =
            new UrlBasedCorsConfigurationSource();

        source.registerCorsConfiguration(
            "/api/**",
            configuration
        );

        return source;
    }

    // =====================================================
    // 4. SECURITY FILTER CHAIN
    // =====================================================

    @Bean
    SecurityFilterChain securityFilterChain(
            HttpSecurity http) throws Exception {

        return http

            // CORS
            .cors(Customizer.withDefaults())

            // CSRF tetap aktif.
            // Token diambil melalui /api/auth/csrf.
            .csrf(Customizer.withDefaults())

            // =================================================
            // AUTHORIZATION
            // =================================================

            .authorizeHttpRequests(auth -> auth

                // ---------------------------------------------
                // A. HALAMAN LOGIN DAN PEMULIHAN PASSWORD
                // ---------------------------------------------

                .requestMatchers(
                    "/admin/login.html",
                    "/admin/forgot-password.html",
                    "/admin/reset-password.html"
                ).permitAll()

                // ---------------------------------------------
                // B. ASSET HALAMAN ADMIN
                // CSS, JavaScript, gambar dan font.
                // ---------------------------------------------

                .requestMatchers(
                    "/admin/css/**",
                    "/admin/js/**",
                    "/admin/assets/**"
                ).permitAll()

                // ---------------------------------------------
                // C. PUBLIC API WEBSITE PENGUNJUNG
                // ---------------------------------------------

                .requestMatchers(
                    HttpMethod.GET,
                    "/api/auth/csrf",
                    "/api/menu",
                    "/api/events",
                    "/api/facilities",
                    "/api/branches",
                    "/uploads/**"
                ).permitAll()

                // ---------------------------------------------
                // D. PASSWORD RECOVERY
                // ---------------------------------------------

                .requestMatchers(
                    HttpMethod.POST,
                    "/api/auth/password/forgot",
                    "/api/auth/password/reset"
                ).permitAll()

                // ---------------------------------------------
                // E. LOGIN DAN LOGOUT
                // ---------------------------------------------

                .requestMatchers(
                    "/api/auth/login",
                    "/api/auth/logout"
                ).permitAll()

                // ---------------------------------------------
                // F. PREFLIGHT REQUEST
                // ---------------------------------------------

                .requestMatchers(
                    HttpMethod.OPTIONS,
                    "/**"
                ).permitAll()

                // ---------------------------------------------
                // G. SELURUH HALAMAN PORTAL ADMIN
                // ---------------------------------------------

                .requestMatchers(
                    "/admin",
                    "/admin/",
                    "/admin/**"
                ).hasRole("ADMIN")

                // ---------------------------------------------
                // H. SELURUH API ADMIN
                // ---------------------------------------------

                .requestMatchers(
                    "/api/admin/**"
                ).hasRole("ADMIN")

                // ---------------------------------------------
                // I. API LAIN DITUTUP SECARA DEFAULT
                // ---------------------------------------------

                .requestMatchers(
                    "/api/**"
                ).denyAll()

                // ---------------------------------------------
                // J. WEBSITE PENGUNJUNG TETAP PUBLIK
                // ---------------------------------------------

                .anyRequest().permitAll()
            )

            // =================================================
            // 5. EXCEPTION HANDLING
            // =================================================

            .exceptionHandling(errors -> errors

                // API tanpa login mendapatkan HTTP 401.
                // Halaman Admin tanpa login diarahkan ke login.
                .defaultAuthenticationEntryPointFor(
                    new HttpStatusEntryPoint(
                        HttpStatus.UNAUTHORIZED
                    ),
                    request ->
                        request.getServletPath().startsWith("/api/")
                )
            )

            // =================================================
            // 6. FORM LOGIN
            // =================================================

            .formLogin(form -> form

                .loginPage("/admin/login.html")

                .loginProcessingUrl("/api/auth/login")

                .usernameParameter("email")

                .passwordParameter("password")

                .successHandler((request, response, authentication) -> {
                    response.setStatus(HttpStatus.NO_CONTENT.value());
                })

                .failureHandler((request, response, exception) -> {
                    response.setStatus(HttpStatus.UNAUTHORIZED.value());
                })

                .permitAll()
            )

            // =================================================
            // 7. LOGOUT
            // =================================================

            .logout(logout -> logout

                .logoutUrl("/api/auth/logout")

                .invalidateHttpSession(true)

                .clearAuthentication(true)

                .deleteCookies("JSESSIONID")

                .logoutSuccessHandler((request, response, authentication) -> {
                    response.setStatus(HttpStatus.NO_CONTENT.value());
                })
            )

            // =================================================
            // 8. BUILD SECURITY
            // =================================================

            .build();
    }
}
