
package com.kammari.web.controller;

import java.text.Normalizer;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/admin/menu-categories")
public class AdminMenuCategoryController {

    private final JdbcTemplate jdbc;

    public AdminMenuCategoryController(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public record CategoryRequest(
        String name,
        String groupType,
        String description,
        Integer sortOrder,
        Boolean isActive
    ) {}

    // =====================================================
    // GET: MENAMPILKAN SELURUH KATEGORI
    // =====================================================

    @GetMapping
    public List<Map<String, Object>> list(
        @RequestParam(required = false, defaultValue = "false")
        boolean activeOnly
    ) {

        String sql = """
            SELECT
                c.id,
                c.name,
                c.slug,
                c.group_type AS groupType,
                c.description,
                c.sort_order AS sortOrder,
                c.is_active AS isActive,
                (
                    SELECT COUNT(*)
                    FROM branch_menu_items m
                    WHERE m.category_id = c.id
                ) AS menuCount
            FROM menu_categories c
            """ +
            (activeOnly ? " WHERE c.is_active = 1 " : "") +
            """
            ORDER BY c.group_type, c.sort_order, c.id
            """;

        return jdbc.query(sql, (rs, rowNum) -> {
            Map<String, Object> row = new LinkedHashMap<>();

            row.put("id", rs.getLong("id"));
            row.put("name", rs.getString("name"));
            row.put("slug", rs.getString("slug"));
            row.put("groupType", rs.getString("groupType"));
            row.put("description", rs.getString("description"));
            row.put("sortOrder", rs.getInt("sortOrder"));
            row.put("isActive", rs.getBoolean("isActive"));
            row.put("menuCount", rs.getLong("menuCount"));

            return row;
        });
    }

    // =====================================================
    // GET: DETAIL KATEGORI
    // =====================================================

    @GetMapping("/{id}")
    public Map<String, Object> detail(@PathVariable long id) {

        validateId(id);

        List<Map<String, Object>> rows = jdbc.query("""
            SELECT
                id,
                name,
                slug,
                group_type AS groupType,
                description,
                sort_order AS sortOrder,
                is_active AS isActive
            FROM menu_categories
            WHERE id = ?
            """,
            (rs, rowNum) -> {
                Map<String, Object> row = new LinkedHashMap<>();

                row.put("id", rs.getLong("id"));
                row.put("name", rs.getString("name"));
                row.put("slug", rs.getString("slug"));
                row.put("groupType", rs.getString("groupType"));
                row.put("description", rs.getString("description"));
                row.put("sortOrder", rs.getInt("sortOrder"));
                row.put("isActive", rs.getBoolean("isActive"));

                return row;
            },
            id
        );

        if (rows.isEmpty()) {
            throw new ResponseStatusException(
                HttpStatus.NOT_FOUND,
                "Kategori tidak ditemukan."
            );
        }

        return rows.get(0);
    }

    // =====================================================
    // POST: TAMBAH KATEGORI
    // =====================================================

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    public Map<String, Object> create(
        @RequestBody CategoryRequest request
    ) {

        validate(request);

        String name = request.name().trim();
        String slug = slug(name);

        try {
            jdbc.update("""
                INSERT INTO menu_categories
                    (
                        name,
                        slug,
                        group_type,
                        description,
                        sort_order,
                        is_active
                    )
                VALUES (?, ?, ?, ?, ?, ?)
                """,
                name,
                slug,
                groupType(request.groupType()),
                clean(request.description()),
                request.sortOrder() == null ? 0 : request.sortOrder(),
                request.isActive() == null || request.isActive() ? 1 : 0
            );

        } catch (DuplicateKeyException ex) {
            throw new ResponseStatusException(
                HttpStatus.CONFLICT,
                "Nama atau slug kategori sudah digunakan.",
                ex
            );
        }

        Long id = jdbc.queryForObject(
            "SELECT id FROM menu_categories WHERE slug = ?",
            Long.class,
            slug
        );

        return Map.of(
            "id", id,
            "message", "Kategori berhasil ditambahkan."
        );
    }

    // =====================================================
    // PUT: EDIT KATEGORI
    // =====================================================

    @PutMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Transactional
    public void update(
        @PathVariable long id,
        @RequestBody CategoryRequest request
    ) {

        validateId(id);
        validate(request);

        if (!exists(id)) {
            throw new ResponseStatusException(
                HttpStatus.NOT_FOUND,
                "Kategori tidak ditemukan."
            );
        }

        try {
            jdbc.update("""
                UPDATE menu_categories
                SET
                    name = ?,
                    slug = ?,
                    group_type = ?,
                    description = ?,
                    sort_order = ?,
                    is_active = ?
                WHERE id = ?
                """,
                request.name().trim(),
                slug(request.name()),
                groupType(request.groupType()),
                clean(request.description()),
                request.sortOrder() == null ? 0 : request.sortOrder(),
                request.isActive() == null || request.isActive() ? 1 : 0,
                id
            );

        } catch (DuplicateKeyException ex) {
            throw new ResponseStatusException(
                HttpStatus.CONFLICT,
                "Nama atau slug kategori sudah digunakan.",
                ex
            );
        }
    }

    // =====================================================
    // DELETE: HAPUS PERMANEN KATEGORI
    // =====================================================

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Transactional
    public void delete(@PathVariable long id) {

        validateId(id);

        if (!exists(id)) {
            throw new ResponseStatusException(
                HttpStatus.NOT_FOUND,
                "Kategori tidak ditemukan."
            );
        }

        Integer used = jdbc.queryForObject(
            """
            SELECT COUNT(*)
            FROM branch_menu_items
            WHERE category_id = ?
            """,
            Integer.class,
            id
        );

        if (used != null && used > 0) {
            throw new ResponseStatusException(
                HttpStatus.CONFLICT,
                "Kategori masih digunakan oleh " + used +
                " menu. Pindahkan menu ke kategori lain terlebih dahulu."
            );
        }

        try {
            jdbc.update(
                "DELETE FROM menu_categories WHERE id = ?",
                id
            );

        } catch (DataIntegrityViolationException ex) {
            throw new ResponseStatusException(
                HttpStatus.CONFLICT,
                "Kategori tidak dapat dihapus karena masih terhubung dengan data lain.",
                ex
            );
        }
    }

    // =====================================================
    // VALIDASI KATEGORI
    // =====================================================

    private boolean exists(long id) {

        Integer count = jdbc.queryForObject(
            """
            SELECT COUNT(*)
            FROM menu_categories
            WHERE id = ?
            """,
            Integer.class,
            id
        );

        return count != null && count > 0;
    }

    private static void validate(CategoryRequest request) {

        if (request == null
            || clean(request.name()) == null
            || request.name().trim().length() > 150) {

            throw new ResponseStatusException(
                HttpStatus.BAD_REQUEST,
                "Nama kategori wajib diisi (maks. 150 karakter)."
            );
        }

        if (slug(request.name()).isBlank()) {
            throw new ResponseStatusException(
                HttpStatus.BAD_REQUEST,
                "Nama kategori tidak valid."
            );
        }

        groupType(request.groupType());

        if (request.description() != null
            && request.description().length() > 2000) {

            throw new ResponseStatusException(
                HttpStatus.BAD_REQUEST,
                "Deskripsi kategori terlalu panjang."
            );
        }

        if (request.sortOrder() != null
            && request.sortOrder() < 0) {

            throw new ResponseStatusException(
                HttpStatus.BAD_REQUEST,
                "Urutan tidak boleh negatif."
            );
        }
    }

    // =====================================================
    // VALIDASI KELOMPOK MAKANAN / MINUMAN
    // =====================================================

    private static String groupType(String value) {

        String normalized = value == null
            ? ""
            : value.trim().toLowerCase(Locale.ROOT);

        if (!normalized.equals("makanan")
            && !normalized.equals("minuman")) {

            throw new ResponseStatusException(
                HttpStatus.BAD_REQUEST,
                "Kelompok kategori harus Makanan atau Minuman."
            );
        }

        return normalized;
    }

    // =====================================================
    // NORMALISASI DATA
    // =====================================================

    private static String clean(String value) {

        return value == null || value.isBlank()
            ? null
            : value.trim();
    }

    private static String slug(String value) {

        if (value == null) {
            return "";
        }

        return Normalizer.normalize(
                value.toLowerCase(Locale.ROOT),
                Normalizer.Form.NFD
            )
            .replaceAll("\\p{M}", "")
            .replaceAll("[^a-z0-9]+", "-")
            .replaceAll("^-|-$", "");
    }

    private static void validateId(long id) {

        if (id <= 0) {
            throw new ResponseStatusException(
                HttpStatus.BAD_REQUEST,
                "ID kategori tidak valid."
            );
        }
    }
}
