package com.kammari.web.controller;

import java.security.Principal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/admin/accounts")
public class AdminAccountController {

    private static final Pattern EMAIL = Pattern.compile("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$");
    private static final Pattern USERNAME = Pattern.compile("^[a-zA-Z0-9._-]{3,40}$");

    private final JdbcTemplate jdbc;
    private final PasswordEncoder passwordEncoder;

    public AdminAccountController(JdbcTemplate jdbc, PasswordEncoder passwordEncoder) {
        this.jdbc = jdbc;
        this.passwordEncoder = passwordEncoder;
    }

    public record AccountRequest(String fullName, String username, String email, String password, Boolean isActive) {}
    public record PasswordRequest(String password) {}

    @GetMapping
    public List<Map<String, Object>> list(Principal principal) {
        requirePrimaryAdmin(principal);
        return jdbc.query("""
            SELECT id, full_name AS fullName, username, email, role,
                   COALESCE(is_active, 1) AS isActive,
                   COALESCE(is_primary_admin, 0) AS isPrimaryAdmin,
                   created_at AS createdAt
            FROM users
            WHERE role = 'ADMIN'
            ORDER BY is_primary_admin DESC, full_name, id
            """,
            (rs, rowNum) -> {
                Map<String, Object> row = new LinkedHashMap<>();
                row.put("id", rs.getLong("id"));
                row.put("fullName", rs.getString("fullName"));
                row.put("username", rs.getString("username"));
                row.put("email", rs.getString("email"));
                row.put("role", rs.getString("role"));
                row.put("isActive", rs.getBoolean("isActive"));
                row.put("isPrimaryAdmin", rs.getBoolean("isPrimaryAdmin"));
                row.put("createdAt", rs.getTimestamp("createdAt"));
                return row;
            }
        );
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    public Map<String, Object> create(Principal principal, @RequestBody AccountRequest request) {
        requirePrimaryAdmin(principal);
        validate(request, true);
        try {
            jdbc.update("""
                INSERT INTO users
                    (full_name, username, email, password, role, is_active, is_primary_admin)
                VALUES (?, ?, ?, ?, 'ADMIN', ?, 0)
                """,
                request.fullName().trim(),
                request.username().trim().toLowerCase(),
                request.email().trim().toLowerCase(),
                passwordEncoder.encode(request.password()),
                request.isActive() == null || request.isActive() ? 1 : 0
            );
        } catch (DuplicateKeyException ex) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Username atau email sudah digunakan.", ex);
        }
        Long id = jdbc.queryForObject(
            "SELECT id FROM users WHERE LOWER(username) = LOWER(?)",
            Long.class, request.username().trim()
        );
        return Map.of("id", id, "message", "Akun Admin berhasil dibuat.");
    }

    @PutMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Transactional
    public void update(Principal principal, @PathVariable long id, @RequestBody AccountRequest request) {
        requirePrimaryAdmin(principal);
        validateId(id);
        validate(request, false);
        if (!exists(id)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Akun Admin tidak ditemukan.");
        }
        Integer primary = jdbc.queryForObject(
            "SELECT COALESCE(is_primary_admin, 0) FROM users WHERE id = ?",
            Integer.class, id
        );
        if (primary != null && primary == 1 && Boolean.FALSE.equals(request.isActive())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Admin Utama tidak dapat dinonaktifkan.");
        }
        try {
            jdbc.update("""
                UPDATE users
                SET full_name = ?, username = ?, email = ?,
                    is_active = ?
                WHERE id = ? AND role = 'ADMIN'
                """,
                request.fullName().trim(),
                request.username().trim().toLowerCase(),
                request.email().trim().toLowerCase(),
                request.isActive() == null || request.isActive() ? 1 : 0,
                id
            );
        } catch (DuplicateKeyException ex) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Username atau email sudah digunakan.", ex);
        }
    }

    @PutMapping("/{id}/password")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Transactional
    public void resetPassword(Principal principal, @PathVariable long id, @RequestBody PasswordRequest request) {
        requirePrimaryAdmin(principal);
        validateId(id);
        if (request == null || request.password() == null || request.password().length() < 8) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Password minimal 8 karakter.");
        }
        int updated = jdbc.update("""
            UPDATE users SET password = ?
            WHERE id = ? AND role = 'ADMIN'
            """, passwordEncoder.encode(request.password()), id);
        if (updated == 0) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Akun Admin tidak ditemukan.");
        }
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Transactional
    public void delete(Principal principal, @PathVariable long id) {
        long currentId = requirePrimaryAdmin(principal);
        validateId(id);
        if (id == currentId) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Admin yang sedang login tidak dapat menghapus akunnya sendiri.");
        }
        List<Integer> primaryRows = jdbc.query(
            "SELECT COALESCE(is_primary_admin, 0) FROM users WHERE id = ? AND role = 'ADMIN'",
            (rs, rowNum) -> rs.getInt(1),
            id
        );
        if (primaryRows.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Akun Admin tidak ditemukan.");
        }
        if (primaryRows.get(0) == 1) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Admin Utama tidak dapat dihapus.");
        }
        jdbc.update("DELETE FROM users WHERE id = ? AND role = 'ADMIN'", id);
    }

    private long requirePrimaryAdmin(Principal principal) {
        if (principal == null || principal.getName() == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Sesi Admin tidak ditemukan.");
        }
        List<Long> rows = jdbc.query("""
            SELECT id FROM users
            WHERE (LOWER(email) = LOWER(?) OR LOWER(username) = LOWER(?))
              AND role = 'ADMIN' AND COALESCE(is_active, 1) = 1
              AND COALESCE(is_primary_admin, 0) = 1
            LIMIT 1
            """, (rs, rowNum) -> rs.getLong("id"), principal.getName(), principal.getName());
        if (rows.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Hanya Admin Utama yang dapat mengelola akun Admin.");
        }
        return rows.get(0);
    }

    private boolean exists(long id) {
        Integer count = jdbc.queryForObject(
            "SELECT COUNT(*) FROM users WHERE id = ? AND role = 'ADMIN'",
            Integer.class, id
        );
        return count != null && count > 0;
    }

    private static void validate(AccountRequest request, boolean requirePassword) {
        if (request == null || request.fullName() == null || request.fullName().isBlank()
                || request.fullName().trim().length() > 150) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Nama lengkap wajib diisi (maks. 150 karakter).");
        }
        if (request.username() == null || !USERNAME.matcher(request.username().trim()).matches()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Username harus 3–40 karakter dan hanya boleh berisi huruf, angka, titik, garis bawah, atau tanda hubung.");
        }
        if (request.email() == null || !EMAIL.matcher(request.email().trim()).matches()
                || request.email().trim().length() > 190) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Email tidak valid.");
        }
        if (requirePassword && (request.password() == null || request.password().length() < 8)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Password minimal 8 karakter.");
        }
    }

    private static void validateId(long id) {
        if (id <= 0) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "ID akun tidak valid.");
    }
}
