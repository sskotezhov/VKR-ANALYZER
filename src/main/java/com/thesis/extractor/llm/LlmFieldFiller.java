package com.thesis.extractor.llm;

import com.thesis.extractor.extract.Fio;
import com.thesis.extractor.extract.FioFinder;
import com.thesis.extractor.util.Diagnostics;

import java.util.List;

/**
 * Добивка одного поля языковой моделью по узкому окну текста.
 * <p>
 * Модель спрашивают по одному полю и просят ответить одной строкой.
 * Ответ затем прогоняется через те же шаблоны ФИО, что и правила, —
 * так отсекаются и пояснения, и выдуманные имена.
 */
public class LlmFieldFiller implements AutoCloseable {

    private static final String SYSTEM = "Ты извлекаешь данные из титульного листа российской "
            + "выпускной квалификационной работы. Отвечай ровно одной строкой, без пояснений, "
            + "без кавычек и без повторения вопроса. Если данных нет — ответь: НЕТ";

    private static final int MAX_ANSWER_LENGTH = 300;

    private final OnnxLLM llm;

    public LlmFieldFiller(OnnxLLM llm) {
        this.llm = llm;
    }

    /** @return название работы либо пустая строка. */
    public String askTitle(String window) {
        String answer = ask("Из фрагмента ниже выпиши ТОЛЬКО название работы "
                + "(то, что идёт после «на тему» или под шапкой вида работы). "
                + "Не добавляй слова «на тему», кавычки и название образовательной программы.", window);
        return cleanTitle(answer);
    }

    /** @return ФИО автора в форме «Фамилия И.О.» либо пустая строка. */
    public String askAuthor(String window) {
        return cleanFio(ask("Из фрагмента ниже выпиши ТОЛЬКО фамилию и инициалы студента, "
                + "который выполнил работу (после слова «Выполнил», «Автор» или «Студент»). "
                + "Не бери руководителя и не бери подпись из блока «УТВЕРЖДАЮ».", window));
    }

    /** @return ФИО научного руководителя в форме «Фамилия И.О.» либо пустая строка. */
    public String askSupervisor(String window) {
        return cleanFio(ask("Из фрагмента ниже выпиши ТОЛЬКО фамилию и инициалы научного "
                + "руководителя работы. Не бери соруководителя, консультанта, рецензента "
                + "и не бери того, кто подписал блок «УТВЕРЖДАЮ».", window));
    }

    private String lastWindow = "";

    private String ask(String instruction, String window) {
        if (window == null || window.isBlank()) return "";
        lastWindow = window;
        try {
            String prompt = instruction + "\n\nФрагмент:\n---\n" + window + "\n---";
            return llm.generate(SYSTEM, prompt);
        } catch (Exception e) {
            Diagnostics.error("[LLM] " + e.getMessage());
            return "";
        }
    }

    /**
     * Ответ должен состоять из слов, которые есть во входном фрагменте.
     * <p>
     * Основное средство контроля достоверности. Модель способна изложить
     * содержание фрагмента иными словами и вернуть результат такого изложения
     * в качестве наименования работы. Извлечение данных представляет собой
     * копирование, а не порождение текста: значения, отсутствующие во входном
     * фрагменте, не могут содержаться в результате.
     *
     * @param answer ответ модели
     * @param window входной фрагмент, переданный модели
     * @return {@code true}, если не менее 80 % значимых слов ответа
     *         присутствуют во входном фрагменте
     */
    private boolean isGrounded(String answer, String window) {
        String haystack = normalize(window);
        String[] words = normalize(answer).split(" ");
        if (words.length == 0) return false;

        int found = 0;
        int significant = 0;
        for (String word : words) {
            if (word.length() < 4) continue;   // предлоги и союзы ничего не доказывают
            significant++;
            if (haystack.contains(word)) found++;
        }
        if (significant == 0) return false;
        return found * 100 / significant >= 80;
    }

    private String normalize(String s) {
        return s.toLowerCase().replaceAll("[^\\p{L}\\p{N}]+", " ").trim();
    }

    /**
     * Ответ модели — не источник истины: принимаем его, только если внутри
     * действительно распознаётся ФИО. Заодно приводим к «Фамилия И.О.».
     */
    private String cleanFio(String answer) {
        if (isRefusal(answer)) return "";
        List<Fio> found = FioFinder.findAll(answer.trim());
        if (found.isEmpty()) return "";

        Fio best = found.get(0);
        for (Fio f : found) {
            if (f.completeness() > best.completeness()) best = f;
        }
        // Имя тоже обязано присутствовать во фрагменте, а не быть придуманным
        return isGrounded(best.surname(), lastWindow) ? best.canonical() : "";
    }

    private String cleanTitle(String answer) {
        if (isRefusal(answer)) return "";
        String t = answer.replaceAll("\\s+", " ").trim();
        t = t.replaceAll("^[«\"'\\s:\\-]+", "").replaceAll("[»\"'\\s]+$", "");
        t = t.replaceAll("(?i)^(?:название работы|тема|на тему)[:\\s]*", "");
        if (t.length() < 6 || t.length() > MAX_ANSWER_LENGTH) return "";
        if (!isGrounded(t, lastWindow)) return "";
        return t;
    }

    /**
     * Определяет, является ли ответ модели отказом или типовой формулой
     * вежливости.
     * <p>
     * Проверки одного слова «нет» недостаточно: на практике модель возвращает
     * развёрнутые формулировки отказа, которые при отсутствии проверки
     * попадают в результирующую таблицу в качестве значения поля.
     *
     * @param answer ответ модели
     * @return {@code true}, если ответ не содержит извлечённого значения
     */
    private boolean isRefusal(String answer) {
        if (answer == null || answer.isBlank()) return true;
        String a = answer.trim().toLowerCase();
        return a.startsWith("нет") || a.startsWith("не указан") || a.startsWith("отсутств")
                || a.startsWith("извини") || a.startsWith("простите")
                || a.contains("не могу помочь") || a.contains("не могу выполнить")
                || a.contains("как ии") || a.contains("как языковая модель")
                || a.startsWith("sorry") || a.startsWith("i cannot") || a.startsWith("i can't")
                || a.contains("as an ai") || a.contains("i'm unable");
    }

    @Override
    public void close() throws Exception {
        llm.close();
    }
}
