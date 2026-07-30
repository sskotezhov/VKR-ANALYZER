package com.thesis.extractor.parser;

import com.thesis.extractor.model.DocumentPage;
import com.thesis.extractor.model.ParsedDocument;
import org.apache.poi.xwpf.usermodel.IBodyElement;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFParagraph;
import org.apache.poi.xwpf.usermodel.XWPFRun;
import org.apache.poi.xwpf.usermodel.XWPFTable;
import org.apache.poi.xwpf.usermodel.XWPFTableCell;
import org.apache.poi.xwpf.usermodel.XWPFTableRow;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.STBrType;

import java.io.File;
import java.io.FileInputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * Разбор DOCX с разбивкой по страницам.
 * <p>
 * Важно обходить не только параграфы, но и таблицы: в большинстве шаблонов ВКР
 * блок «Выполнил / Научный руководитель» свёрстан именно таблицей, и
 * {@code XWPFDocument.getParagraphs()} его просто не видит.
 */
public class DocxDocumentParser implements DocumentParser {

    /** Ограничение на случай документа без единого явного разрыва страницы. */
    private static final int MAX_PARAGRAPHS_PER_PAGE = 90;
    private static final int MAX_PAGES = 3;

    @Override
    public boolean supports(File file) {
        String name = file.getName().toLowerCase();
        return name.endsWith(".docx");
    }

    @Override
    public ParsedDocument parse(File file) throws Exception {
        try (FileInputStream fis = new FileInputStream(file);
             XWPFDocument docx = new XWPFDocument(fis)) {

            ParsedDocument doc = new ParsedDocument(file.getName());

            List<StringBuilder> pages = new ArrayList<>();
            pages.add(new StringBuilder());
            int paragraphsOnPage = 0;

            for (IBodyElement element : docx.getBodyElements()) {
                if (pages.size() > MAX_PAGES) break;

                if (element instanceof XWPFParagraph para) {
                    StringBuilder current = pages.get(pages.size() - 1);
                    current.append(para.getText()).append('\n');
                    paragraphsOnPage++;

                    if (hasPageBreak(para) || paragraphsOnPage >= MAX_PARAGRAPHS_PER_PAGE) {
                        pages.add(new StringBuilder());
                        paragraphsOnPage = 0;
                    }
                } else if (element instanceof XWPFTable table) {
                    pages.get(pages.size() - 1).append(renderTable(table));
                }
            }

            for (int i = 0; i < pages.size() && i < MAX_PAGES; i++) {
                doc.addPage(new DocumentPage(i + 1, pages.get(i).toString()));
            }
            return doc;
        }
    }

    /**
     * Ячейки склеиваем построчно и разделяем переводом строки, а не табом:
     * ролевой якорь и ФИО почти всегда лежат в соседних ячейках одной строки,
     * и для поиска «ближайшего заголовка слева» порядок обхода важнее вёрстки.
     */
    private String renderTable(XWPFTable table) {
        StringBuilder sb = new StringBuilder();
        for (XWPFTableRow row : table.getRows()) {
            for (XWPFTableCell cell : row.getTableCells()) {
                for (XWPFParagraph para : cell.getParagraphs()) {
                    String text = para.getText();
                    if (!text.isBlank()) sb.append(text.trim()).append('\n');
                }
            }
        }
        return sb.toString();
    }

    private boolean hasPageBreak(XWPFParagraph para) {
        if (para.isPageBreak()) return true;
        for (XWPFRun run : para.getRuns()) {
            if (run.text().indexOf('\f') >= 0) return true;
            var ctr = run.getCTR();
            for (int i = 0; i < ctr.sizeOfBrArray(); i++) {
                var br = ctr.getBrArray(i);
                if (br.getType() == STBrType.PAGE) return true;
            }
        }
        return false;
    }
}
