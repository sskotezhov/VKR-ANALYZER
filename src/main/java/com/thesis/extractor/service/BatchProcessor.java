package com.thesis.extractor.service;

import com.thesis.extractor.model.ExtractionResult;
import com.thesis.extractor.model.ParsedDocument;
import com.thesis.extractor.parser.DocumentParser;
import com.thesis.extractor.parser.DocxDocumentParser;
import com.thesis.extractor.parser.PdfDocumentParser;
import com.thesis.extractor.strategy.TitlePageStrategy;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.Consumer;
import java.util.stream.Stream;

/**
 * Пакетная обработка набора документов.
 * <p>
 * Перечень документов задаётся явно либо формируется обходом каталога
 * методом {@link #findDocuments(File, boolean)}. Разбор выполняется
 * параллельно; при подключённой языковой модели число потоков ограничивается
 * одним, поскольку генерация синхронизирована на общей сессии.
 */
public class BatchProcessor implements AutoCloseable {

    private final List<DocumentParser> parsers = List.of(
            new PdfDocumentParser(),
            new DocxDocumentParser()
    );

    private final TitlePageStrategy strategy;
    private final HybridExtractor extractor;
    private final ExecutorService executor;

    public BatchProcessor(TitlePageStrategy strategy, HybridExtractor extractor, int threads) {
        this.strategy = strategy;
        this.extractor = extractor;
        // При включённой LLM параллелить бессмысленно: генерация синхронизирована
        // на одной сессии ORT, а лишние потоки только съедят память под парсинг.
        int actual = extractor.isLlmEnabled() ? 1 : Math.max(1, threads);
        this.executor = Executors.newFixedThreadPool(actual);
    }

    /**
     * Формирует перечень документов поддерживаемых форматов в каталоге.
     *
     * @param directory каталог с документами
     * @param recursive обходить ли вложенные каталоги
     * @return документы, упорядоченные по имени
     * @throws IOException при ошибке чтения каталога
     */
    public List<File> findDocuments(File directory, boolean recursive) throws IOException {
        Path root = directory.toPath();
        try (Stream<Path> walk = recursive ? Files.walk(root) : Files.list(root)) {
            return walk.filter(Files::isRegularFile)
                    .map(Path::toFile)
                    .filter(this::isSupported)
                    .sorted(Comparator.comparing(File::getName, String.CASE_INSENSITIVE_ORDER))
                    .toList();
        }
    }

    private boolean isSupported(File file) {
        for (DocumentParser p : parsers) {
            if (p.supports(file)) return true;
        }
        return false;
    }

    /**
     * @param progressCallback вызывается с долей выполненного (0..1) после каждого файла
     */
    public List<ExtractionResult> process(List<File> files, Consumer<Double> progressCallback) {
        if (files.isEmpty()) return List.of();

        List<Future<ExtractionResult>> futures = new ArrayList<>(files.size());
        for (File file : files) {
            futures.add(executor.submit((Callable<ExtractionResult>) () -> processSingle(file)));
        }

        List<ExtractionResult> results = new ArrayList<>(files.size());
        for (int i = 0; i < futures.size(); i++) {
            try {
                results.add(futures.get(i).get());
            } catch (Exception e) {
                Throwable cause = e.getCause() == null ? e : e.getCause();
                results.add(ExtractionResult.error(files.get(i).getName(), String.valueOf(cause.getMessage())));
            }
            if (progressCallback != null) {
                progressCallback.accept((i + 1.0) / futures.size());
            }
        }
        return results;
    }

    public List<ExtractionResult> processDirectory(File directory, boolean recursive,
                                                   Consumer<Double> progressCallback) throws IOException {
        return process(findDocuments(directory, recursive), progressCallback);
    }

    private ExtractionResult processSingle(File file) {
        for (DocumentParser parser : parsers) {
            if (!parser.supports(file)) continue;
            try {
                ParsedDocument doc = parser.parse(file);
                String titleText = strategy.extractTitlePageText(doc);
                return extractor.extract(titleText, file.getName());
            } catch (Exception e) {
                return ExtractionResult.error(file.getName(),
                        e.getClass().getSimpleName() + ": " + e.getMessage());
            }
        }
        return ExtractionResult.error(file.getName(), "Формат не поддерживается");
    }

    @Override
    public void close() {
        executor.shutdown();
    }

    public void shutdown() {
        close();
    }
}
