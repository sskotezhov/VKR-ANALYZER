package com.thesis.extractor.model;

import java.util.ArrayList;
import java.util.List;

public class ParsedDocument {
    private final String fileName;
    private final List<DocumentPage> pages = new ArrayList<>();

    public ParsedDocument(String fileName) {
        this.fileName = fileName;
    }

    public String getFileName() {
        return fileName;
    }

    public List<DocumentPage> getPages() {
        return pages;
    }

    public void addPage(DocumentPage page) {
        pages.add(page);
    }
}