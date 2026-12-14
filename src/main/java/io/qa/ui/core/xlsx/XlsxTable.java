package io.qa.ui.core.xlsx;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Содержимое одного листа: заголовки + строки значений. Immutable: методы {@code with*}
 * возвращают копию, поэтому из одного валидного файла удобно делать «сломанные» варианты.
 *
 * <p>Для генерации значения типизированные (число, дата...), {@link XlsxWriter} пишет их
 * ячейками нужного типа. {@link XlsxReader} возвращает текст ячеек так, как его видит
 * пользователь в Excel.
 */
public final class XlsxTable {

    private final List<String> headers;
    private final List<List<Object>> rows;

    private XlsxTable(List<String> headers, List<List<Object>> rows) {
        this.headers = List.copyOf(headers);
        List<List<Object>> copy = new ArrayList<>(rows.size());
        for (List<Object> row : rows) {
            // List.copyOf не допускает null, а null здесь — законная пустая ячейка
            copy.add(Collections.unmodifiableList(new ArrayList<>(row)));
        }
        this.rows = Collections.unmodifiableList(copy);
    }

    public static XlsxTable of(List<String> headers, List<List<Object>> rows) {
        return new XlsxTable(headers, rows);
    }

    public static <T> XlsxTable from(List<? extends XlsxColumn<T>> columns, List<T> items) {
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

    /** Строки данных нумеруются с 0 (строка заголовков не считается). */
    public Object value(int row, String header) {
        return rows.get(row).get(indexOf(header));
    }

    public String text(int row, String header) {
        Object value = value(row, header);
        return value == null ? "" : String.valueOf(value);
    }

    public List<String> column(String header) {
        int index = indexOf(header);
        return rows.stream().map(row -> row.get(index) == null ? "" : String.valueOf(row.get(index))).toList();
    }

    /** Строка в виде «заголовок → значение»: удобно для сравнения в спеке и для сообщений об ошибках. */
    public Map<String, Object> row(int row) {
        Map<String, Object> result = new LinkedHashMap<>();
        for (int i = 0; i < headers.size(); i++) {
            result.put(headers.get(i), rows.get(row).get(i));
        }
        return result;
    }

    public XlsxTable withValue(int row, String header, Object value) {
        int index = indexOf(header);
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

    public XlsxTable withoutRows() {
        return new XlsxTable(headers, List.of());
    }

    private int indexOf(String header) {
        int index = headers.indexOf(header);
        if (index < 0) {
            throw new IllegalArgumentException("В таблице нет колонки '" + header + "'. Есть: " + headers);
        }
        return index;
    }

    private List<List<Object>> mutableRows() {
        List<List<Object>> copy = new ArrayList<>(rows.size());
        rows.forEach(row -> copy.add(new ArrayList<>(row)));
        return copy;
    }

    @Override
    public String toString() {
        return "XlsxTable" + headers + ", строк: " + rows.size();
    }
}
