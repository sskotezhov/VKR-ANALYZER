package com.thesis.extractor.strategy;

import com.thesis.extractor.model.ParsedDocument;

public class NthPageStrategy implements TitlePageStrategy {
    private final int targetPage;

    public NthPageStrategy(int targetPage) {
        this.targetPage = targetPage;
    }

    @Override
    public String extractTitlePageText(ParsedDocument document) {
        return document.getPages().stream()
                .filter(p -> p.getNumber() == targetPage)
                .findFirst()
                .map(p -> p.getText().trim())
                .orElse("");
    }

    @Override
    public String getDisplayName() {
        return "Страница №" + targetPage;
    }

    @Override
    public String getDescription() {
        return "Извлекает текст указанной страницы как титульный лист.";
    }
}