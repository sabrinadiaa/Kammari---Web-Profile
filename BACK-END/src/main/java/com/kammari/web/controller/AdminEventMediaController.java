
package com.kammari.web.controller;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.UUID;

import org.springframework.core.io.Resource;
import org.springframework.core.io.UrlResource;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

@RestController
public class AdminEventMediaController {

    private static final long MAX_POSTER = 5L * 1024 * 1024;
    private static final long MAX_VIDEO = 50L * 1024 * 1024;

    private final Path uploadDir = Path.of(
        "uploads", "events"
    ).toAbsolutePath().normalize();

    // =====================================
    // UPLOAD POSTER / VIDEO
    // =====================================

    @PostMapping(
        value = "/api/admin/event-media",
        consumes = MediaType.MULTIPART_FORM_DATA_VALUE
    )
    public Map<String, String> upload(
        @RequestParam("file") MultipartFile file,
        @RequestParam("type") String type
    ) {

        if (file == null || file.isEmpty()) {
            throw new ResponseStatusException(
                HttpStatus.BAD_REQUEST,
                "File wajib dipilih."
            );
        }

        String mediaType = type == null
            ? ""
            : type.trim().toLowerCase();

        boolean poster = "poster".equals(mediaType);
        boolean video = "video".equals(mediaType);

        if (!poster && !video) {
            throw new ResponseStatusException(
                HttpStatus.BAD_REQUEST,
                "Tipe media harus poster atau video."
            );
        }

        long maxSize = poster ? MAX_POSTER : MAX_VIDEO;

        if (file.getSize() > maxSize) {
            throw new ResponseStatusException(
                HttpStatus.BAD_REQUEST,
                poster
                    ? "Ukuran poster maksimal 5 MB."
                    : "Ukuran video maksimal 50 MB."
            );
        }

        // Validasi isi file berdasarkan signature.
        String extension;

        try (InputStream input = file.getInputStream()) {

            byte[] header = input.readNBytes(16);

            extension = detectType(header, poster);

        } catch (IOException ex) {

            throw new ResponseStatusException(
                HttpStatus.BAD_REQUEST,
                "File tidak dapat dibaca.",
                ex
            );
        }

        if (extension == null) {
            throw new ResponseStatusException(
                HttpStatus.BAD_REQUEST,
                poster
                    ? "Poster harus JPG, PNG, atau WebP."
                    : "Video harus MP4 atau WebM."
            );
        }

        // Simpan file ke uploads/events.
        String filename = UUID.randomUUID() + "." + extension;

        Path destination = uploadDir.resolve(filename).normalize();

        if (!destination.getParent().equals(uploadDir)) {
            throw new ResponseStatusException(
                HttpStatus.BAD_REQUEST,
                "Lokasi file tidak valid."
            );
        }

        try {

            Files.createDirectories(uploadDir);

            // PERBAIKAN UTAMA:
            // Tidak menggunakan COPY_ATTRIBUTES.
            try (InputStream input = file.getInputStream()) {
                Files.copy(input, destination);
            }

            return Map.of(
                "message", "Media Event berhasil diunggah.",
                "url", "/uploads/events/" + filename
            );

        } catch (IOException ex) {

            try {
                Files.deleteIfExists(destination);
            } catch (IOException ignored) {
                // Abaikan kegagalan pembersihan file.
            }

            throw new ResponseStatusException(
                HttpStatus.INTERNAL_SERVER_ERROR,
                "Gagal menyimpan media Event.",
                ex
            );
        }
    }

    // =====================================
    // MENAMPILKAN POSTER / VIDEO
    // =====================================

    @GetMapping("/uploads/events/{filename}")
    public ResponseEntity<Resource> getMedia(
        @PathVariable String filename
    ) {

        if (filename == null ||
            !filename.matches(
                "[a-f0-9-]{36}\\.(jpg|png|webp|mp4|webm)"
            )) {

            throw new ResponseStatusException(
                HttpStatus.NOT_FOUND,
                "Media tidak ditemukan."
            );
        }

        Path file = uploadDir.resolve(filename).normalize();

        if (!file.getParent().equals(uploadDir) ||
            !Files.isRegularFile(file)) {

            throw new ResponseStatusException(
                HttpStatus.NOT_FOUND,
                "Media tidak ditemukan."
            );
        }

        try {

            Resource resource = new UrlResource(file.toUri());

            if (!resource.exists() || !resource.isReadable()) {
                throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND,
                    "Media tidak dapat dibaca."
                );
            }

            String extension = filename.substring(
                filename.lastIndexOf('.') + 1
            );

            String contentType = switch (extension) {
                case "jpg" -> "image/jpeg";
                case "png" -> "image/png";
                case "webp" -> "image/webp";
                case "mp4" -> "video/mp4";
                case "webm" -> "video/webm";
                default -> "application/octet-stream";
            };

            return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(contentType))
                .header("X-Content-Type-Options", "nosniff")
                .body(resource);

        } catch (IOException ex) {

            throw new ResponseStatusException(
                HttpStatus.INTERNAL_SERVER_ERROR,
                "Gagal membaca media Event.",
                ex
            );
        }
    }

    // =====================================
    // VALIDASI FORMAT FILE
    // =====================================

    private static String detectType(
        byte[] bytes,
        boolean poster
    ) {

        if (poster) {

            // JPEG
            if (bytes.length >= 3 &&
                (bytes[0] & 255) == 255 &&
                (bytes[1] & 255) == 216 &&
                (bytes[2] & 255) == 255) {

                return "jpg";
            }

            // PNG
            if (bytes.length >= 8 &&
                (bytes[0] & 255) == 137 &&
                bytes[1] == 80 &&
                bytes[2] == 78 &&
                bytes[3] == 71 &&
                bytes[4] == 13 &&
                bytes[5] == 10 &&
                bytes[6] == 26 &&
                bytes[7] == 10) {

                return "png";
            }

            // WEBP
            if (bytes.length >= 12 &&
                ascii(bytes, 0, "RIFF") &&
                ascii(bytes, 8, "WEBP")) {

                return "webp";
            }

        } else {

            // MP4
            if (bytes.length >= 12 &&
                ascii(bytes, 4, "ftyp")) {

                return "mp4";
            }

            // WEBM
            if (bytes.length >= 4 &&
                (bytes[0] & 255) == 0x1A &&
                (bytes[1] & 255) == 0x45 &&
                (bytes[2] & 255) == 0xDF &&
                (bytes[3] & 255) == 0xA3) {

                return "webm";
            }
        }

        return null;
    }

    private static boolean ascii(
        byte[] bytes,
        int offset,
        String value
    ) {

        for (int i = 0; i < value.length(); i++) {

            if (bytes[offset + i] != (byte) value.charAt(i)) {
                return false;
            }
        }

        return true;
    }
}
