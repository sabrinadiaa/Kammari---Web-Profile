package com.kammari.web.controller;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;

import org.springframework.core.io.Resource;
import org.springframework.core.io.UrlResource;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

@RestController
public class AdminMenuImageController {

    private static final long MAX_SIZE = 5L * 1024 * 1024;

    private static final Pattern FILENAME_PATTERN = Pattern.compile(
        "^[a-f0-9]{8}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{12}\\.(jpg|png|webp)$",
        Pattern.CASE_INSENSITIVE
    );

    private final Path uploadDir = Path.of(
        "uploads",
        "menu"
    ).toAbsolutePath().normalize();

    // =====================================================
    // 1. UPLOAD GAMBAR MENU
    // =====================================================

    @PostMapping(
        value = "/api/admin/menu-images",
        consumes = MediaType.MULTIPART_FORM_DATA_VALUE
    )
    public Map<String, String> upload(
        @RequestParam("file") MultipartFile file
    ) {

        if (file == null || file.isEmpty()) {
            throw new ResponseStatusException(
                HttpStatus.BAD_REQUEST,
                "Silakan pilih foto menu."
            );
        }

        if (file.getSize() > MAX_SIZE) {
            throw new ResponseStatusException(
                HttpStatus.PAYLOAD_TOO_LARGE,
                "Ukuran foto maksimal 5 MB."
            );
        }

        // Validasi format gambar berdasarkan signature file.
        String extension;

        try (InputStream input = file.getInputStream()) {

            extension = detectImage(input.readNBytes(12));

        } catch (IOException ex) {

            throw new ResponseStatusException(
                HttpStatus.BAD_REQUEST,
                "Foto tidak dapat dibaca.",
                ex
            );
        }

        if (extension == null) {
            throw new ResponseStatusException(
                HttpStatus.UNSUPPORTED_MEDIA_TYPE,
                "Format foto harus JPG, PNG, atau WebP."
            );
        }

        // Membuat nama file unik.
        String filename = UUID.randomUUID() + "." + extension;

        Path destination = uploadDir.resolve(filename).normalize();

        if (!destination.getParent().equals(uploadDir)) {
            throw new ResponseStatusException(
                HttpStatus.BAD_REQUEST,
                "Lokasi penyimpanan tidak valid."
            );
        }

        try {

            // Membuat folder jika belum tersedia.
            Files.createDirectories(uploadDir);

            // Menyimpan gambar tanpa menimpa file yang sudah ada.
            try (
                InputStream input = file.getInputStream();

                OutputStream output = Files.newOutputStream(
                    destination,
                    StandardOpenOption.CREATE_NEW,
                    StandardOpenOption.WRITE
                )
            ) {
                input.transferTo(output);
            }

            return Map.of(
                "message", "Foto menu berhasil diunggah.",
                "image", "/uploads/menu/" + filename
            );

        } catch (IOException ex) {

            // Menghapus file parsial jika proses upload gagal.
            try {
                Files.deleteIfExists(destination);
            } catch (IOException ignored) {
                // Mempertahankan error utama.
            }

            throw new ResponseStatusException(
                HttpStatus.INTERNAL_SERVER_ERROR,
                "Gagal menyimpan foto menu.",
                ex
            );
        }
    }

    // =====================================================
    // 2. MENAMPILKAN GAMBAR MENU
    // =====================================================

    @GetMapping("/uploads/menu/{filename:.+}")
    public ResponseEntity<Resource> getImage(
        @PathVariable String filename
    ) {

        if (
            filename == null ||
            !FILENAME_PATTERN.matcher(filename).matches()
        ) {
            throw new ResponseStatusException(
                HttpStatus.NOT_FOUND,
                "Foto menu tidak ditemukan."
            );
        }

        Path file = uploadDir.resolve(filename).normalize();

        if (
            !file.getParent().equals(uploadDir) ||
            !Files.isRegularFile(
                file,
                LinkOption.NOFOLLOW_LINKS
            )
        ) {
            throw new ResponseStatusException(
                HttpStatus.NOT_FOUND,
                "Foto menu tidak ditemukan."
            );
        }

        try {

            Resource resource = new UrlResource(file.toUri());

            if (!resource.exists() || !resource.isReadable()) {
                throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND,
                    "Foto menu tidak dapat ditampilkan."
                );
            }

            String extension = filename
                .substring(filename.lastIndexOf('.') + 1)
                .toLowerCase();

            MediaType contentType = switch (extension) {

                case "jpg" -> MediaType.IMAGE_JPEG;

                case "png" -> MediaType.IMAGE_PNG;

                case "webp" -> MediaType.parseMediaType(
                    "image/webp"
                );

                default -> throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND,
                    "Format gambar tidak dikenal."
                );
            };

            return ResponseEntity.ok()
                .contentType(contentType)
                .contentLength(Files.size(file))
                .cacheControl(CacheControl.noCache())
                .header(
                    "X-Content-Type-Options",
                    "nosniff"
                )
                .header(
                    "Content-Disposition",
                    "inline; filename=\"" + filename + "\""
                )
                .body(resource);

        } catch (IOException ex) {

            throw new ResponseStatusException(
                HttpStatus.INTERNAL_SERVER_ERROR,
                "Gagal membaca foto menu.",
                ex
            );
        }
    }

    // =====================================================
    // 3. DETEKSI FORMAT GAMBAR
    // =====================================================

    private static String detectImage(byte[] bytes) {

        // JPG
        if (
            bytes.length >= 3 &&
            (bytes[0] & 255) == 255 &&
            (bytes[1] & 255) == 216 &&
            (bytes[2] & 255) == 255
        ) {
            return "jpg";
        }

        // PNG
        if (
            bytes.length >= 8 &&
            (bytes[0] & 255) == 137 &&
            bytes[1] == 80 &&
            bytes[2] == 78 &&
            bytes[3] == 71 &&
            bytes[4] == 13 &&
            bytes[5] == 10 &&
            bytes[6] == 26 &&
            bytes[7] == 10
        ) {
            return "png";
        }

        // WEBP
        if (
            bytes.length >= 12 &&
            ascii(bytes, 0, "RIFF") &&
            ascii(bytes, 8, "WEBP")
        ) {
            return "webp";
        }

        return null;
    }

    // =====================================================
    // 4. PEMBACAAN SIGNATURE FILE
    // =====================================================

    private static boolean ascii(
        byte[] bytes,
        int offset,
        String value
    ) {

        for (int i = 0; i < value.length(); i++) {

            if (
                bytes[offset + i] !=
                (byte) value.charAt(i)
            ) {
                return false;
            }
        }

        return true;
    }
}