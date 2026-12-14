package io.qa.ui.component.upload;

import com.codeborne.selenide.Configuration;
import com.codeborne.selenide.DownloadOptions;
import com.codeborne.selenide.SelenideElement;
import io.qa.ui.core.config.ConfigProvider;
import io.qa.ui.core.diagnostics.Attachments;
import io.qa.ui.core.ui.UiComponent;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;

import static com.codeborne.selenide.Condition.attributeMatching;
import static com.codeborne.selenide.Condition.enabled;
import static com.codeborne.selenide.Condition.exist;
import static com.codeborne.selenide.Condition.visible;

/**
 * Форма загрузки файла (импорт). Не знает ни формата файла, ни страницы: страница передаёт
 * свой root, тип файла определяет вызывающий код.
 *
 * <p>Контракт data-testid (внутри root):
 * <ul>
 *   <li>{@code upload-input} — {@code <input type="file">};</li>
 *   <li>{@code upload-submit} — кнопка отправки;</li>
 *   <li>{@code upload-result} с {@code data-status = pending | success | error}; по нажатию на
 *       «Загрузить» фронт сразу ставит {@code pending}, по окончании обработки — итоговый статус.
 *       Без {@code pending} повторная загрузка на той же странице может прочитать прошлый результат;</li>
 *   <li>{@code upload-message} — текст результата;</li>
 *   <li>{@code upload-error-report} — ссылка на файл с ошибками (только при {@code error}).</li>
 * </ul>
 */
public final class FileUploadComponent extends UiComponent {

    private static final String DEFAULT_REPORT_EXTENSION = "xlsx";

    private final Duration uploadTimeout = Duration.ofMillis(ConfigProvider.get().uploadTimeoutMs());

    public FileUploadComponent(SelenideElement root) {
        super(root);
    }

    /** Выбирает файл, отправляет и ждёт итогового статуса — не фиксированной паузы. */
    public UploadResult upload(Path file) {
        if (!Files.isRegularFile(file)) {
            throw new IllegalArgumentException("Файл для загрузки не найден: " + file.toAbsolutePath());
        }
        inner("upload-input").as("поле выбора файла").should(exist).uploadFile(file.toFile());
        inner("upload-submit").as("кнопка «Загрузить»").shouldBe(visible, enabled).click();

        SelenideElement result = inner("upload-result").as("результат загрузки")
                .shouldBe(visible, uploadTimeout)
                .shouldHave(attributeMatching("data-status", "success|error"), uploadTimeout);
        return new UploadResult(
                UploadStatus.fromAttribute(result.getAttribute("data-status")),
                inner("upload-message").as("сообщение о результате загрузки").getText().trim());
    }

    /** Скачивает файл с ошибками (.xlsx) и прикладывает его к Allure. */
    public Path downloadErrorReport() {
        return downloadErrorReport(DEFAULT_REPORT_EXTENSION);
    }

    /**
     * @param extension расширение файла с ошибками без точки ({@code "xlsx"}, {@code "csv"}):
     *                  Selenide ждёт файл именно с ним и не примет, например, html-страницу ошибки
     */
    public Path downloadErrorReport(String extension) {
        File file = inner("upload-error-report").as("ссылка «Скачать файл с ошибками»")
                .shouldBe(visible)
                .download(DownloadOptions.using(Configuration.fileDownload)
                        .withExtension(extension)
                        .withTimeout(uploadTimeout));
        Path path = file.toPath();
        Attachments.file("Скачанный файл с ошибками: " + path.getFileName(), path);
        return path;
    }
}
