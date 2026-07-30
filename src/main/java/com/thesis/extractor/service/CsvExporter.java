package com.thesis.extractor.service;

import com.thesis.extractor.model.ExtractionResult;

import java.io.BufferedWriter;
import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;

/**
 * Выгрузка результатов обработки в файл формата CSV.
 * <p>
 * В качестве разделителя используется точка с запятой, в начало файла
 * записывается маркер порядка байтов. Без соблюдения этих условий локализованные
 * версии Microsoft Excel открывают файл в кодировке, отличной от UTF-8, и
 * размещают всю строку в одном столбце. Значения, содержащие разделитель,
 * заключаются в кавычки; замена разделителя на иной символ не производится,
 * поскольку приводит к искажению наименований работ.
 */
public class CsvExporter {

    private static final char SEPARATOR = ';';

    public void export(List<ExtractionResult> results, File target) throws IOException {
        try (OutputStream os = Files.newOutputStream(target.toPath());
             BufferedWriter w = new BufferedWriter(new OutputStreamWriter(os, StandardCharsets.UTF_8))) {

            w.write('﻿');
            writeRow(w, ResultColumns.HEADERS);

            for (ExtractionResult r : results) {
                writeRow(w, ResultColumns.valuesOf(r));
            }
        }
    }

    private void writeRow(BufferedWriter w, String[] cells) throws IOException {
        for (int i = 0; i < cells.length; i++) {
            if (i > 0) w.write(SEPARATOR);
            w.write(escape(cells[i]));
        }
        w.write("\r\n");
    }

    private String escape(String value) {
        if (value == null || value.isEmpty()) return "";
        String v = value.replace('\n', ' ').replace('\r', ' ').trim();
        if (v.indexOf(SEPARATOR) >= 0 || v.indexOf('"') >= 0) {
            return '"' + v.replace("\"", "\"\"") + '"';
        }
        return v;
    }
}
