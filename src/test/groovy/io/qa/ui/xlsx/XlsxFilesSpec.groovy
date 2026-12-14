package io.qa.ui.xlsx

import io.qa.ui.core.xlsx.XlsxReader
import io.qa.ui.core.xlsx.XlsxTable
import io.qa.ui.core.xlsx.XlsxWriter
import io.qa.ui.page.orders.OrderStatus
import io.qa.ui.testdata.OrderSeed
import io.qa.ui.testdata.files.OrdersImportFile
import io.qameta.allure.Epic
import io.qameta.allure.Feature
import spock.lang.Specification

import java.time.LocalDate

import static io.qa.ui.testdata.files.OrdersImportColumn.CREATED_AT
import static io.qa.ui.testdata.files.OrdersImportColumn.CUSTOMER
import static io.qa.ui.testdata.files.OrdersImportColumn.NUMBER
import static io.qa.ui.testdata.files.OrdersImportColumn.STATUS
import static io.qa.ui.testdata.files.OrdersImportColumn.TOTAL

/** Проверка самих утилит xlsx: без браузера и без стенда. */
@Epic("Инфраструктура")
@Feature("Генерация и чтение xlsx")
class XlsxFilesSpec extends Specification {

    def "сгенерированный файл читается обратно так, как его видит пользователь Excel"() {
        given: "сид заказа с датой и суммой"
        def seed = OrderSeed.builder()
                .number("ORD-1")
                .customer("ACME")
                .status(OrderStatus.SHIPPED)
                .total("1234.50")
                .createdAt(LocalDate.of(2026, 1, 15))
                .build()

        when: "файл записан и прочитан"
        def table = XlsxReader.read(OrdersImportFile.of([seed]).write("roundtrip"))

        then: "заголовки и значения совпадают, дата и число — в формате ячейки"
        verifyAll {
            table.headers() == [NUMBER, CUSTOMER, STATUS, TOTAL, CREATED_AT]*.header()
            table.size() == 1
            table.text(0, NUMBER.header()) == "ORD-1"
            table.text(0, STATUS.header()) == OrderStatus.SHIPPED.label()
            table.text(0, TOTAL.header()) == "1234,5"  // DataFormatter в локали ru, как в Excel пользователя
            table.text(0, CREATED_AT.header()) == "15.01.2026"
        }
    }

    def "испорченные копии не меняют исходный файл"() {
        given: "файл из двух строк"
        def valid = OrdersImportFile.of([OrderSeed.builder().build(), OrderSeed.builder().build()])

        when: "из него сделаны негативные варианты"
        def badStatus = valid.withValue(1, STATUS, "???")
        def emptyCustomer = valid.withEmpty(0, CUSTOMER)
        def noTotal = valid.withoutColumn(TOTAL)

        then: "каждый вариант отличается ровно одним изменением"
        verifyAll {
            badStatus.table().text(1, STATUS.header()) == "???"
            emptyCustomer.table().value(0, CUSTOMER.header()) == null
            !noTotal.table().headers().contains(TOTAL.header())
            valid.table().headers().contains(TOTAL.header())
            valid.table().text(1, STATUS.header()) != "???"
        }

        and: "пустая ячейка после записи читается как пустая строка"
        XlsxReader.read(emptyCustomer.write("empty-cell")).text(0, CUSTOMER.header()) == ""
    }

    def "обращение к несуществующей колонке падает с понятным сообщением"() {
        given:
        def table = XlsxTable.of(["A", "B"], [["1", "2"]])

        when:
        table.text(0, "C")

        then:
        def error = thrown(IllegalArgumentException)
        error.message.contains("'C'")
        error.message.contains("[A, B]")
    }

    def "пустые строки в конце листа не считаются данными"() {
        given: "таблица со строкой из пустых значений"
        def table = XlsxTable.of(["A"], [["1"], [null]])

        when:
        def read = XlsxReader.read(XlsxWriter.write(table, "trailing-empty"))

        then:
        read.column("A") == ["1"]
    }
}
