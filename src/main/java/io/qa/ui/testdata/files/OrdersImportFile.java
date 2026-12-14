package io.qa.ui.testdata.files;

import io.qa.ui.core.xlsx.XlsxFile;
import io.qa.ui.testdata.OrderSeed;

import java.util.List;

/**
 * Файл импорта заказов. Строится из тех же сидов, что и backdoor, поэтому ожидаемые
 * значения в спеке берутся из сидов, а не из файла.
 *
 * <p>Позитивный сценарий — {@code OrdersImportFile.of(seeds).write("...")}.
 * Негативный — тот же файл, испорченный точечно методами {@link XlsxFile}:
 * {@code .withValue(1, STATUS, "???")}, {@code .withoutColumn(TOTAL)}, {@code .withEmpty(0, CUSTOMER)}.
 */
public final class OrdersImportFile {

    /** Колонка, которую приложение добавляет в файл с ошибками. */
    public static final String ERROR_COLUMN = "Ошибка";

    private OrdersImportFile() {
    }

    public static XlsxFile<OrderSeed> of(List<OrderSeed> seeds) {
        return XlsxFile.of(List.of(OrdersImportColumn.values()), seeds);
    }
}
