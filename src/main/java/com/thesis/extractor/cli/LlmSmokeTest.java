package com.thesis.extractor.cli;

import com.thesis.extractor.llm.LlmFieldFiller;
import com.thesis.extractor.llm.ModelManager;
import com.thesis.extractor.llm.OnnxLLM;

import java.io.PrintStream;
import java.nio.charset.StandardCharsets;

/**
 * Проверка связки «модель + декодер».
 * <p>
 *
 * <pre>
 * java -cp target/extractor-1.0.0.jar com.thesis.extractor.cli.LlmSmokeTest [--gpu]
 * </pre>
 */
public final class LlmSmokeTest {

    private static final String WINDOW = """
            Научный руководитель
            Руководитель департамента
            программной инженерии ФКН
            кандидат экономических наук, доцент
            С.А. Лебедев
                               И.О. Фамилия
            """;

    private LlmSmokeTest() {
    }

    public static void main(String[] args) {
        PrintStream out = new PrintStream(System.out, true, StandardCharsets.UTF_8);
        System.setOut(out);

        boolean gpu = args.length > 0 && "--gpu".equalsIgnoreCase(args[0]);

        ModelManager models = new ModelManager();
        if (!models.isModelAvailable()) {
            out.println("Модель не найдена. Искали в: " + models.describeSearchPaths());
            out.println("Скачайте: python tools/fetch_model.py");
            System.exit(2);
            return;
        }

        out.println("Модель:     " + models.getModelPath());
        out.println("Токенайзер: " + models.getTokenizerPath());
        out.println("Устройство: " + (gpu ? "GPU (с откатом на CPU)" : "CPU"));

        long loadStart = System.currentTimeMillis();
        try (OnnxLLM llm = new OnnxLLM(models.getModelPath(), models.getTokenizerPath(), 48, gpu)) {
            out.printf("Сессия создана за %.1f с%n", (System.currentTimeMillis() - loadStart) / 1000.0);

            // 1. Свободная генерация — проверяем, что разметка чата не сломана
            long t0 = System.currentTimeMillis();
            String raw = llm.generate("Отвечай кратко, одной строкой.",
                    "Столица Франции? Ответь одним словом.");
            out.printf("%nСырой ответ (%.1f с): «%s»%n",
                    (System.currentTimeMillis() - t0) / 1000.0, raw);

            // 2. Целевая задача — извлечение поля из окна около якоря
            LlmFieldFiller filler = new LlmFieldFiller(llm);
            long t1 = System.currentTimeMillis();
            String supervisor = filler.askSupervisor(WINDOW);
            out.printf("%nРуководитель из окна (%.1f с): «%s»%n",
                    (System.currentTimeMillis() - t1) / 1000.0, supervisor);
            out.println("Ожидалось: Лебедев С.А.");

            System.exit("Лебедев С.А.".equals(supervisor) ? 0 : 1);
        } catch (Exception e) {
            out.println("Сбой: " + e.getClass().getSimpleName() + ": " + e.getMessage());
            e.printStackTrace(out);
            System.exit(3);
        }
    }
}
