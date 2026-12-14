package io.qa.ui.core.xlsx;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.IntStream;

/**
 * Содержимое одного листа: заголовки + строки значений. Immutable: методы {@code with*}
 * возвращают копию. Каждая строка ровно той же ширины, что и заголовки.
 *
 * <p>Строки данных нумеруются с 0, строка заголовков не считается.
 *
 * <p>В таблице для записи значения типизированные (число, дата...), в прочитанной
 * {@link XlsxReader}-ом — строки в том виде, в каком их показывает Excel.
 */
public final class XlsxTable {

    private final List<String> headers;
    private final List<List<Object>> rows;

    private XlsxTable(List<String> headers, List<List<Object>> rows) {
        this.headers = List.copyOf(headers);
        List<List<Object>> copy = new ArrayList<>(rows.size());
        for (int i = 0; i < rows.size(); i++) {
            List<Object> row = rows.get(i);
            if (row.size() != this.headers.size()) {
                throw new IllegalArgumentException("Строка " + i + " содержит " + row.size()
                        + " значений, а колонок " + this.headers.size() + ": " + this.headers);
            }
            // List.copyOf не допускает null, а null здесь — законная пустая ячейка
            copy.add(Collections.unmodifiableList(new ArrayList<>(row)));
        }
        this.rows = Collections.unmodifiableList(copy);
    }

    public static XlsxTable of(List<String> headers, List<List<Object>> rows) {
        return new XlsxTable(headers, rows);
    }

    /** Таблица из объектов: по строке на объект, по колонке на {@link XlsxColumn}. */
    public static <T> XlsxTable from(List<? extends XlsxColumn<? super T>> columns, List<? extends T> items) {
        List<String> headers = columns.stream().map(XlsxColumn::header).toList();
        List<List<Object>> rows = new ArrayList<>(items.size());
        for (T item : items) {
            List<Object> row = new ArrayList<>(columns.size());
            columns.forEach(column -> row.add(column.value(item)));
            rows.add(row);
        }
        return new XlsxTable(headers, rows);
    }

    public List<String> headers() {
        return headers;
    }

    public List<List<Object>> rows() {
        return rows;
    }

    public int size() {
        return rows.size();
    }

    public boolean isEmpty() {
        return rows.isEmpty();
    }

    public boolean hasColumn(String header) {
        return headers.contains(header);
    }

    public Object value(int row, String header) {
        return rowAt(row).get(indexOf(header));
    }

    /** Значение как текст; пустая ячейка — пустая строка. */
    public String text(int row, String header) {
        return asText(value(row, header));
    }

    public List<String> column(String header) {
        int index = indexOf(header);
        return rows.stream().map(row -> asText(row.get(index))).toList();
    }

    /** Строка в виде «заголовок → значение»: удобно сравнивать в спеке целиком. */
    public Map<String, Object> row(int row) {
        List<Object> values = rowAt(row);
        Map<String, Object> result = new LinkedHashMap<>();
        for (int i = 0; i < headers.size(); i++) {
            result.put(headers.get(i), values.get(i));
        }
        return result;
    }

    public List<Map<String, Object>> rowsAsMaps() {
        return IntStream.range(0, rows.size()).mapToObj(this::row).toList();
    }

    /**
     * Единственная строка, у которой в колонке {@code header} текст {@code value}.
     * Типичный случай — найти в файле ошибок строку по номеру записи из сида.
     *
     * @throws IllegalStateException если таких строк нет или больше одной
     */
    public Map<String, Object> rowWhere(String header, String value) {
        int index = indexOf(header);
        List<Integer> matches = IntStream.range(0, rows.size())
                .filter(i -> asText(rows.get(i).get(index)).equals(value))
                .boxed()
                .toList();
        if (matches.size() != 1) {
            throw new IllegalStateException("Ожидалась ровно одна строка с '" + header + "' = '" + value
                    + "', найдено: " + matches.size() + ". Значения колонки: " + column(header));
        }
        return row(matches.get(0));
    }

    public XlsxTable withValue(int row, String header, Object value) {
        int index = indexOf(header);
        rowAt(row);
        List<List<Object>> copy = mutableRows();
        copy.get(row).set(index, value);
        return new XlsxTable(headers, copy);
    }

    public XlsxTable withoutColumn(String header) {
        int index = indexOf(header);
        List<String> newHeaders = new ArrayList<>(headers);
        newHeaders.remove(index);
        List<List<Object>> copy = mutableRows();
        copy.forEach(row -> row.remove(index));
        return new XlsxTable(newHeaders, copy);
    }

    public XlsxTable withHeader(String header, String newHeader) {
        List<String> newHeaders = new ArrayList<>(headers);
        newHeaders.set(indexOf(header), newHeader);
        return new XlsxTable(newHeaders, rows);
    }

    public XlsxTable withRow(List<Object> row) {
        List<List<Object>> copy = mutableRows();
        copy.add(new ArrayList<>(row));
        return new XlsxTable(headers, copy);
    }

    public XlsxTable withoutRow(int row) {
        rowAt(row);
        List<List<Object>> copy = mutableRows();
        copy.remove(row);
        return new XlsxTable(headers, copy);
    }

    public XlsxTable withoutRows() {
        return new XlsxTable(headers, List.of());
    }

    private List<Object> rowAt(int row) {
        Objects.checkIndex(row, rows.size());
        return rows.get(row);
    }

    private int indexOf(String header) {
        int index = headers.indexOf(header);
        if (index < 0) {
            throw new IllegalArgumentException("В таблице нет колонки '" + header + "'. Есть: " + headers);
        }
        if (headers.lastIndexOf(header) != index) {
            throw new IllegalArgumentException("Колонка '" + header + "' встречается несколько раз: " + headers);
        }
        return index;
    }

    private List<List<Object>> mutableRows() {
        List<List<Object>> copy = new ArrayList<>(rows.size());
        rows.forEach(row -> copy.add(new ArrayList<>(row)));
        return copy;
    }

    private static String asText(Object value) {
        return value == null ? "" : String.valueOf(value);
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof XlsxTable that && headers.equals(that.headers) && rows.equals(that.rows);
    }

    @Override
    public int hashCode() {
        return Objects.hash(headers, rows);
    }

    @Override
    public String toString() {
        return "XlsxTable" + headers + ", строк: " + rows.size();
    }
}
