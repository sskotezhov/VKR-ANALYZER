package com.thesis.extractor.strategy;

import com.thesis.extractor.model.DocumentPage;
import com.thesis.extractor.model.ParsedDocument;

import java.util.List;
import java.util.Locale;

/**
 * Определение титульного листа среди первых страниц документа.
 * <p>
 * Страницы оцениваются по набору маркеров; страницы, начинающиеся с оглавления
 * или задания на ВКР, исключаются. Стратегия применяется, поскольку положение
 * титульного листа в документе не фиксировано: ему могут предшествовать
 * задание на выпускную квалификационную работу или иные служебные листы.
 *
 * @see NthPageStrategy
 */
public class AutoTitlePageStrategy implements TitlePageStrategy {

    /** Маркеры титульного листа и их вес. */
    private record Marker(String needle, int weight) {
    }

    private static final List<Marker> MARKERS = List.of(
            new Marker("на тему", 5),
            new Marker("выпускная квалификационная работа", 5),
            new Marker("научный руководитель", 5),
            new Marker("выполнил", 4),
            new Marker("руководитель", 3),
            new Marker("студент", 3),
            new Marker("дипломная работа", 4),
            new Marker("курсовая работа", 4),
            new Marker("магистерская диссертация", 4),
            new Marker("утверждаю", 2),
            new Marker("министерство", 2),
            new Marker("правительство российской федерации", 2),
            new Marker("федеральное государственное", 2),
            new Marker("образовательная программа", 1),
            new Marker("по направлению подготовки", 2),
            new Marker("кафедра", 1)
    );

    /** Страницы, которые часто стоят перед титульником и не должны его подменять. */
    private static final List<String> DISQUALIFIERS = List.of(
            "содержание", "оглавление", "аннотация", "реферат",
            "задание на выпускную", "календарный план", "отзыв руководителя"
    );

    private final int maxPagesToScan;

    public AutoTitlePageStrategy() {
        this(3);
    }

    public AutoTitlePageStrategy(int maxPagesToScan) {
        this.maxPagesToScan = maxPagesToScan;
    }

    @Override
    public String extractTitlePageText(ParsedDocument document) {
        List<DocumentPage> pages = document.getPages();
        if (pages.isEmpty()) return "";

        DocumentPage best = null;
        int bestScore = Integer.MIN_VALUE;

        for (DocumentPage page : pages) {
            if (page.getNumber() > maxPagesToScan) break;
            int score = score(page.getText());
            if (score > bestScore) {
                bestScore = score;
                best = page;
            }
        }

        return best == null ? pages.get(0).getText().trim() : best.getText().trim();
    }

    /**
     * Сколько символов страницы участвует в оценке.
     * <p>
     * Оценка всего текста страницы недопустима. В документах DOCX, не содержащих
     * явных разрывов страниц, в первую страницу включаются титульный лист,
     * оглавление и начало первой главы. Вхождение слова «содержание» из
     * оглавления понижало оценку титульной страницы, в результате чего
     * выбиралась следующая. Реквизиты титульного листа располагаются в его
     * верхней части, поэтому оценивается только она.
     */
    private static final int SCORED_PREFIX = 2000;

    /**
     * Дисквалификаторы проверяются только в самом начале страницы.
     * <p>
     * Исключению подлежит страница, являющаяся оглавлением, а не страница,
     * содержащая его в своём составе. В документах DOCX без разрывов страниц
     * оглавление следует непосредственно за титульным листом, и проверка
     * по всему тексту понижала оценку титульной страницы.
     */
    private static final int DISQUALIFIER_PREFIX = 200;

    private int score(String text) {
        if (text == null || text.isBlank()) return Integer.MIN_VALUE;

        String lower = text.toLowerCase(Locale.ROOT);
        String head = lower.substring(0, Math.min(lower.length(), SCORED_PREFIX));
        String start = lower.substring(0, Math.min(lower.length(), DISQUALIFIER_PREFIX));

        int score = 0;
        for (Marker m : MARKERS) {
            if (head.contains(m.needle())) score += m.weight();
        }
        for (String bad : DISQUALIFIERS) {
            if (start.contains(bad)) score -= 6;
        }
        return score;
    }

    @Override
    public String getDisplayName() {
        return "Автоопределение титульного листа";
    }

    @Override
    public String getDescription() {
        return "Оценивает первые страницы по ключевым маркерам и выбирает наиболее похожую на титульный лист.";
    }
}
