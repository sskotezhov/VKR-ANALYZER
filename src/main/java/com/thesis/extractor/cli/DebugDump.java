package com.thesis.extractor.cli;

import com.thesis.extractor.extract.Fio;
import com.thesis.extractor.extract.FioFinder;
import com.thesis.extractor.extract.RoleAnchor;
import com.thesis.extractor.extract.TextNormalizer;
import com.thesis.extractor.model.ParsedDocument;
import com.thesis.extractor.parser.DocumentParser;
import com.thesis.extractor.parser.DocxDocumentParser;
import com.thesis.extractor.parser.PdfDocumentParser;
import com.thesis.extractor.strategy.TitlePageStrategy;

import java.io.File;
import java.io.PrintStream;
import java.util.List;

/**
 * Диагностика для настройки правил под новый шаблон титульного листа.
 * Показывает ровно то, что видит движок: текст после нормализации,
 * найденные ролевые якоря и найденные ФИО с позициями.
 */
final class DebugDump {

    private static final List<DocumentParser> PARSERS =
            List.of(new PdfDocumentParser(), new DocxDocumentParser());

    private DebugDump() {
    }

    static void print(PrintStream out, List<File> files, TitlePageStrategy strategy) {
        for (File file : files) {
            out.println();
            out.println("═══ " + file.getName());

            String raw = titlePageText(file, strategy);
            if (raw == null) {
                out.println("  не удалось разобрать файл");
                continue;
            }

            String text = TextNormalizer.normalizeTitlePage(raw);
            out.println("─── Текст титульного листа после нормализации ───");
            out.println(text);

            out.println("─── Ролевые якоря ───");
            List<RoleAnchor> anchors = RoleAnchor.findAll(text);
            if (anchors.isEmpty()) out.println("  (ни одного — правила ролей не сработают)");
            for (RoleAnchor a : anchors) {
                out.printf("  %5d..%-5d %-14s «%s»%n", a.start(), a.end(), a.role(), a.matched());
            }

            out.println("─── Найденные ФИО ───");
            List<Fio> people = FioFinder.findAll(text);
            if (people.isEmpty()) out.println("  (ни одного)");
            for (Fio f : people) {
                out.printf("  %5d..%-5d %-28s исходник: «%s»%n",
                        f.start(), f.end(), f.canonical(), f.raw());
            }
        }
        out.println();
    }

    private static String titlePageText(File file, TitlePageStrategy strategy) {
        for (DocumentParser parser : PARSERS) {
            if (!parser.supports(file)) continue;
            try {
                ParsedDocument doc = parser.parse(file);
                return strategy.extractTitlePageText(doc);
            } catch (Exception e) {
                return null;
            }
        }
        return null;
    }
}
