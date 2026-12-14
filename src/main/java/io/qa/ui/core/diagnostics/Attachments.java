package io.qa.ui.core.diagnostics;

import io.qameta.allure.Allure;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Map;

/** Файлы во вложениях Allure: прикладываются целиком, их можно скачать из отчёта и открыть. */
public final class Attachments {

    private static final Map<String, String> MIME_TYPES = Map.of(
            "xlsx", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
            "xls", "application/vnd.ms-excel",
            "csv", "text/csv",
            "pdf", "application/pdf",
            "txt", "text/plain",
            "json", "application/json",
            "zip", "application/zip");

    private Attachments() {
    }

    public static void file(String title, Path file) {
        String extension = extension(file);
        String mimeType = MIME_TYPES.getOrDefault(extension, "application/octet-stream");
        try (InputStream in = Files.newInputStream(file)) {
            Allure.addAttachment(title, mimeType, in, extension.isEmpty() ? "" : "." + extension);
        } catch (IOException e) {
            throw new UncheckedIOException("Не удалось приложить файл к отчёту: " + file, e);
        }
    }

    private static String extension(Path file) {
        String name = file.getFileName().toString();
        int dot = name.lastIndexOf('.');
        return dot < 0 ? "" : name.substring(dot + 1).toLowerCase(Locale.ROOT);
    }
}
