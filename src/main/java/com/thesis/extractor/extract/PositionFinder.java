package com.thesis.extractor.extract;

import java.util.regex.Pattern;

/**
 * Определение должности подписанта.
 * <p>
 * Должность располагается между наименованием роли и ФИО. В этот же промежуток
 * попадают поясняющие строки бланка — «Должность, место работы», «учёная
 * степень, учёное звание», «Position, Academic degree», — которые в состав
 * должности не входят и отбрасываются.
 */
public final class PositionFinder {

    /** Предельная длина должности. Более длинный текст означает ошибку разбора. */
    private static final int MAX_LENGTH = 200;

    /** Минимальная длина, при которой значение считается содержательным. */
    private static final int MIN_LENGTH = 3;

    /**
     * Поясняющая строка бланка. Состоит из служебных наименований полей,
     * возможно перечисленных через запятую.
     */
    private static final Pattern FORM_HINT_LINE = Pattern.compile(
            "^\\s*(?:(?:должность|место\\s+работы|уч[её]ная\\s+степень|уч[её]ное\\s+звание"
                    + "|и\\.?\\s?о\\.?\\s+фамилия|фамилия\\s+и\\.?\\s?о\\.?|фамилия|инициалы"
                    + "|подпись|дата|расшифровка(?:\\s+подписи)?"
                    + "|position|academic\\s+degree|academic\\s+rank|scientific\\s+title"
                    + "|last\\s+name|first\\s+name|middle\\s+name|full\\s+name"
                    + "|signature|date)[\\s,;.\\-]*)+$",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE | Pattern.UNICODE_CHARACTER_CLASS);

    private PositionFinder() {
    }

    /**
     * Извлекает должность из промежутка между наименованием роли и ФИО.
     *
     * @param text нормализованный текст титульного листа
     * @param from позиция, следующая за наименованием роли
     * @param to   позиция начала ФИО
     * @return должность либо пустая строка
     */
    public static String between(String text, int from, int to) {
        if (text == null || from < 0 || to > text.length() || from >= to) return "";

        StringBuilder sb = new StringBuilder();
        for (String line : text.substring(from, to).split("\n")) {
            String trimmed = line.trim();
            if (trimmed.isEmpty()) continue;
            if (FORM_HINT_LINE.matcher(trimmed).matches()) continue;

            if (sb.length() > 0) sb.append(' ');
            sb.append(trimmed);
        }
        return clean(sb.toString());
    }

    private static String clean(String raw) {
        String s = raw.replaceAll("\\s+", " ").trim();
        // Завершающая точка сохраняется: должность часто оканчивается
        // сокращением («Assoc. Prof.», «канд. техн. наук»).
        s = s.replaceAll("^[\\s:,;.\\-]+", "").replaceAll("[\\s:,;\\-]+$", "");

        if (s.length() > MAX_LENGTH) {
            s = s.substring(0, MAX_LENGTH).trim();
            int lastSpace = s.lastIndexOf(' ');
            if (lastSpace > MAX_LENGTH / 2) s = s.substring(0, lastSpace);
        }
        return s.length() < MIN_LENGTH ? "" : s;
    }
}
