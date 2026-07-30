package com.thesis.extractor.extract;

/**
 * Приведение сырого текста титульного листа к виду, пригодному для регулярных выражений.
 * PDF-экстракторы любят подсовывать неразрывные пробелы, «умные» кавычки, разные тире
 * и латинские буквы-двойники внутри кириллических слов.
 */
public final class TextNormalizer {

    /** Страховка на случай, когда маркер начала текста не найден. */
    private static final int MAX_TITLE_PAGE_CHARS = 3500;

    /**
     * Строки, с которых начинается собственно текст работы.
     * В DOCX явного разрыва страницы часто нет вовсе, и весь документ приходит
     * одной «страницей»; без обрезки правила искали бы название по всей ВКР.
     */
    private static final java.util.regex.Pattern BODY_START = java.util.regex.Pattern.compile(
            "^\\s*(?:abstract|table\\s+of\\s+contents?|contents?|introduction|keywords?"
                    + "|word\\s+count|terms\\s+and\\s+abbreviations|list\\s+of\\s+tables"
                    + "|содержание|оглавление|введение|аннотация|реферат|ключевые\\s+слова)"
                    + "\\b\\s*:?\\s*$",
            java.util.regex.Pattern.CASE_INSENSITIVE
                    | java.util.regex.Pattern.UNICODE_CASE
                    | java.util.regex.Pattern.UNICODE_CHARACTER_CLASS);

    private TextNormalizer() {
    }

    /**
     * Нормализация плюс обрезка по началу текста работы.
     * Используется везде, где разбирается титульный лист.
     */
    public static String normalizeTitlePage(String raw) {
        String text = normalize(raw);
        if (text.isEmpty()) return text;

        String[] lines = text.split("\n", -1);
        StringBuilder sb = new StringBuilder();
        for (String line : lines) {
            if (BODY_START.matcher(line).matches() && sb.length() > 0) break;
            sb.append(line).append('\n');
            if (sb.length() > MAX_TITLE_PAGE_CHARS) break;
        }
        return sb.toString().trim();
    }

    public static String normalize(String raw) {
        if (raw == null || raw.isBlank()) return "";

        String s = raw.replace('\r', '\n');

        // пробельные экзотические символы
        s = s.replace(' ', ' ')   // NBSP
                .replace(' ', ' ')   // figure space
                .replace(' ', ' ')   // thin space
                .replace(' ', ' ')   // narrow NBSP
                .replace('​', ' ')   // zero-width space
                .replace('﻿', ' ');  // BOM

        // кавычки к единому виду «...»
        s = s.replace('“', '«').replace('”', '»')
                .replace('„', '«').replace('‟', '»')
                .replace('‘', '\'').replace('’', '\'');

        // все виды тире и дефисов к обычному минусу
        s = s.replace('‐', '-').replace('‑', '-').replace('‒', '-')
                .replace('–', '-').replace('—', '-').replace('―', '-')
                .replace('−', '-');

        s = fixLatinLookalikes(s);

        StringBuilder sb = new StringBuilder(s.length());
        for (String line : s.split("\n", -1)) {
            // подчёркивания под подпись превращаем в пробел: "_______ И.И. Иванов"
            String t = line.replaceAll("_{2,}", " ")
                    .replaceAll("\\.{3,}", " ")
                    .replaceAll("[ \\t]+", " ")
                    .trim();
            sb.append(t).append('\n');
        }

        return sb.toString().replaceAll("\n{3,}", "\n\n").trim();
    }

    //                                            A B C E H K M O P T X a c e p o x y
    private static final String LATIN_LOOKALIKE = "ABCEHKMOPTXacepoxy";
    private static final String CYRILLIC_TWIN = "АВСЕНКМОРТХасероху";

    /**
     * Заменяет латинские буквы, графически совпадающие с кириллическими,
     * на соответствующие кириллические.
     * <p>
     * Извлечённый из PDF текст нередко содержит слова со смешанным набором
     * символов, что нарушает работу шаблонов, рассчитанных на кириллицу.
     * Замена выполняется только в словах, уже содержащих кириллические буквы,
     * что исключает искажение слов, набранных латиницей полностью.
     */
    private static String fixLatinLookalikes(String s) {
        StringBuilder out = new StringBuilder(s.length());
        int i = 0;
        while (i < s.length()) {
            if (!isWordChar(s.charAt(i))) {
                out.append(s.charAt(i++));
                continue;
            }
            int start = i;
            while (i < s.length() && isWordChar(s.charAt(i))) i++;
            out.append(repairWord(s, start, i));
        }
        return out.toString();
    }

    private static boolean isWordChar(char c) {
        return Character.isLetter(c);
    }

    private static String repairWord(CharSequence s, int from, int to) {
        boolean hasCyrillic = false;
        boolean hasLookalike = false;
        boolean hasOtherLatin = false;

        for (int i = from; i < to; i++) {
            char c = s.charAt(i);
            if (Character.UnicodeBlock.of(c) == Character.UnicodeBlock.CYRILLIC) {
                hasCyrillic = true;
            } else if (c < 128 && Character.isLetter(c)) {
                if (LATIN_LOOKALIKE.indexOf(c) >= 0) hasLookalike = true;
                else hasOtherLatin = true;
            }
        }

        CharSequence word = s.subSequence(from, to);
        // чиним только смешанные слова без «настоящей» латиницы вроде IT, Web
        if (!hasCyrillic || !hasLookalike || hasOtherLatin) return word.toString();

        StringBuilder w = new StringBuilder(word);
        for (int i = 0; i < w.length(); i++) {
            int idx = LATIN_LOOKALIKE.indexOf(w.charAt(i));
            if (idx >= 0) w.setCharAt(i, CYRILLIC_TWIN.charAt(idx));
        }
        return w.toString();
    }
}
