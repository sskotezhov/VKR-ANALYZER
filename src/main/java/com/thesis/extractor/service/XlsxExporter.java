package com.thesis.extractor.service;

import com.thesis.extractor.model.ExtractionResult;
import org.apache.poi.ss.usermodel.BorderStyle;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.HorizontalAlignment;
import org.apache.poi.ss.usermodel.IndexedColors;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.VerticalAlignment;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.util.List;

/**
 * Выгрузка результатов обработки в файл формата XLSX.
 * <p>
 * В отличие от CSV, формат хранит сведения о кодировке в самом файле, поэтому
 * не требует маркера порядка байтов и не зависит от региональных настроек
 * при открытии.
 */
public class XlsxExporter {

    private static final String SHEET_NAME = "Результаты";

    /** Ширина столбца задаётся в 1/256 доли знака. */
    private static final int WIDTH_UNIT = 256;

    public void export(List<ExtractionResult> results, File target) throws IOException {
        try (XSSFWorkbook workbook = new XSSFWorkbook();
             OutputStream out = Files.newOutputStream(target.toPath())) {

            Sheet sheet = workbook.createSheet(SHEET_NAME);
            CellStyle headerStyle = createHeaderStyle(workbook);
            CellStyle bodyStyle = createBodyStyle(workbook);

            writeHeader(sheet, headerStyle);
            writeRows(sheet, results, bodyStyle);
            applyLayout(sheet, results.size());

            workbook.write(out);
        }
    }

    private void writeHeader(Sheet sheet, CellStyle style) {
        Row row = sheet.createRow(0);
        for (int i = 0; i < ResultColumns.HEADERS.length; i++) {
            Cell cell = row.createCell(i);
            cell.setCellValue(ResultColumns.HEADERS[i]);
            cell.setCellStyle(style);
        }
    }

    private void writeRows(Sheet sheet, List<ExtractionResult> results, CellStyle style) {
        for (int i = 0; i < results.size(); i++) {
            Row row = sheet.createRow(i + 1);
            String[] values = ResultColumns.valuesOf(results.get(i));

            for (int c = 0; c < values.length; c++) {
                Cell cell = row.createCell(c);
                cell.setCellStyle(style);
                cell.setCellValue(values[c]);
            }
        }
    }

    /** Закрепляет заголовок, включает отбор по столбцам и задаёт их ширину. */
    private void applyLayout(Sheet sheet, int rowCount) {
        sheet.createFreezePane(0, 1);

        if (rowCount > 0) {
            sheet.setAutoFilter(new CellRangeAddress(
                    0, rowCount, 0, ResultColumns.HEADERS.length - 1));
        }
        for (int i = 0; i < ResultColumns.WIDTHS.length; i++) {
            sheet.setColumnWidth(i, ResultColumns.WIDTHS[i] * WIDTH_UNIT);
        }
    }

    private CellStyle createHeaderStyle(XSSFWorkbook workbook) {
        Font font = workbook.createFont();
        font.setBold(true);

        CellStyle style = workbook.createCellStyle();
        style.setFont(font);
        style.setFillForegroundColor(IndexedColors.GREY_25_PERCENT.getIndex());
        style.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        style.setBorderBottom(BorderStyle.THIN);
        style.setAlignment(HorizontalAlignment.CENTER);
        style.setVerticalAlignment(VerticalAlignment.CENTER);
        style.setWrapText(true);
        return style;
    }

    private CellStyle createBodyStyle(XSSFWorkbook workbook) {
        CellStyle style = workbook.createCellStyle();
        style.setVerticalAlignment(VerticalAlignment.TOP);
        style.setWrapText(true);
        return style;
    }
}
