package com.thesis.extractor.cli;

import com.thesis.extractor.llm.LlmFieldFiller;
import com.thesis.extractor.llm.ModelManager;
import com.thesis.extractor.llm.OnnxLLM;
import com.thesis.extractor.model.ExtractionResult;
import com.thesis.extractor.service.BatchProcessor;
import com.thesis.extractor.service.CsvExporter;
import com.thesis.extractor.service.XlsxExporter;
import com.thesis.extractor.service.HybridExtractor;
import com.thesis.extractor.strategy.AutoTitlePageStrategy;
import com.thesis.extractor.strategy.NthPageStrategy;
import com.thesis.extractor.strategy.TitlePageStrategy;
import com.thesis.extractor.util.Diagnostics;

import java.io.File;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * Пакетный запуск без графического интерфейса.
 */
public final class CliRunner {

    private CliRunner() {
    }

    public static void main(String[] args) {
        // Иначе кириллица в консоли Windows превращается в вопросительные знаки
        PrintStream out = new PrintStream(System.out, true, StandardCharsets.UTF_8);
        System.setOut(out);
        System.setErr(new PrintStream(System.err, true, StandardCharsets.UTF_8));

        if (args.length == 0 || hasFlag(args, "--help") || hasFlag(args, "-h")) {
            printUsage(out);
            return;
        }

        String dirArg = valueOf(args, "--dir");
        if (dirArg == null) {
            out.println("Не указана папка с работами: --dir <папка>");
            printUsage(out);
            System.exit(2);
            return;
        }

        File directory = new File(dirArg);
        if (!directory.isDirectory()) {
            out.println("Папка не найдена: " + directory.getAbsolutePath());
            System.exit(2);
            return;
        }

        String outArg = valueOf(args, "--out");
        File csv = new File(outArg == null ? "results.csv" : outArg);

        boolean recursive = hasFlag(args, "--recursive");
        boolean useLlm = hasFlag(args, "--llm");
        boolean gpu = hasFlag(args, "--gpu");
        boolean verbose = hasFlag(args, "--verbose");
        boolean diagnostics = verbose || hasFlag(args, "--debug");
        Diagnostics.setEnabled(diagnostics);

        // Библиотеки разбора документов сообщают о дефектах отдельных файлов
        // через журнал. Сведения о неразобранных документах приводятся
        // в столбцах «Статус» и «Комментарий», поэтому в обычном режиме
        // журнал отключается. Свойство читается при инициализации slf4j,
        // то есть до первого обращения к PDFBox и POI.
        System.setProperty("org.slf4j.simpleLogger.defaultLogLevel",
                diagnostics ? "warn" : "off");
        int threads = intValue(args, "--threads", Runtime.getRuntime().availableProcessors());

        String modelPath = valueOf(args, "--model");

        TitlePageStrategy strategy = resolveStrategy(valueOf(args, "--page"));
        out.println("Стратегия: " + strategy.getDisplayName());

        try (HybridExtractor extractor = buildExtractor(useLlm, gpu, modelPath, out);
             BatchProcessor processor = new BatchProcessor(strategy, extractor, threads)) {

            List<File> files = processor.findDocuments(directory, recursive);
            if (files.isEmpty()) {
                out.println("В папке нет файлов .pdf или .docx: " + directory.getAbsolutePath());
                System.exit(1);
                return;
            }
            out.println("Найдено файлов: " + files.size());

            if (hasFlag(args, "--debug")) {
                DebugDump.print(out, files, strategy);
            }

            long startedAt = System.currentTimeMillis();
            List<ExtractionResult> results = processor.process(files,
                    progress -> out.printf("\rОбработано: %.0f%%   ", progress * 100));
            out.println();

            export(results, csv);

            printSummary(out, results, System.currentTimeMillis() - startedAt, csv, verbose);
            System.exit(anyUsable(results) ? 0 : 1);

        } catch (Exception e) {
            out.println("Ошибка: " + e.getClass().getSimpleName() + ": " + e.getMessage());
            if (verbose) e.printStackTrace();
            System.exit(3);
        }
    }

    private static HybridExtractor buildExtractor(boolean useLlm, boolean gpu,
                                                  String modelPath, PrintStream out) {
        if (!useLlm) {
            out.println("Режим: извлечение по правилам");
            return new HybridExtractor();
        }

        ModelManager models = new ModelManager(modelPath);
        if (!models.isModelAvailable()) {
            out.println("Модель не найдена (искали в: " + models.describeSearchPaths() + ")");
            out.println("Продолжаю только на правилах.");
            return new HybridExtractor();
        }

        try {
            out.println("Режим: правила + LLM, модель " + models.getModelPath());
            OnnxLLM llm = new OnnxLLM(models.getModelPath(), models.getTokenizerPath(), 64, gpu);
            return new HybridExtractor(new LlmFieldFiller(llm));
        } catch (Exception e) {
            out.println("Не удалось загрузить модель (" + e.getMessage() + "), продолжаю на правилах.");
            return new HybridExtractor();
        }
    }

    /**
     * Выгружает результаты в формате, определяемом расширением файла.
     * Для расширения {@code .xlsx} применяется книга Excel, иначе — CSV.
     */
    private static void export(List<ExtractionResult> results, File target) throws IOException {
        if (target.getName().toLowerCase().endsWith(".xlsx")) {
            new XlsxExporter().export(results, target);
        } else {
            new CsvExporter().export(results, target);
        }
    }

    private static TitlePageStrategy resolveStrategy(String page) {
        if (page == null || page.isBlank() || page.equalsIgnoreCase("auto")) {
            return new AutoTitlePageStrategy();
        }
        try {
            return new NthPageStrategy(Integer.parseInt(page.trim()));
        } catch (NumberFormatException e) {
            return new AutoTitlePageStrategy();
        }
    }

    private static void printSummary(PrintStream out, List<ExtractionResult> results,
                                     long totalMs, File csv, boolean verbose) {
        long success = results.stream().filter(r -> "SUCCESS".equals(r.getStatus())).count();
        long partial = results.stream().filter(r -> "PARTIAL".equals(r.getStatus())).count();
        long failed = results.size() - success - partial;

        if (verbose) {
            out.println();
            for (ExtractionResult r : results) {
                out.println("── " + r.getFileName() + "  [" + r.getStatus() + ", " + r.getMethod() + "]");
                out.println("   Название:     " + orDash(r.getWorkTitle()));
                out.println("   Автор:        " + orDash(r.getAuthorName()));
                out.println("   Руководитель: " + orDash(r.getSupervisorName()));
                out.println("   Должность:    " + orDash(r.getSupervisorPosition()));
                if (!r.getErrorMessage().isBlank()) {
                    out.println("   ! " + r.getErrorMessage());
                }
            }
        }

        out.println();
        out.printf("Полностью: %d   Частично: %d   Не удалось: %d   из %d%n",
                success, partial, failed, results.size());
        out.printf("Время: %.1f с (%.0f мс на файл)%n",
                totalMs / 1000.0, (double) totalMs / Math.max(1, results.size()));
        out.println("Таблица: " + csv.getAbsolutePath());
    }

    private static boolean anyUsable(List<ExtractionResult> results) {
        return results.stream().anyMatch(r -> !"ERROR".equals(r.getStatus()));
    }

    private static String orDash(String s) {
        return s == null || s.isBlank() ? "—" : s;
    }

    private static boolean hasFlag(String[] args, String flag) {
        for (String a : args) {
            if (a.equalsIgnoreCase(flag)) return true;
        }
        return false;
    }

    /** Поддерживает обе формы: {@code --dir VKP} и {@code --dir=VKP}. */
    private static String valueOf(String[] args, String key) {
        for (int i = 0; i < args.length; i++) {
            if (args[i].equalsIgnoreCase(key) && i + 1 < args.length) return args[i + 1];
            if (args[i].toLowerCase().startsWith(key.toLowerCase() + "=")) {
                return args[i].substring(key.length() + 1);
            }
        }
        return null;
    }

    private static int intValue(String[] args, String key, int fallback) {
        String v = valueOf(args, key);
        if (v == null) return fallback;
        try {
            return Integer.parseInt(v.trim());
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    private static void printUsage(PrintStream out) {
        out.println("""
                Извлечение полей титульного листа ВКР (название, автор, руководитель).

                Использование:
                  java -jar extractor-1.0.0.jar --dir <папка> [--out results.csv] [опции]

                Опции:
                  --dir <папка>      папка с файлами .pdf и .docx (обязательно)
                  --out <файл>       итоговая таблица (по умолчанию results.csv);
                                     формат определяется расширением: .xlsx или .csv
                  --recursive        обходить вложенные папки
                  --page <n|auto>    какая страница — титульная (по умолчанию auto)
                  --threads <n>      число потоков разбора (по умолчанию — по числу ядер)
                  --llm              заполнять незаполненные поля языковой моделью
                  --model <путь>     каталог модели или файл .onnx
                  --gpu              использовать GPU для языковой модели
                  --verbose          выводить результат по каждому файлу и диагностику
                  --debug            показать распознанный текст, ролевые якоря и ФИО
                                     (нужно, когда правила не сработали на новом шаблоне)
                  --help             эта справка

                Примеры:
                  java -jar extractor-1.0.0.jar --dir VKP --verbose
                  java -jar extractor-1.0.0.jar --dir C:\\work\\vkr --recursive --out svod.csv
                """);
    }
}
