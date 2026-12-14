package io.qa.ui.core.xlsx;

import io.qameta.allure.Allure;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.UUID;

/** Где лежат файлы тестов и как они попадают в Allure. */
public final class XlsxFiles {

    public static final String MIME_TYPE = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";

    /** Сгенерированные для загрузки файлы. Скачанные Selenide кладёт в build/downloads. */
    private static final Path GENERATED_DIR = Paths.get("build", "test-files");

    private XlsxFiles() {
    }

    /** Уникальное имя: параллельные спеки не перезаписывают файлы друг друга. */
    public static Path newFile(String name) {
        String base = name.endsWith(".xlsx") ? name.substring(0, name.length() - ".xlsx".length()) : name;
        return GENERATED_DIR.resolve(base + "-" + UUID.randomUUID().toString().substring(0, 8) + ".xlsx");
    }

    /** Файл прикладывается целиком: его можно скачать из отчёта и открыть в Excel. */
    public static void attach(String title, Path file) {
        try (InputStream in = Files.newInputStream(file)) {
            Allure.addAttachment(title, MIME_TYPE, in, ".xlsx");
        } catch (IOException e) {
            throw new UncheckedIOException("Не удалось приложить файл к отчёту: " + file, e);
        }
    }
}
