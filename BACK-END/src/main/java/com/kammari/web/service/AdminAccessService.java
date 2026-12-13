
package com.kammari.web.service;

import java.security.Principal;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
public class AdminAccessService {

    private final JdbcTemplate jdbc;

    public AdminAccessService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public record AdminContext(
        long id,
        String fullName,
        String username,
        String email,
        String role,
        boolean primaryAdmin,
        Long branchId,
        String branchSlug,
        String branchName
    ) {
        public boolean isCentral() {
            return true;
        }

        public boolean isBranchAdmin() {
            return false;
        }

        public boolean isPrimaryAdmin() {
            return primaryAdmin;
        }
    }

    // Mengambil identitas Admin dari sesi login.
    public AdminContext current(Principal principal) {

        if (principal == null
                || principal.getName() == null
                || principal.getName().isBlank()) {
            throw new ResponseStatusException(
                HttpStatus.UNAUTHORIZED,
                "Sesi Admin tidak ditemukan."
            );
        }

        String identifier = principal.getName()
            .trim()
            .toLowerCase(Locale.ROOT);

        List<AdminContext> rows = jdbc.query("""
            SELECT
                id,
                full_name,
                username,
                email,
                role,
                COALESCE(is_primary_admin, 0) AS is_primary_admin
            FROM users
            WHERE (LOWER(username) = ? OR LOWER(email) = ?)
              AND role = 'ADMIN'
              AND COALESCE(is_active, 1) = 1
            LIMIT 1
            """,
            (rs, rowNum) -> new AdminContext(
                rs.getLong("id"),
                rs.getString("full_name"),
                rs.getString("username"),
                rs.getString("email"),
                rs.getString("role"),
                rs.getBoolean("is_primary_admin"),
                null,
                null,
                null
            ),
            identifier,
            identifier
        );

        if (rows.isEmpty()) {
            throw new ResponseStatusException(
                HttpStatus.UNAUTHORIZED,
                "Akun Admin tidak aktif atau tidak ditemukan."
            );
        }

        return rows.get(0);
    }

    // Semua Admin memiliki akses lintas cabang.
    public AdminContext requireCentral(Principal principal) {
        return current(principal);
    }

    // Hanya Admin Utama yang boleh mengelola akun Admin.
    public AdminContext requirePrimaryAdmin(Principal principal) {
        AdminContext context = current(principal);

        if (!context.isPrimaryAdmin()) {
            throw new ResponseStatusException(
                HttpStatus.FORBIDDEN,
                "Hanya Admin Utama yang dapat mengelola akun Admin."
            );
        }

        return context;
    }

    // Mencari ID cabang berdasarkan slug.
    public Long branchIdFromSlug(String slug) {

        if (slug == null || slug.isBlank()) {
            return null;
        }

        List<Long> ids = jdbc.query("""
            SELECT id
            FROM branches
            WHERE slug = ? AND is_active = 1
            LIMIT 1
            """,
            (rs, rowNum) -> rs.getLong("id"),
            slug.trim().toLowerCase(Locale.ROOT)
        );

        if (ids.isEmpty()) {
            throw new ResponseStatusException(
                HttpStatus.BAD_REQUEST,
                "Cabang tidak ditemukan atau tidak aktif."
            );
        }

        return ids.get(0);
    }

    // Memastikan cabang yang dipilih tersedia.
    public Long resolveBranchId(
        AdminContext context,
        Long requestedId,
        String requestedSlug
    ) {
        Long slugId = branchIdFromSlug(requestedSlug);
        Long targetId = requestedId != null ? requestedId : slugId;

        if (requestedId != null
                && slugId != null
                && !requestedId.equals(slugId)) {
            throw new ResponseStatusException(
                HttpStatus.BAD_REQUEST,
                "ID dan kode cabang tidak sesuai."
            );
        }

        if (targetId == null) {
            throw new ResponseStatusException(
                HttpStatus.BAD_REQUEST,
                "Cabang wajib dipilih."
            );
        }

        assertBranchAccess(context, targetId);
        return targetId;
    }

    // Mendapatkan satu cabang atau seluruh cabang aktif.
    public List<Long> scopedBranchIds(
        AdminContext context,
        String requestedSlug
    ) {
        if (requestedSlug == null || requestedSlug.isBlank()) {
            return allActiveBranchIds();
        }

        return List.of(branchIdFromSlug(requestedSlug));
    }

    // Kompatibilitas untuk controller yang menggunakan scopedBranchId.
    public Long scopedBranchId(
        AdminContext context,
        String requestedSlug
    ) {
        return requestedSlug == null || requestedSlug.isBlank()
            ? null
            : branchIdFromSlug(requestedSlug);
    }

    public void assertBranchAccess(
        AdminContext context,
        Long branchId
    ) {
        if (branchId == null) return;

        Integer count = jdbc.queryForObject(
            "SELECT COUNT(*) FROM branches WHERE id = ? AND is_active = 1",
            Integer.class,
            branchId
        );

        if (count == null || count == 0) {
            throw new ResponseStatusException(
                HttpStatus.BAD_REQUEST,
                "Cabang tidak ditemukan atau tidak aktif."
            );
        }
    }

    public String branchSlug(long branchId) {
        List<String> rows = jdbc.query(
            "SELECT slug FROM branches WHERE id = ?",
            (rs, rowNum) -> rs.getString("slug"),
            branchId
        );

        return rows.isEmpty() ? null : rows.get(0);
    }

    public List<Long> allActiveBranchIds() {
        return jdbc.query(
            "SELECT id FROM branches WHERE is_active = 1 ORDER BY id",
            (rs, rowNum) -> rs.getLong("id")
        );
    }

    // Membuat placeholder SQL untuk IN (?, ?, ?).
    public static String placeholders(List<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            throw new IllegalArgumentException(
                "Daftar ID cabang tidak boleh kosong."
            );
        }

        return ids.stream()
            .map(id -> "?")
            .collect(Collectors.joining(", "));
    }

    // Mengubah daftar ID menjadi parameter JdbcTemplate.
    public static Object[] sqlArgs(List<Long> ids) {
        return ids.toArray();
    }
}
