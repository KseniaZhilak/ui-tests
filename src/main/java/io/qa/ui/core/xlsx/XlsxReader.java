package io.qa.ui.core.xlsx;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Читает лист .xlsx в {@link XlsxTable}: значения — текст ячейки в том виде, в каком его
 * показывает Excel в русской локали («15.01.2026», «1234,50»).
 *
 * <ul>
 *   <li>Формулы не пересчитываются: берётся сохранённый в файле результат — то, что видит пользователь.</li>
 *   <li>Пустые колонки справа от заголовков и полностью пустые строки не считаются данными.</li>
 *   <li>Файл открывается только на чтение: скачанный отчёт не меняется.</li>
 * </ul>
 */
public final class XlsxReader {

    private static final Locale LOCALE = Locale.forLanguageTag("ru");

    private XlsxReader() {
    }

    /** Первый лист, заголовки в первой строке. */
    public static XlsxTable read(Path file) {
        return read(file, null, 0);
    }

    /** @param sheetName имя листа; {@code null} — первый лист */
    public static XlsxTable read(Path file, String sheetName) {
        return read(file, sheetName, 0);
    }

    /**
     * @param sheetName      имя листа; {@code null} — первый лист
     * @param headerRowIndex номер строки заголовков с 0 — если над таблицей есть шапка отчёта
     */
    public static XlsxTable read(Path file, String sheetName, int headerRowIndex) {
        try (Workbook workbook = WorkbookFactory.create(file.toFile(), null, true)) {
            Sheet sheet = sheetName == null ? workbook.getSheetAt(0) : workbook.getSheet(sheetName);
            if (sheet == null) {
                throw new IllegalStateException("В файле " + file.getFileName() + " нет листа '" + sheetName + "'");
            }
            DataFormatter formatter = new DataFormatter(LOCALE);
            formatter.setUseCachedValuesForFormulaCells(true);

            Row headerRow = sheet.getRow(headerRowIndex);
            if (headerRow == null) {
                throw new IllegalStateException("Файл " + file.getFileName() + ", лист '" + sheet.getSheetName()
                        + "': нет строки заголовков с номером " + headerRowIndex);
            }
            List<String> headers = readHeaders(headerRow, formatter);

            List<List<Object>> rows = new ArrayList<>();
            for (int r = headerRowIndex + 1; r <= sheet.getLastRowNum(); r++) {
                List<Object> values = readRow(sheet.getRow(r), headers.size(), formatter);
                if (values.stream().anyMatch(v -> !((String) v).isBlank())) {
                    rows.add(values);
                }
            }
            return XlsxTable.of(headers, rows);
        } catch (IOException e) {
            throw new UncheckedIOException("Не удалось прочитать xlsx-файл " + file, e);
        }
    }

    /** Отформатированные, но пустые ячейки справа от заголовков отбрасываются. */
    private static List<String> readHeaders(Row headerRow, DataFormatter formatter) {
        List<String> headers = new ArrayList<>();
        for (int c = 0; c < headerRow.getLastCellNum(); c++) {
            headers.add(text(headerRow.getCell(c), formatter).trim());
        }
        while (!headers.isEmpty() && headers.get(headers.size() - 1).isEmpty()) {
            headers.remove(headers.size() - 1);
        }
        return headers;
    }

    private static List<Object> readRow(Row row, int width, DataFormatter formatter) {
        List<Object> values = new ArrayList<>(width);
        for (int c = 0; c < width; c++) {
            values.add(row == null ? "" : text(row.getCell(c), formatter));
        }
        return values;
    }

    private static String text(Cell cell, DataFormatter formatter) {
        return cell == null ? "" : formatter.formatCellValue(cell);
    }
}
