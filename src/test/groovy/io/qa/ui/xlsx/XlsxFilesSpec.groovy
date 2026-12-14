package io.qa.ui.xlsx

import io.qa.ui.core.xlsx.XlsxColumn
import io.qa.ui.core.xlsx.XlsxFile
import io.qa.ui.core.xlsx.XlsxReader
import io.qa.ui.core.xlsx.XlsxTable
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

        then: "заголовки и значения совпадают, дата и сумма — в формате ячейки (локаль ru)"
        verifyAll {
            table.headers() == [NUMBER, CUSTOMER, STATUS, TOTAL, CREATED_AT]*.header()
            table.size() == 1
            table.text(0, NUMBER.header()) == "ORD-1"
            table.text(0, STATUS.header()) == OrderStatus.SHIPPED.label()
            table.text(0, TOTAL.header()) == "1234,50"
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
        def renamed = valid.withHeader(TOTAL, "Итого")

        then: "каждый вариант отличается ровно одним изменением"
        verifyAll {
            badStatus.table().text(1, STATUS.header()) == "???"
            emptyCustomer.table().value(0, CUSTOMER.header()) == null
            !noTotal.table().hasColumn(TOTAL.header())
            renamed.table().hasColumn("Итого")
            valid.table().hasColumn(TOTAL.header())
            valid.table().text(1, STATUS.header()) != "???"
        }

        and: "пустая ячейка после записи читается как пустая строка"
        XlsxReader.read(emptyCustomer.write("empty-cell")).text(0, CUSTOMER.header()) == ""
    }

    def "имя листа задаётся при генерации и используется при чтении"() {
        given:
        def file = XlsxFile.of(XlsxTable.of(["A"], [["1"]])).inSheet("Заказы").write("sheet-name")

        expect:
        XlsxReader.read(file, "Заказы").column("A") == ["1"]
    }

    def "новый тип файла описывается только колонками, без своего класса"() {
        given: "колонки — обычная реализация XlsxColumn"
        def columns = [
                column("Код") { Map row -> row.code },
                column("Количество") { Map row -> row.qty }
        ]

        when:
        def path = XlsxFile.of(columns, [[code: "007", qty: 3], [code: "042", qty: 10]]).write("generic")

        then: "строковые коды сохраняют ведущие нули"
        XlsxReader.read(path).rowsAsMaps() == [[Код: "007", Количество: "3"], [Код: "042", Количество: "10"]]
    }

    def "длинное число не пишется в числовую ячейку молча — Excel его округлит"() {
        given: "номер счёта в 20 цифр, ошибочно переданный числом"
        def table = XlsxTable.of(["Счёт"], [[new BigInteger("40702810900000012345")]])

        when:
        XlsxFile.of(table).write("long-number")

        then:
        def error = thrown(IllegalArgumentException)
        error.message.contains("Счёт")
        error.message.contains("строкой")
    }

    def "строку можно найти по значению колонки"() {
        given:
        def table = XlsxTable.of(["Номер", "Ошибка"], [["A-1", ""], ["A-2", "неверная сумма"]])

        expect:
        table.rowWhere("Номер", "A-2") == [Номер: "A-2", Ошибка: "неверная сумма"]

        when: "строки с таким значением нет"
        table.rowWhere("Номер", "A-3")

        then: "сообщение показывает, что есть в колонке"
        def error = thrown(IllegalStateException)
        error.message.contains("[A-1, A-2]")
    }

    def "некорректная таблица отвергается сразу, а не при чтении ячейки"() {
        when: "ширина строки не совпадает с заголовками"
        XlsxTable.of(["A", "B"], [["1"]])

        then:
        thrown(IllegalArgumentException)

        when: "обращение к колонке, которая встречается дважды"
        XlsxTable.of(["A", "A"], [["1", "2"]]).column("A")

        then:
        def duplicate = thrown(IllegalArgumentException)
        duplicate.message.contains("несколько раз")

        when: "обращение к несуществующей колонке"
        XlsxTable.of(["A", "B"], [["1", "2"]]).text(0, "C")

        then:
        def missing = thrown(IllegalArgumentException)
        missing.message.contains("[A, B]")
    }

    def "пустые строки в конце листа не считаются данными"() {
        given: "таблица со строкой из пустых значений"
        def table = XlsxTable.of(["A"], [["1"], [null]])

        when:
        def read = XlsxReader.read(XlsxFile.of(table).write("trailing-empty"))

        then:
        read.column("A") == ["1"]
    }

    def "имя файла не может выйти за пределы каталога тестовых файлов"() {
        when:
        def path = XlsxFile.of(XlsxTable.of(["A"], [])).write("../../evil name")

        then:
        path.parent.fileName.toString() == "test-files"
        !path.fileName.toString().contains("/")
    }

    private static XlsxColumn<Map> column(String header, Closure<Object> value) {
        new XlsxColumn<Map>() {
            String header() { header }

            Object value(Map item) { value(item) }
        }
    }
}
