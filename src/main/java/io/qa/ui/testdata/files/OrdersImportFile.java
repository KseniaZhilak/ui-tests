package io.qa.ui.testdata.files;

import io.qa.ui.core.xlsx.XlsxTable;
import io.qa.ui.core.xlsx.XlsxWriter;
import io.qa.ui.testdata.OrderSeed;

import java.nio.file.Path;
import java.util.List;

/**
 * Файл импорта заказов. Строится из тех же сидов, что и backdoor, поэтому ожидаемые
 * значения в спеке берутся из сидов, а не из файла.
 *
 * <p>Позитивный сценарий — {@code OrdersImportFile.of(seeds).write("...")}.
 * Негативный — тот же файл, испорченный точечно: {@code .withValue(1, STATUS, "???")},
 * {@code .withoutColumn(TOTAL)}, {@code .withEmpty(0, CUSTOMER)}. Строки нумеруются с 0.
 */
public final class OrdersImportFile {

    /** Колонка, которую приложение добавляет в файл с ошибками. */
    public static final String ERROR_COLUMN = "Ошибка";

    private final XlsxTable table;

    private OrdersImportFile(XlsxTable table) {
        this.table = table;
    }

    public static OrdersImportFile of(List<OrderSeed> seeds) {
        return new OrdersImportFile(XlsxTable.from(List.of(OrdersImportColumn.values()), seeds));
    }

    public OrdersImportFile withValue(int row, OrdersImportColumn column, Object value) {
        return new OrdersImportFile(table.withValue(row, column.header(), value));
    }

    public OrdersImportFile withEmpty(int row, OrdersImportColumn column) {
        return withValue(row, column, null);
    }

    public OrdersImportFile withoutColumn(OrdersImportColumn column) {
        return new OrdersImportFile(table.withoutColumn(column.header()));
    }

    public XlsxTable table() {
        return table;
    }

    /** Пишет файл в build/test-files и прикладывает к Allure; имя — для узнаваемости в отчёте. */
    public Path write(String name) {
        return XlsxWriter.write(table, name);
    }
}
