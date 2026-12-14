package io.qa.ui.orders

import io.qa.ui.BaseSpec
import io.qa.ui.component.upload.UploadStatus
import io.qa.ui.page.orders.OrderStatus
import io.qa.ui.page.orders.OrdersPage
import io.qa.ui.testdata.OrderSeed
import io.qa.ui.testdata.OrdersBackdoor
import io.qa.ui.testdata.TestData
import io.qa.ui.testdata.files.OrdersImportFile
import io.qameta.allure.Epic
import io.qameta.allure.Feature
import spock.lang.Shared

import static io.qa.ui.testdata.files.OrdersImportColumn.NUMBER
import static io.qa.ui.testdata.files.OrdersImportColumn.STATUS
import static io.qa.ui.testdata.files.OrdersImportColumn.TOTAL

/**
 * Шаблон проверок импорта из xlsx: файл генерируется из сидов, при ошибке скачивается
 * файл с ошибками и проверяется по строкам. Тексты ошибок приложения здесь не зашиты —
 * проверяется, что причина указана именно у испорченной строки.
 */
@Epic("Реестры")
@Feature("Orders: импорт из xlsx")
class OrdersImportSpec extends BaseSpec {

    @Shared
    OrdersBackdoor backdoor = TestData.orders()

    @Shared
    String runTag = TestData.runTag()

    def cleanupSpec() {
        backdoor.deleteByCustomer(runTag)
    }

    def "заказы из корректного файла появляются в реестре"() {
        given: "файл импорта с тремя заказами прогона"
        def customer = "$runTag-IMPORT-OK"
        def seeds = (1..3).collect { OrderSeed.builder().customer(customer).status(OrderStatus.PAID).build() }
        def file = OrdersImportFile.of(seeds).write("orders-import-valid")

        when: "файл загружен на странице реестра"
        def page = OrdersPage.open()
        def result = page.importOrders(file)

        then: "загрузка прошла успешно"
        result.status() == UploadStatus.SUCCESS

        when: "реестр отфильтрован по клиенту из файла"
        def orders = page.filterBy { filters -> filters.customer().apply(customer) }.visibleOrders()

        then: "в реестре ровно заказы из файла с теми же значениями"
        verifyAll {
            orders*.number() as Set == seeds*.number() as Set
            orders.every { it.status() == OrderStatus.PAID }
            orders*.total() as Set == seeds*.total() as Set
        }
    }

    def "файл с ошибками в строках не импортируется, а ошибки отдаются файлом"() {
        given: "файл, в котором испорчены вторая и третья строки"
        def customer = "$runTag-IMPORT-ERR"
        def seeds = (1..3).collect { OrderSeed.builder().customer(customer).build() }
        def file = OrdersImportFile.of(seeds)
                .withValue(1, STATUS, "НЕСУЩЕСТВУЮЩИЙ СТАТУС")
                .withValue(2, TOTAL, "не число")
                .write("orders-import-invalid")

        when: "файл загружен"
        def page = OrdersPage.open()
        def result = page.importOrders(file)

        then: "загрузка отклонена"
        result.status() == UploadStatus.ERROR

        when: "скачан файл с ошибками"
        def errors = page.downloadImportErrors()

        then: "в нём только испорченные строки, у каждой указана причина про испорченное поле"
        verifyAll {
            errors.column(NUMBER.header()) == [seeds[1].number(), seeds[2].number()]
            errors.rowWhere(NUMBER.header(), seeds[1].number())[OrdersImportFile.ERROR_COLUMN].contains("статус")
            errors.rowWhere(NUMBER.header(), seeds[2].number())[OrdersImportFile.ERROR_COLUMN].contains("сумма")
        }

        and: "ни один заказ из файла не попал в реестр"
        page.filterBy { filters -> filters.customer().apply(customer) }.isEmptyStateShown()
    }

    def "файл без обязательной колонки отклоняется целиком"() {
        given: "файл без колонки «Сумма»"
        def seeds = [OrderSeed.builder().customer("$runTag-IMPORT-NOCOL").build()]
        def file = OrdersImportFile.of(seeds).withoutColumn(TOTAL).write("orders-import-no-total")

        when: "файл загружен"
        def result = OrdersPage.open().importOrders(file)

        then: "загрузка отклонена, в сообщении названа отсутствующая колонка"
        verifyAll {
            result.status() == UploadStatus.ERROR
            result.message().contains(TOTAL.header())
        }
    }
}
