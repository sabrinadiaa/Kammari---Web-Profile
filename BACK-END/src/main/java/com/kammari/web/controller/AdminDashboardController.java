package com.kammari.web.controller;

import java.util.Map;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/admin/dashboard")
public class AdminDashboardController {

    private final JdbcTemplate jdbc;

    public AdminDashboardController(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @GetMapping("/summary")
    public Map<String, Object> summary() {
        long totalMenu = count("SELECT COUNT(*) FROM branch_menu_items");
        long activeMenu = count("SELECT COUNT(*) FROM branch_menu_items WHERE is_active = 1 AND is_available = 1");
        long soldOutMenu = count("SELECT COUNT(*) FROM branch_menu_items WHERE is_active = 1 AND is_available = 0");
        long totalCategories = count("SELECT COUNT(*) FROM menu_categories WHERE is_active = 1");
        long totalEvents = count("SELECT COUNT(*) FROM events");
        long totalFacilities = count("SELECT COUNT(*) FROM branch_facilities");
        long totalAdmins = count("SELECT COUNT(*) FROM users WHERE role = 'ADMIN' AND COALESCE(is_active, 1) = 1");

        return Map.of(
            "totalMenu", totalMenu,
            "activeMenu", activeMenu,
            "soldOutMenu", soldOutMenu,
            "totalCategories", totalCategories,
            "totalEvents", totalEvents,
            "totalFacilities", totalFacilities,
            "totalAdmins", totalAdmins
        );
    }

    private long count(String sql) {
        Long value = jdbc.queryForObject(sql, Long.class);
        return value == null ? 0 : value;
    }
}
