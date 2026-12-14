package io.qa.ui.core.xlsx;

/**
 * Колонка xlsx-файла: заголовок + как получить значение ячейки из объекта строки.
 * Обычно реализуется enum-ом на каждый тип файла (см. {@code OrdersImportColumn}),
 * тогда порядок констант = порядок колонок в файле.
 *
 * @param <T> тип объекта, из которого строится строка файла (сид, record)
 */
public interface XlsxColumn<T> {

    String header();

    /** Значение ячейки: String, Number, LocalDate, LocalDateTime, Boolean или null (пустая ячейка). */
    Object value(T item);
}
