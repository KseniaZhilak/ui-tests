package io.qa.ui.core.xlsx;

import java.nio.file.Path;
import java.util.List;
import java.util.Objects;

/**
 * Файл для загрузки: таблица + имя листа. Общий для всех типов файлов — новый тип
 * описывается только набором колонок ({@link XlsxColumn}), без своего класса-обёртки.
 *
 * <pre>{@code
 * XlsxFile<OrderSeed> valid = XlsxFile.of(List.of(OrdersImportColumn.values()), seeds);
 * Path ok  = valid.write("orders-import");
 * Path bad = valid.withValue(1, STATUS, "???").withoutColumn(TOTAL).write("orders-import-bad");
 * }</pre>
 *
 * Immutable: каждый {@code with*} возвращает копию, исходный файл не меняется.
 * Строки нумеруются с 0.
 *
 * @param <T> тип объектов строк; защищает от колонки чужого файла в {@code withValue}
 */
public final class XlsxFile<T> {

    private final XlsxTable table;
    private final String sheetName;

    private XlsxFile(XlsxTable table, String sheetName) {
        this.table = Objects.requireNonNull(table, "table");
        this.sheetName = Objects.requireNonNull(sheetName, "sheetName");
    }

    public static <T> XlsxFile<T> of(List<? extends XlsxColumn<? super T>> columns, List<? extends T> items) {
        return new XlsxFile<>(XlsxTable.from(columns, items), XlsxWriter.DEFAULT_SHEET);
    }

    /** Файл из произвольной таблицы — когда колонок-enum нет (разовый или «сырой» файл). */
    public static <T> XlsxFile<T> of(XlsxTable table) {
        return new XlsxFile<>(table, XlsxWriter.DEFAULT_SHEET);
    }

    public XlsxFile<T> withValue(int row, XlsxColumn<? super T> column, Object value) {
        return withValue(row, column.header(), value);
    }

    public XlsxFile<T> withValue(int row, String header, Object value) {
        return new XlsxFile<>(table.withValue(row, header, value), sheetName);
    }

    public XlsxFile<T> withEmpty(int row, XlsxColumn<? super T> column) {
        return withValue(row, column.header(), null);
    }

    public XlsxFile<T> withoutColumn(XlsxColumn<? super T> column) {
        return new XlsxFile<>(table.withoutColumn(column.header()), sheetName);
    }

    public XlsxFile<T> withHeader(XlsxColumn<? super T> column, String newHeader) {
        return new XlsxFile<>(table.withHeader(column.header(), newHeader), sheetName);
    }

    /** Добавить строку как есть — например, заведомо мусорную. Ширина должна совпадать с заголовками. */
    public XlsxFile<T> withRow(List<Object> row) {
        return new XlsxFile<>(table.withRow(row), sheetName);
    }

    public XlsxFile<T> withoutRows() {
        return new XlsxFile<>(table.withoutRows(), sheetName);
    }

    public XlsxFile<T> inSheet(String name) {
        return new XlsxFile<>(table, name);
    }

    public XlsxTable table() {
        return table;
    }

    public String sheetName() {
        return sheetName;
    }

    /**
     * Пишет файл в build/test-files с уникальным именем и прикладывает к Allure.
     *
     * @param name узнаваемое имя для отчёта, например {@code "orders-import-invalid"}
     */
    public Path write(String name) {
        Path file = XlsxFiles.newFile(name);
        XlsxWriter.write(table, sheetName, file);
        XlsxFiles.attach("Сгенерированный файл: " + file.getFileName(), file);
        return file;
    }

    @Override
    public String toString() {
        return "XlsxFile[" + sheetName + "] " + table;
    }
}
