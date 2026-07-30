package com.thesis.extractor.parser;

import com.thesis.extractor.util.AppPaths;
import com.thesis.extractor.util.Diagnostics;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * Оптическое распознавание текста средствами внешней программы Tesseract.
 * <p>
 * Подключение выполняется по факту наличия программы в системе. При её
 * отсутствии разбор документа продолжается без распознавания, а документ
 * помечается как не содержащий текстового слоя. Tesseract не выделен
 * в обязательную зависимость, поскольку требуется для незначительной доли
 * документов и устанавливается на уровне операционной системы.
 */
public final class TesseractOcr {

    /** Языки титульных листов ВКР: русский и английский вперемешку. */
    private static final String LANGUAGES = "rus+eng";

    /** OCR медленный, а титульный лист один — ограничиваем время на страницу. */
    private static final int TIMEOUT_SECONDS = 120;

    private static final List<String> CANDIDATES = List.of(
            "tesseract",
            System.getenv("ProgramFiles") + "\\Tesseract-OCR\\tesseract.exe",
            System.getenv("ProgramFiles(x86)") + "\\Tesseract-OCR\\tesseract.exe",
            System.getenv("LOCALAPPDATA") + "\\Programs\\Tesseract-OCR\\tesseract.exe",
            "/usr/bin/tesseract",
            "/usr/local/bin/tesseract"
    );

    private static String executable;
    private static boolean probed;

    private TesseractOcr() {
    }

    public static synchronized boolean isAvailable() {
        if (!probed) {
            probed = true;
            executable = probe();
            Diagnostics.info(executable == null
                    ? "[OCR] Tesseract не найден, распознавание не выполняется"
                    : "[OCR] используется Tesseract: " + executable);
        }
        return executable != null;
    }

    private static String probe() {
        for (String candidate : CANDIDATES) {
            if (candidate == null || candidate.startsWith("null")) continue;
            try {
                Process p = new ProcessBuilder(candidate, "--version")
                        .redirectErrorStream(true).start();
                if (p.waitFor(15, TimeUnit.SECONDS) && p.exitValue() == 0) {
                    return candidate;
                }
                p.destroyForcibly();
            } catch (Exception ignored) {
                // кандидат не подошёл — пробуем следующий
            }
        }
        return null;
    }

    /**
     * @return распознанный текст либо пустая строка, если движка нет или он не справился
     */
    public static String recognize(BufferedImage image) {
        if (!isAvailable()) return "";

        Path png = null;
        try {
            png = Files.createTempFile("vkr-ocr-", ".png");
            ImageIO.write(image, "png", png.toFile());

            List<String> command = new java.util.ArrayList<>(List.of(
                    executable, png.toString(), "stdout",
                    "-l", LANGUAGES,
                    "--psm", "3"));          // автоматическая сегментация страницы

            // Установщик Tesseract кладёт только eng и osd, а титульники русские.
            // Держим языковые файлы рядом с проектом: не требует прав на Program Files
            // и переезжает вместе с ним.
            Path localTessdata = localTessdata();
            if (localTessdata != null) {
                command.add("--tessdata-dir");
                command.add(localTessdata.toString());
            }

            Process process = new ProcessBuilder(command)
                    .redirectErrorStream(false)
                    .start();

            String text;
            try (InputStream in = process.getInputStream()) {
                text = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            }
            if (!process.waitFor(TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
                process.destroyForcibly();
                return "";
            }
            return process.exitValue() == 0 ? text : "";
        } catch (Exception e) {
            Diagnostics.error("[OCR] " + e.getMessage());
            return "";
        } finally {
            deleteQuietly(png);
        }
    }

    /**
     * Определяет каталог языковых данных в составе проекта.
     *
     * @return каталог tessdata либо {@code null}, если следует применить системный
     */
    private static Path localTessdata() {
        for (Path root : AppPaths.resourceRoots()) {
            Path candidate = root.resolve("tessdata");
            if (Files.isDirectory(candidate) && Files.exists(candidate.resolve("rus.traineddata"))) {
                return candidate;
            }
        }
        return null;
    }

    private static void deleteQuietly(Path path) {
        if (path == null) return;
        try {
            Files.deleteIfExists(path);
        } catch (IOException ignored) {
            File f = path.toFile();
            f.deleteOnExit();
        }
    }
}
