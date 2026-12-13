package com.kammari.web.controller;

import java.math.BigDecimal;
import java.util.Map;
import java.util.Set;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/admin/menus")
public class AdminMenuController {

    private final JdbcTemplate jdbc;
    private static final Set<String> BRANCHES = Set.of("gresik", "surabaya");

    public AdminMenuController(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @GetMapping
    public Map<String, Object> list(@RequestParam("branch") String branch) {
        validateBranch(branch);
        var items = jdbc.queryForList("""
            SELECT m.id, m.name, m.slug, m.description, m.image, m.price,
                   m.category_id AS categoryId,
                   c.name AS categoryName, c.slug AS categorySlug,
                   c.group_type AS categoryGroup,
                   b.name AS branchName, b.slug AS branchSlug,
                   m.is_available AS isAvailable,
                   m.is_recommended AS isRecommended,
                   m.is_active AS isActive,
                   m.sort_order AS sortOrder
            FROM branch_menu_items m
            JOIN branches b ON b.id = m.branch_id
            JOIN menu_categories c ON c.id = m.category_id
            WHERE b.slug = ?
            ORDER BY c.sort_order, m.sort_order, m.id
            """, branch);
        return Map.of("branch", branch, "items", items);
    }

    @PatchMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void updatePrice(
            @PathVariable("id") long id,
            @RequestParam("branch") String branch,
            @RequestBody PriceUpdate request) {
        validateBranch(branch);
        if (id <= 0 || request == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Data harga tidak valid");
        }
        BigDecimal price = request.price();
        if (price == null || price.signum() < 0
                || price.stripTrailingZeros().scale() > 2
                || price.compareTo(new BigDecimal("99999999.99")) > 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Harga tidak valid");
        }
        int updated = jdbc.update("""
            UPDATE branch_menu_items m
            JOIN branches b ON b.id = m.branch_id
            SET m.price = ?
            WHERE m.id = ? AND b.slug = ?
            """, price, id, branch);
        if (updated == 0) {
            Integer exists = jdbc.queryForObject("""
                SELECT COUNT(*)
                FROM branch_menu_items m
                JOIN branches b ON b.id = m.branch_id
                WHERE m.id = ? AND b.slug = ?
                """, Integer.class, id, branch);
            if (exists == null || exists == 0) {
                throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Menu tidak ditemukan di cabang ini");
            }
        }
    }

    private static void validateBranch(String branch) {
        if (!BRANCHES.contains(branch)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Cabang tidak valid");
        }
    }

    public record PriceUpdate(BigDecimal price) {}
}
