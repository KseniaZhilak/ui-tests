package io.qa.ui.core.xlsx;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.DataFormat;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

import java.io.IOException;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Пишет {@link XlsxTable} в .xlsx: первая строка — заголовки, дальше данные.
 * Без побочных эффектов: куда класть файл и прикладывать ли его к отчёту, решает {@link XlsxFile}.
 *
 * <p>Типы ячеек: Number → число (BigDecimal сохраняет количество знаков после запятой в формате
 * ячейки), LocalDate/LocalDateTime → дата, Boolean → логическое, null → пустая ячейка,
 * всё остальное → текст через {@code toString()}.
 */
public final class XlsxWriter {

    public static final String DEFAULT_SHEET = "Лист1";

    /** Форматы ячеек в Excel-нотации; совпадают с форматом UI (см. UiFormats). */
    private static final String DATE_FORMAT = "dd.mm.yyyy";
    private static final String DATE_TIME_FORMAT = "dd.mm.yyyy hh:mm";

    /** Excel хранит числа как double: больше 15 значащих цифр он не сохраняет. */
    private static final int MAX_EXCEL_DIGITS = 15;

    private static final int MIN_COLUMN_WIDTH = 12;
    private static final int MAX_COLUMN_WIDTH = 255;

    private XlsxWriter() {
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
                int width = Math.min(MAX_COLUMN_WIDTH, Math.max(MIN_COLUMN_WIDTH, headers.get(i).length() + 4));
                sheet.setColumnWidth(i, width * 256);
            }

            List<List<Object>> rows = table.rows();
            for (int r = 0; r < rows.size(); r++) {
                Row row = sheet.createRow(r + 1);
                List<Object> values = rows.get(r);
                for (int c = 0; c < values.size(); c++) {
                    setValue(row, c, values.get(c), styles, headers.get(c));
                }
            }

            Path parent = target.toAbsolutePath().getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            try (OutputStream out = Files.newOutputStream(target)) {
                workbook.write(out);
            }
        } catch (IOException e) {
            throw new UncheckedIOException("Не удалось записать xlsx-файл " + target, e);
        }
    }

    private static void setValue(Row row, int column, Object value, Styles styles, String header) {
        if (value == null) {
            return; // пустая ячейка: удобно для проверки обязательных полей
        }
        Cell cell = row.createCell(column);
        if (value instanceof Number number) {
            cell.setCellValue(toExcelNumber(number, header));
            if (number instanceof BigDecimal decimal && decimal.scale() > 0) {
                cell.setCellStyle(styles.decimal(decimal.scale()));
            }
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

    /**
     * Fail fast вместо тихой порчи данных: ИНН, номер счёта и т.п. в числовой ячейке
     * Excel округлит. Такие значения колонка должна отдавать строкой.
     */
    private static double toExcelNumber(Number number, String header) {
        BigDecimal exact = null;
        if (number instanceof BigDecimal decimal) {
            exact = decimal;
        } else if (number instanceof BigInteger integer) {
            exact = new BigDecimal(integer);
        } else if (number instanceof Long l) {
            exact = BigDecimal.valueOf(l);
        }
        if (exact != null && exact.stripTrailingZeros().precision() > MAX_EXCEL_DIGITS) {
            throw new IllegalArgumentException("Колонка '" + header + "': число " + exact.toPlainString()
                    + " длиннее " + MAX_EXCEL_DIGITS + " цифр, Excel его округлит. "
                    + "Идентификаторы (ИНН, счета, номера) передавайте строкой.");
        }
        return number.doubleValue();
    }

    /** Стили создаются один раз на книгу: в xlsx их число ограничено (~64 000). */
    private static final class Styles {

        private final Workbook workbook;
        private final DataFormat format;
        private final CellStyle header;
        private final CellStyle date;
        private final CellStyle dateTime;
        private final Map<Integer, CellStyle> decimals = new HashMap<>();

        private Styles(Workbook workbook) {
            this.workbook = workbook;
            this.format = workbook.createDataFormat();

            Font bold = workbook.createFont();
            bold.setBold(true);
            header = workbook.createCellStyle();
            header.setFont(bold);

            date = withFormat(DATE_FORMAT);
            dateTime = withFormat(DATE_TIME_FORMAT);
        }

        /** 2 → "0.00": в Excel видно «1000,00», а не «1000». */
        private CellStyle decimal(int scale) {
            return decimals.computeIfAbsent(scale, s -> withFormat("0." + "0".repeat(s)));
        }

        private CellStyle withFormat(String pattern) {
            CellStyle style = workbook.createCellStyle();
            style.setDataFormat(format.getFormat(pattern));
            return style;
        }
    }
}
