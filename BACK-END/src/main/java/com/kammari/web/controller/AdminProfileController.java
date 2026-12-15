
package com.kammari.web.controller;

import java.security.Principal;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import com.kammari.web.service.AdminAccessService;

@RestController
public class AdminProfileController {

    private final JdbcTemplate jdbc;
    private final AdminAccessService access;

    private final SecurityContextRepository securityRepository =
        new HttpSessionSecurityContextRepository();

    public AdminProfileController(
        JdbcTemplate jdbc,
        AdminAccessService access
    ) {
        this.jdbc = jdbc;
        this.access = access;
    }

    // =========================================
    // UPDATE PROFIL ADMIN
    // =========================================

    @PutMapping("/api/admin/me")
    @Transactional
    public ResponseEntity<Map<String, Object>> updateProfile(

        @RequestBody ProfileRequest request,
        Principal principal,
        Authentication authentication,
        HttpServletRequest httpRequest,
        HttpServletResponse httpResponse

    ) {

        // 1. Verifikasi akun yang sedang login.
        var admin = access.current(principal);

        if (request == null) {
            throw new ResponseStatusException(
                HttpStatus.BAD_REQUEST,
                "Data profil tidak boleh kosong."
            );
        }

        if (authentication == null ||
            !authentication.isAuthenticated()) {

            throw new ResponseStatusException(
                HttpStatus.UNAUTHORIZED,
                "Sesi login tidak valid."
            );
        }

        // 2. Validasi input.
        String fullName = request.fullName() == null
            ? ""
            : request.fullName().trim();

        String username = request.username() == null
            ? ""
            : request.username().trim();

        String email = request.email() == null
            ? ""
            : request.email().trim().toLowerCase(Locale.ROOT);

        if (fullName.isBlank() || fullName.length() > 150) {
            throw new ResponseStatusException(
                HttpStatus.BAD_REQUEST,
                "Nama lengkap wajib diisi dan maksimal 150 karakter."
            );
        }

        if (!username.matches("[a-zA-Z0-9._-]{3,50}")) {
            throw new ResponseStatusException(
                HttpStatus.BAD_REQUEST,
                "Username harus 3-50 karakter dan hanya menggunakan huruf, angka, titik, garis bawah, atau tanda hubung."
            );
        }

        if (email.length() > 150 ||
            !email.matches(
                "^[A-Za-z0-9+_.-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$"
            )) {

            throw new ResponseStatusException(
                HttpStatus.BAD_REQUEST,
                "Format email tidak valid."
            );
        }

        // 3. Pastikan username tidak digunakan akun lain.
        Integer usernameExists = jdbc.queryForObject("""
            SELECT COUNT(*)
            FROM users
            WHERE LOWER(username) = LOWER(?)
              AND id <> ?
            """,
            Integer.class,
            username,
            admin.id()
        );

        if (usernameExists != null && usernameExists > 0) {
            throw new ResponseStatusException(
                HttpStatus.CONFLICT,
                "Username sudah digunakan akun lain."
            );
        }

        // 4. Pastikan email tidak digunakan akun lain.
        Integer emailExists = jdbc.queryForObject("""
            SELECT COUNT(*)
            FROM users
            WHERE LOWER(email) = LOWER(?)
              AND id <> ?
            """,
            Integer.class,
            email,
            admin.id()
        );

        if (emailExists != null && emailExists > 0) {
            throw new ResponseStatusException(
                HttpStatus.CONFLICT,
                "Email sudah digunakan akun lain."
            );
        }

        // 5. Pastikan akun masih tersedia.
        Integer accountExists = jdbc.queryForObject("""
            SELECT COUNT(*)
            FROM users
            WHERE id = ?
              AND role = 'ADMIN'
              AND COALESCE(is_active, 1) = 1
            """,
            Integer.class,
            admin.id()
        );

        if (accountExists == null || accountExists != 1) {
            throw new ResponseStatusException(
                HttpStatus.NOT_FOUND,
                "Akun Admin tidak ditemukan atau tidak aktif."
            );
        }

        // 6. Simpan perubahan ke database.
        // Catatan: update count 0 bukan otomatis berarti gagal.
        jdbc.update("""
            UPDATE users
            SET full_name = ?,
                username = ?,
                email = ?
            WHERE id = ?
              AND role = 'ADMIN'
              AND COALESCE(is_active, 1) = 1
            """,
            fullName,
            username,
            email,
            admin.id()
        );

        // 7. Verifikasi ulang data yang tersimpan.
        Map<String, Object> saved = jdbc.queryForMap("""
            SELECT
                id,
                full_name,
                username,
                email,
                role,
                COALESCE(is_primary_admin, 0) AS is_primary_admin
            FROM users
            WHERE id = ?
              AND role = 'ADMIN'
              AND COALESCE(is_active, 1) = 1
            """,
            admin.id()
        );

        String savedFullName =
            String.valueOf(saved.get("full_name"));

        String savedUsername =
            String.valueOf(saved.get("username"));

        String savedEmail =
            String.valueOf(saved.get("email"));

        if (!fullName.equals(savedFullName) ||
            !username.equals(savedUsername) ||
            !email.equalsIgnoreCase(savedEmail)) {

            throw new ResponseStatusException(
                HttpStatus.INTERNAL_SERVER_ERROR,
                "Verifikasi perubahan profil gagal."
            );
        }

        // 8. Perbarui identitas sesi login.
        var updatedAuthentication =
            new UsernamePasswordAuthenticationToken(
                username,
                authentication.getCredentials(),
                authentication.getAuthorities()
            );

        updatedAuthentication.setDetails(
            authentication.getDetails()
        );

        SecurityContext context =
            SecurityContextHolder.createEmptyContext();

        context.setAuthentication(updatedAuthentication);

        SecurityContextHolder.setContext(context);

        securityRepository.saveContext(
            context,
            httpRequest,
            httpResponse
        );

        // 9. Kirim hasil.
        Map<String, Object> result = new LinkedHashMap<>();

        result.put("message", "Profil berhasil diperbarui.");
        result.put("id", admin.id());
        result.put("fullName", savedFullName);
        result.put("username", savedUsername);
        result.put("email", savedEmail);
        result.put("role", saved.get("role"));
        result.put(
            "isPrimaryAdmin",
            Boolean.TRUE.equals(saved.get("is_primary_admin"))
                || "1".equals(String.valueOf(saved.get("is_primary_admin")))
        );

        return ResponseEntity.ok()
            .cacheControl(CacheControl.noStore())
            .body(result);
    }

    // =========================================
    // REQUEST BODY
    // =========================================

    public record ProfileRequest(
        String fullName,
        String username,
        String email
    ) {}
}
