
package com.kammari.web.config;

import java.util.Locale;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
public class AdminBootstrapRunner implements ApplicationRunner {

    private static final Logger log =
            LoggerFactory.getLogger(AdminBootstrapRunner.class);

    private final JdbcTemplate jdbc;
    private final PasswordEncoder passwordEncoder;

    public AdminBootstrapRunner(
            JdbcTemplate jdbc,
            PasswordEncoder passwordEncoder) {
        this.jdbc = jdbc;
        this.passwordEncoder = passwordEncoder;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {

        Integer adminCount = jdbc.queryForObject(
                "SELECT COUNT(*) FROM users WHERE role = 'ADMIN'",
                Integer.class
        );

        if (adminCount != null && adminCount > 0) {
            log.info("Admin sudah tersedia. Bootstrap dilewati.");
            return;
        }

        String fullName = System.getenv("KAMMARI_ADMIN_NAME");
        String username = System.getenv("KAMMARI_ADMIN_USERNAME");
        String email = System.getenv("KAMMARI_ADMIN_EMAIL");
        String password = System.getenv("KAMMARI_ADMIN_PASSWORD");

        if (isBlank(fullName) || isBlank(username)
                || isBlank(email) || isBlank(password)) {

            log.warn(
                "Belum ada akun Admin. Isi environment variables "
                + "KAMMARI_ADMIN_NAME, KAMMARI_ADMIN_USERNAME, "
                + "KAMMARI_ADMIN_EMAIL, dan KAMMARI_ADMIN_PASSWORD."
            );
            return;
        }

        fullName = fullName.trim();
        username = username.trim().toLowerCase(Locale.ROOT);
        email = email.trim().toLowerCase(Locale.ROOT);

        if (password.length() < 12) {
            throw new IllegalStateException(
                "Password Admin Utama minimal 12 karakter."
            );
        }

        Integer duplicate = jdbc.queryForObject(
                """
                SELECT COUNT(*) FROM users
                WHERE LOWER(username) = ?
                   OR LOWER(email) = ?
                """,
                Integer.class,
                username,
                email
        );

        if (duplicate != null && duplicate > 0) {
            throw new IllegalStateException(
                "Username atau email sudah digunakan akun lain."
            );
        }

        jdbc.update(
                """
                INSERT INTO users (
                    full_name,
                    username,
                    email,
                    password,
                    role,
                    is_active,
                    is_primary_admin
                )
                VALUES (?, ?, ?, ?, 'ADMIN', 1, 1)
                """,
                fullName,
                username,
                email,
                passwordEncoder.encode(password)
        );

        log.info("======================================");
        log.info("ADMIN UTAMA BERHASIL DIBUAT");
        log.info("Username : {}", username);
        log.info("Email    : {}", email);
        log.info("Role     : ADMIN");
        log.info("Status   : Aktif");
        log.info("======================================");
    }

    private boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
