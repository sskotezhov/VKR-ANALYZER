package com.thesis.extractor.parser;

import com.thesis.extractor.extract.Extraction;
import com.thesis.extractor.extract.RuleBasedExtractor;
import com.thesis.extractor.model.ParsedDocument;
import com.thesis.extractor.strategy.AutoTitlePageStrategy;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.File;
import java.net.URL;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DocxDocumentParserTest {

    private File fixture() {
        URL url = getClass().getClassLoader().getResource("sample-title-table.docx");
        assertNotNull(url, "Не найден тестовый файл sample-title-table.docx");
        return new File(url.getFile());
    }

    @Test
    @DisplayName("Блок подписей свёрстан таблицей — поля всё равно извлекаются")
    void extractsFieldsFromTableLayout() throws Exception {
        ParsedDocument doc = new DocxDocumentParser().parse(fixture());
        String titlePage = new AutoTitlePageStrategy().extractTitlePageText(doc);

        Extraction e = RuleBasedExtractor.extract(titlePage);

        assertEquals("Разработка веб-сервиса для учёта студенческих практик", e.getWorkTitle());
        assertEquals("Соколов А.М.", e.getAuthorName());
        assertEquals("Никитина В.П.", e.getSupervisorName());
    }

    @Test
    @DisplayName("Разрыв страницы разделяет титульный лист и содержание")
    void splitsOnPageBreak() throws Exception {
        ParsedDocument doc = new DocxDocumentParser().parse(fixture());

        assertTrue(doc.getPages().size() >= 2,
                "Ожидалось минимум две страницы, получено: " + doc.getPages().size());
        assertTrue(doc.getPages().get(0).getText().contains("ВЫПУСКНАЯ КВАЛИФИКАЦИОННАЯ РАБОТА"));
        assertTrue(doc.getPages().get(1).getText().contains("СОДЕРЖАНИЕ"));
    }

    @Test
    @DisplayName("Автостратегия не принимает страницу с содержанием за титульную")
    void contentsPageIsNotChosen() throws Exception {
        ParsedDocument doc = new DocxDocumentParser().parse(fixture());
        String titlePage = new AutoTitlePageStrategy().extractTitlePageText(doc);

        assertTrue(titlePage.contains("Научный руководитель"));
        assertTrue(!titlePage.contains("Введение ... 3"));
    }
}
