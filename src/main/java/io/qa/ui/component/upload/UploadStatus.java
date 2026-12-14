package io.qa.ui.component.upload;

/** Итог обработки загруженного файла: значение атрибута {@code data-status} у {@code upload-result}. */
public enum UploadStatus {

    SUCCESS("success"),
    ERROR("error");

    private final String attributeValue;

    UploadStatus(String attributeValue) {
        this.attributeValue = attributeValue;
    }

    public String attributeValue() {
        return attributeValue;
    }

    public static UploadStatus fromAttribute(String value) {
        for (UploadStatus status : values()) {
            if (status.attributeValue.equals(value)) {
                return status;
            }
        }
        throw new IllegalStateException("Неизвестный статус загрузки в UI: '" + value + "'");
    }
}
