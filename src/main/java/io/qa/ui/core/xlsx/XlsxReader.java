package io.qa.ui.core.xlsx;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.FormulaEvaluator;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Читает лист .xlsx в {@link XlsxTable}: первая строка — заголовки, значения — текст ячейки
 * в том виде, в каком его показывает Excel (дата «15.01.2026», число по формату ячейки).
 * Полностью пустые строки (часто остаются в конце отчётов) пропускаются.
 */
public final class XlsxReader {

    private static final Locale LOCALE = Locale.forLanguageTag("ru");

    private XlsxReader() {
    }

    public static XlsxTable read(Path file) {
        return read(file, null);
    }

    /** @param sheetName имя листа; {@code null} — первый лист */
    public static XlsxTable read(Path file, String sheetName) {
        try (InputStream in = Files.newInputStream(file); Workbook workbook = WorkbookFactory.create(in)) {
            Sheet sheet = sheetName == null ? workbook.getSheetAt(0) : workbook.getSheet(sheetName);
            if (sheet == null) {
                throw new IllegalStateException("В файле " + file.getFileName() + " нет листа '" + sheetName + "'");
            }
            DataFormatter formatter = new DataFormatter(LOCALE);
            FormulaEvaluator evaluator = workbook.getCreationHelper().createFormulaEvaluator();

            Row headerRow = sheet.getRow(sheet.getFirstRowNum());
            if (headerRow == null) {
                throw new IllegalStateException("Файл " + file.getFileName() + ": лист пустой, нет строки заголовков");
            }
            List<String> headers = new ArrayList<>();
            for (int c = 0; c < headerRow.getLastCellNum(); c++) {
                headers.add(text(headerRow.getCell(c), formatter, evaluator).trim());
            }

            List<List<Object>> rows = new ArrayList<>();
            for (int r = headerRow.getRowNum() + 1; r <= sheet.getLastRowNum(); r++) {
                List<Object> values = readRow(sheet.getRow(r), headers.size(), formatter, evaluator);
                if (values.stream().anyMatch(v -> !((String) v).isBlank())) {
                    rows.add(values);
                }
            }
            return XlsxTable.of(headers, rows);
        } catch (IOException e) {
            throw new UncheckedIOException("Не удалось прочитать xlsx-файл " + file, e);
        }
    }

    private static List<Object> readRow(Row row, int width, DataFormatter formatter, FormulaEvaluator evaluator) {
        List<Object> values = new ArrayList<>(width);
        for (int c = 0; c < width; c++) {
            values.add(row == null ? "" : text(row.getCell(c), formatter, evaluator));
        }
        return values;
    }

    private static String text(Cell cell, DataFormatter formatter, FormulaEvaluator evaluator) {
        return cell == null ? "" : formatter.formatCellValue(cell, evaluator);
    }
}
