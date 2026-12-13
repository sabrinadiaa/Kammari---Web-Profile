package com.kammari.web.controller;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.MailException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/auth/password")
public class AdminPasswordResetController {

    private static final SecureRandom RANDOM = new SecureRandom();
    private final JdbcTemplate jdbc;
    private final PasswordEncoder passwordEncoder;
    private final ObjectProvider<JavaMailSender> mailSenderProvider;

    @Value("${app.mail.from:no-reply@kammari.local}")
    private String fromAddress;

    @Value("${app.frontend.base-url:http://localhost:8080}")
    private String baseUrl;

    @Value("${spring.mail.host:}")
    private String mailHost;

    public AdminPasswordResetController(
            JdbcTemplate jdbc,
            PasswordEncoder passwordEncoder,
            ObjectProvider<JavaMailSender> mailSenderProvider) {
        this.jdbc = jdbc;
        this.passwordEncoder = passwordEncoder;
        this.mailSenderProvider = mailSenderProvider;
    }

    public record ForgotRequest(String email) {}
    public record ResetRequest(String token, String password) {}

    @PostMapping("/forgot")
    @Transactional
    public Map<String, String> forgot(@RequestBody ForgotRequest request) {
        if (request == null || request.email() == null || request.email().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Email wajib diisi.");
        }

        JavaMailSender sender = mailSenderProvider.getIfAvailable();
        if (sender == null || mailHost == null || mailHost.isBlank()) {
            throw new ResponseStatusException(
                HttpStatus.SERVICE_UNAVAILABLE,
                "Layanan email belum dikonfigurasi. Minta Admin Utama mengatur SMTP atau mereset password akun."
            );
        }

        String email = request.email().trim().toLowerCase();
        List<Long> users = jdbc.query("""
            SELECT id FROM users
            WHERE LOWER(email) = ? AND role = 'ADMIN'
              AND COALESCE(is_active, 1) = 1
            LIMIT 1
            """, (rs, rowNum) -> rs.getLong("id"), email);

        // Respons tidak membedakan email terdaftar atau tidak.
        if (!users.isEmpty()) {
            Long userId = users.get(0);
            Integer recentRequests = jdbc.queryForObject("""
                SELECT COUNT(*)
                FROM password_reset_tokens
                WHERE user_id = ?
                  AND created_at > DATE_SUB(NOW(), INTERVAL 10 MINUTE)
                """, Integer.class, userId);

            // Batasi maksimal tiga permintaan per akun dalam 10 menit.
            if (recentRequests == null || recentRequests < 3) {
                byte[] bytes = new byte[32];
                RANDOM.nextBytes(bytes);
                String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
                String tokenHash = sha256(token);

                // Token sebelumnya langsung tidak berlaku, tetapi tetap dihitung untuk rate limit.
                jdbc.update("""
                    UPDATE password_reset_tokens
                    SET used_at = NOW()
                    WHERE user_id = ? AND used_at IS NULL
                    """, userId);
                jdbc.update("""
                    INSERT INTO password_reset_tokens (user_id, token_hash, expires_at)
                    VALUES (?, ?, DATE_ADD(NOW(), INTERVAL 20 MINUTE))
                    """, userId, tokenHash);

                String resetUrl = baseUrl.replaceAll("/+$", "")
                    + "/admin/reset-password.html?token=" + token;

                SimpleMailMessage message = new SimpleMailMessage();
                message.setFrom(fromAddress);
                message.setTo(email);
                message.setSubject("Reset Password Admin Kammari");
                message.setText(
                    "Kami menerima permintaan reset password akun Admin Kammari.\n\n"
                    + "Buka tautan berikut untuk membuat password baru:\n"
                    + resetUrl + "\n\n"
                    + "Tautan berlaku selama 20 menit dan hanya dapat digunakan satu kali.\n"
                    + "Jika Anda tidak meminta reset password, abaikan email ini."
                );
                try {
                    sender.send(message);
                } catch (MailException ex) {
                    jdbc.update("DELETE FROM password_reset_tokens WHERE token_hash = ?", tokenHash);
                    throw new ResponseStatusException(
                        HttpStatus.SERVICE_UNAVAILABLE,
                        "Email reset password gagal dikirim. Periksa konfigurasi SMTP.",
                        ex
                    );
                }
            }
        }

        return Map.of(
            "message",
            "Jika email terdaftar sebagai akun Admin, tautan pemulihan akan dikirim."
        );
    }

    @PostMapping("/reset")
    @Transactional
    public Map<String, String> reset(@RequestBody ResetRequest request) {
        if (request == null || request.token() == null || request.token().length() < 30
                || request.password() == null || request.password().length() < 8) {
            throw new ResponseStatusException(
                HttpStatus.BAD_REQUEST,
                "Token tidak valid atau password baru kurang dari 8 karakter."
            );
        }

        String tokenHash = sha256(request.token());
        List<Long> users = jdbc.query("""
            SELECT user_id
            FROM password_reset_tokens
            WHERE token_hash = ?
              AND used_at IS NULL
              AND expires_at > NOW()
            LIMIT 1
            """, (rs, rowNum) -> rs.getLong("user_id"), tokenHash);

        if (users.isEmpty()) {
            throw new ResponseStatusException(
                HttpStatus.BAD_REQUEST,
                "Tautan reset password tidak valid, sudah digunakan, atau kedaluwarsa."
            );
        }

        Long userId = users.get(0);
        int updated = jdbc.update("""
            UPDATE users SET password = ?
            WHERE id = ? AND role = 'ADMIN' AND COALESCE(is_active, 1) = 1
            """, passwordEncoder.encode(request.password()), userId);

        if (updated == 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Akun Admin tidak dapat diperbarui.");
        }

        jdbc.update("""
            UPDATE password_reset_tokens
            SET used_at = NOW()
            WHERE token_hash = ?
            """, tokenHash);
        jdbc.update("DELETE FROM password_reset_tokens WHERE user_id = ? AND token_hash <> ?", userId, tokenHash);

        return Map.of("message", "Password berhasil diperbarui. Silakan login kembali.");
    }

    private static String sha256(String value) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                .digest(value.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (Exception ex) {
            throw new IllegalStateException("SHA-256 tidak tersedia.", ex);
        }
    }
}
