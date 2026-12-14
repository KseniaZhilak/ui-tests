package io.qa.ui.core.xlsx;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

import java.io.IOException;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/** Пишет {@link XlsxTable} в .xlsx: первая строка — заголовки, дальше данные с типизированными ячейками. */
public final class XlsxWriter {

    public static final String DEFAULT_SHEET = "Лист1";

    /** Форматы ячеек в Excel-нотации; совпадают с форматом UI (см. UiFormats). */
    private static final String DATE_FORMAT = "dd.mm.yyyy";
    private static final String DATE_TIME_FORMAT = "dd.mm.yyyy hh:mm";

    private XlsxWriter() {
    }

    /** Файл в build/test-files с уникальным именем, приложен к Allure-отчёту. */
    public static Path write(XlsxTable table, String fileName) {
        Path file = XlsxFiles.newFile(fileName);
        write(table, DEFAULT_SHEET, file);
        XlsxFiles.attach("Сгенерированный файл: " + file.getFileName(), file);
        return file;
    }

    public static void write(XlsxTable table, String sheetName, Path target) {
        try (Workbook workbook = new XSSFWorkbook()) {
            Styles styles = new Styles(workbook);
            Sheet sheet = workbook.createSheet(sheetName);

            Row headerRow = sheet.createRow(0);
            List<String> headers = table.headers();
            for (int i = 0; i < headers.size(); i++) {
                Cell cell = headerRow.createCell(i);
                cell.setCellValue(headers.get(i));
                cell.setCellStyle(styles.header);
                // autoSizeColumn требует шрифтов AWT и медленный — на CI достаточно ширины по заголовку
                sheet.setColumnWidth(i, Math.min(255, Math.max(12, headers.get(i).length() + 4)) * 256);
            }

            List<List<Object>> rows = table.rows();
            for (int r = 0; r < rows.size(); r++) {
                Row row = sheet.createRow(r + 1);
                List<Object> values = rows.get(r);
                for (int c = 0; c < values.size(); c++) {
                    setValue(row, c, values.get(c), styles);
                }
            }

            Files.createDirectories(target.toAbsolutePath().getParent());
            try (OutputStream out = Files.newOutputStream(target)) {
                workbook.write(out);
            }
        } catch (IOException e) {
            throw new UncheckedIOException("Не удалось записать xlsx-файл " + target, e);
        }
    }

    private static void setValue(Row row, int column, Object value, Styles styles) {
        if (value == null) {
            return; // пустая ячейка: удобно для проверки обязательных полей
        }
        Cell cell = row.createCell(column);
        if (value instanceof Number number) {
            cell.setCellValue(number.doubleValue());
        } else if (value instanceof LocalDate date) {
            cell.setCellValue(date);
            cell.setCellStyle(styles.date);
        } else if (value instanceof LocalDateTime dateTime) {
            cell.setCellValue(dateTime);
            cell.setCellStyle(styles.dateTime);
        } else if (value instanceof Boolean bool) {
            cell.setCellValue(bool);
        } else {
            // всё остальное (в т.ч. заведомо неверные значения для негативных тестов) — как текст
            cell.setCellValue(String.valueOf(value));
        }
    }

    private static final class Styles {

        private final CellStyle header;
        private final CellStyle date;
        private final CellStyle dateTime;

        private Styles(Workbook workbook) {
            Font bold = workbook.createFont();
            bold.setBold(true);
            header = workbook.createCellStyle();
            header.setFont(bold);

            short dateFormat = workbook.getCreationHelper().createDataFormat().getFormat(DATE_FORMAT);
            date = workbook.createCellStyle();
            date.setDataFormat(dateFormat);

            short dateTimeFormat = workbook.getCreationHelper().createDataFormat().getFormat(DATE_TIME_FORMAT);
            dateTime = workbook.createCellStyle();
            dateTime.setDataFormat(dateTimeFormat);
        }
    }
}
