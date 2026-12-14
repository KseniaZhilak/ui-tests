package io.qa.ui.testdata.files;

import io.qa.ui.core.xlsx.XlsxColumn;
import io.qa.ui.testdata.OrderSeed;

import java.util.function.Function;

/**
 * Колонки файла импорта заказов. Порядок констант = порядок колонок в файле.
 * Заголовки и формат значений — пример: сверьте с шаблоном импорта реального приложения.
 */
public enum OrdersImportColumn implements XlsxColumn<OrderSeed> {

    NUMBER("Номер", OrderSeed::number),
    CUSTOMER("Клиент", OrderSeed::customer),
    STATUS("Статус", seed -> seed.status().label()),
    TOTAL("Сумма", OrderSeed::total),
    CREATED_AT("Дата создания", OrderSeed::createdAt);

    private final String header;
    private final Function<OrderSeed, Object> value;

    OrdersImportColumn(String header, Function<OrderSeed, Object> value) {
        this.header = header;
        this.value = value;
    }

    @Override
    public String header() {
        return header;
    }

    @Override
    public Object value(OrderSeed seed) {
        return value.apply(seed);
    }
}
