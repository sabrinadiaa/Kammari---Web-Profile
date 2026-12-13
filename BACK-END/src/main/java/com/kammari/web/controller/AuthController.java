
package com.kammari.web.controller;

import java.security.Principal;
import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import com.kammari.web.service.AdminAccessService;

@RestController
public class AuthController {

    private final AdminAccessService access;

    public AuthController(AdminAccessService access) {
        this.access = access;
    }

    // CSRF token untuk login dan logout.
    @GetMapping("/api/auth/csrf")
    public ResponseEntity<Map<String, String>> csrf(CsrfToken csrf) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(Map.of(
                        "headerName", csrf.getHeaderName(),
                        "token", csrf.getToken()
                ));
    }

    // Verifikasi sesi Admin.
    @GetMapping("/api/admin/me")
    public ResponseEntity<Map<String, Object>> currentAdmin(
            Principal principal) {

        var admin = access.current(principal);

        Map<String, Object> result = new LinkedHashMap<>();

        result.put("id", admin.id());
        result.put("fullName", admin.fullName());
        result.put("username", admin.username());
        result.put("email", admin.email());
        result.put("role", admin.role());
        result.put("isPrimaryAdmin", admin.isPrimaryAdmin());

        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(result);
    }
}
