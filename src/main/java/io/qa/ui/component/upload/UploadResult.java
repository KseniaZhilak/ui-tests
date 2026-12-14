package io.qa.ui.component.upload;

/** Что UI сообщил после загрузки файла. */
public record UploadResult(UploadStatus status, String message) {
}
