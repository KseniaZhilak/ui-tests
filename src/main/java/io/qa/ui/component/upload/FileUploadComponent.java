package io.qa.ui.component.upload;

import com.codeborne.selenide.Configuration;
import com.codeborne.selenide.DownloadOptions;
import com.codeborne.selenide.SelenideElement;
import io.qa.ui.core.config.ConfigProvider;
import io.qa.ui.core.config.FrameworkConfig;
import io.qa.ui.core.ui.UiComponent;
import io.qa.ui.core.xlsx.XlsxFiles;

import java.io.File;
import java.nio.file.Path;
import java.time.Duration;

import static com.codeborne.selenide.Condition.attributeMatching;
import static com.codeborne.selenide.Condition.enabled;
import static com.codeborne.selenide.Condition.exist;
import static com.codeborne.selenide.Condition.visible;

/**
 * Форма загрузки файла (импорт). Переиспользуемый компонент: страница передаёт только свой root.
 *
 * <p>Контракт data-testid (внутри root):
 * <ul>
 *   <li>{@code upload-input} — {@code <input type="file">};</li>
 *   <li>{@code upload-submit} — кнопка отправки;</li>
 *   <li>{@code upload-result} с {@code data-status = pending | success | error}; по нажатию на
 *       «Загрузить» фронт сразу ставит {@code pending}, по окончании обработки — итоговый статус;</li>
 *   <li>{@code upload-message} — текст результата;</li>
 *   <li>{@code upload-error-report} — ссылка на файл с ошибками (только при {@code error}).</li>
 * </ul>
 */
public final class FileUploadComponent extends UiComponent {

    private static final FrameworkConfig CONFIG = ConfigProvider.get();

    private final Duration uploadTimeout = Duration.ofMillis(CONFIG.uploadTimeoutMs());

    public FileUploadComponent(SelenideElement root) {
        super(root);
    }

    /** Выбирает файл, отправляет и ждёт итогового статуса — не фиксированной паузы. */
    public UploadResult upload(Path file) {
        inner("upload-input").as("поле выбора файла").should(exist).uploadFile(file.toFile());
        inner("upload-submit").as("кнопка «Загрузить»").shouldBe(visible, enabled).click();

        SelenideElement result = inner("upload-result").as("результат загрузки")
                .shouldBe(visible, uploadTimeout)
                .shouldHave(attributeMatching("data-status", "success|error"), uploadTimeout);
        return new UploadResult(
                UploadStatus.fromAttribute(result.getAttribute("data-status")),
                inner("upload-message").as("сообщение о результате загрузки").shouldBe(visible).getText());
    }

    /**
     * Скачивает отчёт об ошибках загрузки и прикладывает его к Allure.
     * Способ скачивания задаёт {@code download.mode} (см. FrameworkConfig).
     */
    public Path downloadErrorReport() {
        File file = inner("upload-error-report").as("ссылка «Скачать файл с ошибками»")
                .shouldBe(visible)
                .download(DownloadOptions.using(Configuration.fileDownload)
                        .withExtension("xlsx")
                        .withTimeout(uploadTimeout));
        Path path = file.toPath();
        XlsxFiles.attach("Скачанный отчёт об ошибках: " + path.getFileName(), path);
        return path;
    }
}
