package io.qa.ui.core.xlsx;

import io.qa.ui.core.diagnostics.Attachments;

import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.UUID;

/** Где лежат сгенерированные файлы тестов и как они попадают в Allure. */
public final class XlsxFiles {

    /** Сгенерированные для загрузки файлы. Скачанные Selenide кладёт в build/downloads. */
    private static final Path GENERATED_DIR = Paths.get("build", "test-files");

    private static final String EXTENSION = ".xlsx";

    private XlsxFiles() {
    }

    /**
     * Уникальное имя: параллельные спеки не перезаписывают файлы друг друга.
     * Всё, кроме букв, цифр, «.», «_» и «-», заменяется на «_» — имя не выйдет за пределы каталога.
     */
    public static Path newFile(String name) {
        String base = name.endsWith(EXTENSION) ? name.substring(0, name.length() - EXTENSION.length()) : name;
        String safe = base.replaceAll("[^\\p{L}\\p{N}._-]", "_");
        return GENERATED_DIR.resolve(safe + "-" + UUID.randomUUID().toString().substring(0, 8) + EXTENSION);
    }

    public static void attach(String title, Path file) {
        Attachments.file(title, file);
    }
}
