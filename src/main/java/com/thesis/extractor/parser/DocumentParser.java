package com.thesis.extractor.parser;

import com.thesis.extractor.model.ParsedDocument;
import java.io.File;

public interface DocumentParser {
    boolean supports(File file);
    ParsedDocument parse(File file) throws Exception;
}