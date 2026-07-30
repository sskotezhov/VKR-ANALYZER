package com.thesis.extractor.parser;

import com.thesis.extractor.model.DocumentPage;
import com.thesis.extractor.model.ParsedDocument;
import com.thesis.extractor.util.Diagnostics;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.apache.pdfbox.text.PDFTextStripper;

import java.io.File;
import java.io.IOException;

public class PdfDocumentParser implements DocumentParser {

    /**
     * Титульный лист не бывает дальше третьей страницы, а разбор всех 60+ страниц
     * ВКР — самая дорогая часть пакетного прогона. Читаем только начало.
     */
    private static final int MAX_PAGES = 3;

    /** 300 dpi — обычный компромисс для OCR: ниже теряются засечки, выше растёт время. */
    private static final int OCR_DPI = 300;

    /**
     * Длина непрерывной последовательности букв, при превышении которой текст
     * считается извлечённым с потерей пробелов.
     * <p>
     * Самые длинные слова русского языка не достигают 30 букв, поэтому
     * последовательность такой длины означает слипшиеся слова.
     */
    private static final int MAX_PLAUSIBLE_WORD = 30;

    /**
     * Порог расстояния между глифами для вставки пробела при повторном
     * извлечении. Значение ниже стандартного (0,5): пробел вставляется при
     * меньшем зазоре, то есть пробелов распознаётся больше.
     */
    private static final float NARROW_SPACING_TOLERANCE = 0.15f;

    /**
     * Доля средней ширины символа, учитываемая при оценке зазора.
     * Значение ниже стандартного (0,3) по той же причине.
     */
    private static final float NARROW_CHAR_TOLERANCE = 0.1f;

    private final int maxPages;

    public PdfDocumentParser() {
        this(MAX_PAGES);
    }

    public PdfDocumentParser(int maxPages) {
        this.maxPages = Math.max(1, maxPages);
    }

    @Override
    public boolean supports(File file) {
        return file.getName().toLowerCase().endsWith(".pdf");
    }

    /**
     * Обнаруживает потерю пробелов при извлечении текста.
     * <p>
     * Пробел между словами задаётся расстоянием между глифами, а не отдельным
     * символом. Если шрифт документа задаёт малые межсловные расстояния,
     * стандартный порог их не распознаёт и слова слипаются.
     *
     * @param text извлечённый текст страницы
     * @return {@code true}, если найдена недопустимо длинная цепочка букв
     */
    private boolean hasLostSpaces(String text) {
        if (text == null || text.isBlank()) return false;

        int run = 0;
        for (int i = 0; i < text.length(); i++) {
            if (Character.isLetter(text.charAt(i))) {
                if (++run > MAX_PLAUSIBLE_WORD) return true;
            } else {
                run = 0;
            }
        }
        return false;
    }

    /**
     * Повторно извлекает текст страницы с увеличенным порогом распознавания
     * пробелов.
     *
     * @return текст с большим числом слов из двух вариантов
     */
    private String retryWithWiderSpacing(PDDocument document, int pageNumber, String original)
            throws IOException {
        PDFTextStripper narrow = new PDFTextStripper();
        narrow.setSpacingTolerance(NARROW_SPACING_TOLERANCE);
        narrow.setAverageCharTolerance(NARROW_CHAR_TOLERANCE);
        narrow.setStartPage(pageNumber);
        narrow.setEndPage(pageNumber);

        String retried = narrow.getText(document);
        if (hasLostSpaces(retried) && countWords(retried) <= countWords(original)) {
            return original;
        }
        Diagnostics.info("[PDF] стр. %d извлечена повторно с увеличенным порогом пробелов",
                pageNumber);
        return retried;
    }

    private int countWords(String text) {
        return text == null || text.isBlank() ? 0 : text.trim().split("\\s+").length;
    }

    @Override
    public ParsedDocument parse(File file) throws Exception {
        try (PDDocument pdDoc = Loader.loadPDF(file)) {
            ParsedDocument doc = new ParsedDocument(file.getName());
            // Без сортировки по позиции: на титульнике блоки «Научный руководитель»
            // и «Выполнил» часто стоят в две колонки, и сортировка склеивает их
            // построчно — роль и чужое ФИО оказываются на одной строке.
            // Порядок содержимого страницы сохраняет колонки отдельными блоками.
            PDFTextStripper stripper = new PDFTextStripper();

            PDFRenderer renderer = null;
            int total = Math.min(pdDoc.getNumberOfPages(), maxPages);
            for (int i = 1; i <= total; i++) {
                stripper.setStartPage(i);
                stripper.setEndPage(i);
                String text = stripper.getText(pdDoc);

                if (hasLostSpaces(text)) {
                    text = retryWithWiderSpacing(pdDoc, i, text);
                }

                // Скан без текстового слоя: страница есть, а извлекать нечего.
                // Отправляем её в OCR, если движок доступен.
                if (text.isBlank() && TesseractOcr.isAvailable()) {
                    if (renderer == null) renderer = new PDFRenderer(pdDoc);
                    text = TesseractOcr.recognize(renderer.renderImageWithDPI(i - 1, OCR_DPI));
                    if (!text.isBlank()) {
                        Diagnostics.info("[OCR] распознана стр. %d файла %s", i, file.getName());
                    }
                }
                doc.addPage(new DocumentPage(i, text));
            }
            return doc;
        }
    }
}
