package com.thesis.extractor.strategy;

import com.thesis.extractor.model.ParsedDocument;

/**
 * Абстрактный алгоритм идентификации титульного листа.
 */
public interface TitlePageStrategy {
    String extractTitlePageText(ParsedDocument document);
    String getDisplayName();
    String getDescription();
}