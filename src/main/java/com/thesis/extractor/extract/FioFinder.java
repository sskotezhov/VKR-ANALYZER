package com.thesis.extractor.extract;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Поиск ФИО на титульном листе с определением их позиций в тексте.
 * <p>
 * Шаблоны применяются в порядке убывания длины и однозначности формы.
 * Диапазоны символов, занятые ранее найденными ФИО, повторно не
 * анализируются: в противном случае запись «Иванов Иван Иванович»
 * дополнительно распознаётся как «Иванов И.».
 */
public final class FioFinder {

    private static final String SUR = "[А-ЯЁ][а-яё]+(?:-[А-ЯЁ][а-яё]+)?";

    private static final String PATRONYMIC =
            "[А-ЯЁ][а-яё]+(?:вич|вна|ична|ыч|кызы|гызы|оглы|улы|уулу)";

    /** «Иванов Иван Иванович» */
    private static final Pattern FULL_SURNAME_FIRST =
            compile("\\b(" + SUR + ")\\s+([А-ЯЁ][а-яё]+)\\s+(" + PATRONYMIC + ")\\b");

    /** «Иван Иванович Иванов» */
    private static final Pattern FULL_NAME_FIRST =
            compile("\\b([А-ЯЁ][а-яё]+)\\s+(" + PATRONYMIC + ")\\s+(" + SUR + ")\\b");

    /** «И.И. Иванов» / «И. И. Иванов» */
    private static final Pattern INITIALS_FIRST =
            compile("\\b([А-ЯЁ])\\.\\s?([А-ЯЁ])\\.\\s?(" + SUR + ")\\b");

    /** «Иванов И.И.» */
    private static final Pattern SURNAME_FIRST =
            compile("\\b(" + SUR + ")\\s+([А-ЯЁ])\\.\\s?([А-ЯЁ])\\.");

    /** «И. Иванов» — одна инициала */
    private static final Pattern ONE_INITIAL_FIRST =
            compile("\\b([А-ЯЁ])\\.\\s?(" + SUR + ")\\b");

    /** «Иванов И.» */
    private static final Pattern ONE_INITIAL_LAST =
            compile("\\b(" + SUR + ")\\s+([А-ЯЁ])\\.(?![А-ЯЁ\\.])");

    /** «Каштанов АГ» — инициалы без точек, встречается в небрежно набранных бланках. */
    private static final Pattern SURNAME_BARE_INITIALS =
            compile("\\b(" + SUR + ")\\s+([А-ЯЁ])([А-ЯЁ])(?![А-ЯЁа-яё])");

    /**
     * Без UNICODE_CHARACTER_CLASS граница слова \b считает кириллицу «несловесной»,
     * и все шаблоны ниже срабатывают в неожиданных местах.
     */
    private static Pattern compile(String regex) {
        return Pattern.compile(regex, Pattern.UNICODE_CASE | Pattern.UNICODE_CHARACTER_CLASS);
    }

    /**
     * Словоформы, синтаксически соответствующие фамилии, но таковой не
     * являющиеся.
     * <p>
     * Наиболее существенны слова «Фамилия» и «Инициалы», входящие в поясняющие
     * строки бланка («И.О. Фамилия», «Подпись, Дата»): без их исключения
     * в результат попадает элемент бланка вместо ФИО.
     */
    private static final Set<String> NOT_A_SURNAME = Set.of(
            "фамилия", "имя", "отчество", "инициалы", "фио", "подпись", "дата", "число",
            "должность", "место", "работы", "работа", "звание", "степень", "ученая", "учёная",
            "группа", "группы", "курс", "курса", "кафедра", "кафедры", "факультет", "факультета",
            "университет", "институт", "институте", "департамент", "департамента", "кампус",
            "москва", "санкт", "петербург", "россия", "российской", "федерации", "город",
            "тема", "темы", "работу", "оценка", "отчет", "отчёт", "год", "года", "защиты",
            "цель", "цели", "вклад", "итог", "итоги", "вывод", "выводы", "задача", "задачи",
            "глава", "раздел", "введение", "концепция", "рубрикатор", "приложение",
            "направление", "направления", "профиль", "программа", "программы", "специальность",
            "студент", "студентка", "студенты", "руководитель", "консультант", "рецензент",
            "соруководитель", "нормоконтролер", "нормоконтролёр", "оппонент",
            "исполнитель", "автор", "выполнил", "выполнила", "проверил", "утверждаю",
            "доцент", "профессор", "преподаватель", "заведующий", "декан", "директор",
            "нижний", "новгород", "пермь", "екатеринбург", "казань", "ростов",
            // Слова шапки вуза. Без них «УЧРЕЖДЕНИЕ ВЫСШЕГО ОБРАЗОВАНИЯ» проходит
            // как имя из трёх слов и утаскивает за собой весь разбор титульника.
            "федеральное", "государственное", "автономное", "бюджетное", "учреждение",
            "образовательное", "профессионального", "высшего", "образования",
            "национальный", "исследовательский", "высшая", "школа", "экономики",
            "правительство", "министерство",
            "московский", "петербургский", "филиал", "школы", "техники",
            "социальных", "информатики", "физики", "технологий", "менеджмента",
            "электроники", "математики",
            "наук", "науки", "научный", "образовательной", "образовательная", "выпускная",
            "квалификационная", "дипломная", "курсовая", "магистерская", "бакалаврская",
            "диссертация", "проект", "проекта", "тел", "форма", "обучения", "очная", "заочная"
    );

    private FioFinder() {
    }

    public static List<Fio> findAll(String text) {
        if (text == null || text.isEmpty()) return List.of();

        List<Fio> found = new ArrayList<>();
        boolean[] taken = new boolean[text.length()];

        collect(text, taken, found, FULL_SURNAME_FIRST, Layout.FULL_SURNAME_FIRST);
        collect(text, taken, found, FULL_NAME_FIRST, Layout.FULL_NAME_FIRST);
        collect(text, taken, found, INITIALS_FIRST, Layout.INITIALS_FIRST);
        collect(text, taken, found, SURNAME_FIRST, Layout.SURNAME_FIRST);
        collect(text, taken, found, SURNAME_BARE_INITIALS, Layout.SURNAME_FIRST);
        collect(text, taken, found, ONE_INITIAL_FIRST, Layout.ONE_INITIAL_FIRST);
        collect(text, taken, found, ONE_INITIAL_LAST, Layout.ONE_INITIAL_LAST);

        collect(text, taken, found, LAT_INITIALS_FIRST, Layout.INITIALS_FIRST);
        collect(text, taken, found, LAT_SURNAME_FIRST, Layout.SURNAME_FIRST);
        collect(text, taken, found, LAT_NAME_INITIAL_SURNAME, Layout.LAT_NAME_INITIAL_SURNAME);
        collectNameLines(text, taken, found);

        found.sort((a, b) -> Integer.compare(a.start(), b.start()));
        return Collections.unmodifiableList(found);
    }

    // ── Шаблоны для записей латиницей ────────────────────────────────────────
    // Формы, содержащие инициалы, однозначны и применяются ко всему тексту.
    // Формы без инициалов («Qamar Abbas») распознаются только в границах целой
    // строки: англоязычный титульный лист содержит значительное число
    // словосочетаний с заглавных букв («Political Science», «Higher School»),
    // и применение шаблона к произвольному фрагменту даёт ложные срабатывания.

    private static final String LAT_SUR = "[A-Z][a-z'’]+(?:-[A-Z][a-z'’]+)?";

    /** «E. L. Shekova» */
    private static final Pattern LAT_INITIALS_FIRST =
            compile("\\b([A-Z])\\.\\s?([A-Z])\\.\\s?(" + LAT_SUR + ")\\b");

    /** «Emelyanova O.N.» */
    private static final Pattern LAT_SURNAME_FIRST =
            compile("\\b(" + LAT_SUR + ")\\s+([A-Z])\\.\\s?([A-Z])\\.");

    /** «Marina Y. Berdina» */
    private static final Pattern LAT_NAME_INITIAL_SURNAME =
            compile("\\b([A-Z][a-z]+)\\s+([A-Z])\\.\\s?(" + LAT_SUR + ")\\b");

    /** Учёные звания и обращения перед именем, которые нужно отбросить. */
    private static final Pattern HONORIFIC = Pattern.compile(
            "^(?:prof(?:essor)?|assoc(?:iate)?\\.?\\s+prof(?:essor)?|assistant\\s+prof(?:essor)?"
                    + "|dr|ph\\.?d\\.?|mr|ms|mrs)\\b\\.?,?\\s+",
            Pattern.CASE_INSENSITIVE);

    /** Строка целиком состоит из 2–4 слов с заглавной буквы. */
    private static final Pattern LATIN_NAME_LINE =
            Pattern.compile("^" + LAT_SUR + "(?:\\s+" + LAT_SUR + "){1,3}$");

    /**
     * То же для кириллицы: «Абатова Гульнур Бакытбеккызы».
     * Требование заглавной у КАЖДОГО слова и отсекает названия работ — они
     * набираются либо капслоком, либо с заглавной только в первом слове.
     */
    private static final Pattern CYRILLIC_NAME_LINE =
            compile("^" + SUR + "(?:\\s+" + SUR + "){1,3}$");

    /** Ролевая подпись перед именем в той же строке: «Research Advisor - Alex Kotov». */
    private static final Pattern INLINE_ROLE_PREFIX = Pattern.compile(
            "^(?:[^:\\-]{0,40}?(?:supervisor|advis[eo]r|reviewer|student|author|"
                    + "руководитель|рецензент|студент|автор|исполнитель))\\s*[:\\-]\\s*",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE | Pattern.UNICODE_CHARACTER_CLASS);

    /**
     * Элементы, следующие за ФИО: учёная степень в скобках, одиночный инициал,
     * избыточная пунктуация — «Alex Kotov H (PHD).», «Chuikova Zhanna .V».
     * <p>
     * Удаление выполняется циклически, так как за один проход снимается
     * только один элемент.
     */
    private static final Pattern NAME_TAIL = Pattern.compile(
            "\\s*(?:\\([^)]*\\)|[.,]*\\s*\\b[A-ZА-ЯЁ]\\b\\.?|[.,;]+)\\s*$");

    /**
     * Институциональная лексика английского титульника. Без неё «Political Science»
     * и «Transport Corridors» прошли бы как имена людей.
     */
    private static final Set<String> NOT_A_LATIN_NAME = Set.of(
            "university", "school", "faculty", "department", "institute", "institution",
            "economics", "economy", "management", "politics", "political", "philosophy",
            "science", "sciences", "social", "sociology", "history", "law", "business",
            "programme", "program", "degree", "bachelor", "master", "masters", "doctoral",
            "thesis", "paper", "graduation", "final", "term", "coursework", "research",
            "field", "study", "studies", "state", "federal", "autonomous", "national",
            "higher", "education", "educational", "government", "federation", "russian",
            "russia", "moscow", "petersburg", "saint", "branch", "campus", "chair",
            "supervisor", "reviewer", "student", "author", "consultant", "opponent",
            "professor", "candidate", "associate", "assistant", "lecturer", "head", "dean",
            "researcher", "senior", "junior", "laboratory", "advisor", "adviser", "fellow",
            "cognitive", "psychology", "engineering", "mathematics", "physics",
            "invited", "instructor", "visiting", "theoretical", "applied", "finance",
            "banking", "accounting", "audit", "marketing", "methods", "position",
            "name", "surname", "full", "signature", "date", "year", "group", "course",
            "world", "international", "affairs", "development", "modern", "arts", "culture",
            "abstract", "contents", "introduction", "keywords", "count", "words"
    );

    /**
     * Ищет имена, записанные отдельной строкой без ролевой подписи, —
     * и на латинице, и на кириллице. Возвращает их «как есть»: определить,
     * где здесь фамилия, в общем случае невозможно.
     */
    private static void collectNameLines(String text, boolean[] taken, List<Fio> out) {
        int lineStart = 0;
        for (String line : text.split("\n", -1)) {
            int start = lineStart;
            lineStart += line.length() + 1;

            String candidate = parseNameLine(line);
            if (candidate == null) continue;

            int offset = start + line.indexOf(candidate);
            if (offset < start) offset = start;
            if (overlaps(taken, offset, offset + candidate.length())) continue;

            out.add(Fio.verbatim(candidate, offset, offset + candidate.length()));
            for (int i = offset; i < offset + candidate.length() && i < taken.length; i++) {
                taken[i] = true;
            }
        }
    }

    /**
     * Разбирает строку, которая целиком является именем человека.
     *
     * @return имя без звания и без хвостовой пунктуации, либо {@code null},
     *         если строка именем не является
     */
    public static String parseNameLine(String line) {
        if (line == null) return null;
        String candidate = line.trim();
        if (candidate.isEmpty() || candidate.length() > 70) return null;

        Matcher rolePrefix = INLINE_ROLE_PREFIX.matcher(candidate);
        if (rolePrefix.find()) {
            candidate = candidate.substring(rolePrefix.end()).trim();
        }

        // На одной строке может стоять несколько авторов через запятую —
        // берём первого, он же значится в имени файла.
        int comma = candidate.indexOf(',');
        if (comma > 0) candidate = candidate.substring(0, comma).trim();
        for (int i = 0; i < 4; i++) {
            String stripped = NAME_TAIL.matcher(candidate).replaceAll("").trim();
            if (stripped.equals(candidate)) break;
            candidate = stripped;
        }

        Matcher honorific = HONORIFIC.matcher(candidate);
        if (honorific.find()) {
            candidate = candidate.substring(honorific.end()).trim();
        }

        boolean latin = LATIN_NAME_LINE.matcher(candidate).matches();
        boolean cyrillic = CYRILLIC_NAME_LINE.matcher(candidate).matches();
        if (!latin && !cyrillic) return null;
        if (containsInstitutionalWord(candidate)) return null;
        return candidate;
    }

    /** 2–4 слова капслоком: «SUCHKOVA EKATERINA OLEGOVNA». */
    private static final Pattern CAPS_NAME_LINE =
            compile("^[A-ZА-ЯЁ][A-ZА-ЯЁ'-]+(?:\\s+[A-ZА-ЯЁ][A-ZА-ЯЁ'-]+){1,3}$");

    /**
     * Имя, набранное капслоком. Отдельный разбор нужен потому, что применять
     * применение шаблона ко всему тексту недопустимо: наименование работы на
     * титульном листе также набирается прописными буквами и содержит
     * сопоставимое число слов. Метод предназначен для использования в
     * окрестности ролевого заголовка.
     *
     * @param line анализируемая строка
     * @return ФИО, приведённое к обычному регистру, либо {@code null}
     */
    public static String parseCapsNameLine(String line) {
        if (line == null) return null;
        // На капслочных титульниках роль, звание и имя стоят одной строкой:
        // «SUPERVISOR: PROFESSOR ALINA GENNADYEVNA SHIRSHIKOVA».
        // Сюда попадает хвост после якоря, поэтому снимаем ведущую пунктуацию
        // и звание перед именем.
        String candidate = line.trim()
                .replaceAll("^[\\s:,;.\\-]+", "")
                .replaceAll("(?i)^(?:prof(?:essor)?|assoc(?:iate)?|assistant|dr|ph\\.?d|"
                        + "профессор|доцент)\\b\\.?,?\\s+", "")
                .replaceAll("[.,;:]+$", "")
                .trim();
        // Ограничение по длине отличает имя от куска названия, набранного
        // капслоком: «SUCHKOVA EKATERINA OLEGOVNA» — 27 символов, а строка
        // «АППАРАТНО-ОРИЕНТИРОВАННАЯ АДАПТАЦИЯ ТРАНСФОРМЕРНОГО» — 51,
        // и без этого порога она обрывала сбор названия.
        if (candidate.isEmpty() || candidate.length() > 40) return null;
        if (!CAPS_NAME_LINE.matcher(candidate).matches()) return null;
        if (containsInstitutionalWord(candidate)) return null;

        StringBuilder sb = new StringBuilder();
        for (String word : candidate.split("\\s+")) {
            if (sb.length() > 0) sb.append(' ');
            sb.append(word.charAt(0)).append(word.substring(1).toLowerCase(Locale.ROOT));
        }
        return sb.toString();
    }

    /** 2–3 слова с заглавной в самом конце строки. */
    private static final Pattern TRAILING_NAME = compile(
            "((?:[A-ZА-ЯЁ][a-zа-яё'’-]+[  ]+){1,2}[A-ZА-ЯЁ][a-zа-яё'’-]+)\\s*$");

    /**
     * Имя в хвосте строки, где перед ним стоят группа и курс:
     * «group 223, 4th year of study Aleksanyan Emilia Davidovna».
     * <p>
     * Применение шаблона ко всему тексту страницы даёт значительное число
     * ложных срабатываний, поэтому метод предназначен для использования
     * в окрестности ролевого заголовка.
     *
     * @param line анализируемая строка
     * @return ФИО либо {@code null}
     */
    public static String parseTrailingName(String line) {
        if (line == null) return null;
        String trimmed = line.trim();
        if (trimmed.isEmpty() || trimmed.length() > 160) return null;

        Matcher m = TRAILING_NAME.matcher(trimmed);
        if (!m.find()) return null;

        String candidate = m.group(1).replaceAll("\\s+", " ").trim();
        if (containsInstitutionalWord(candidate)) return null;
        for (String word : candidate.split(" ")) {
            if (isNotSurname(word)) return null;
        }
        return candidate;
    }

    /**
     * Относится ли слово к институциональной лексике либо к служебным
     * словоформам бланка.
     *
     * @param word проверяемое слово
     * @return {@code true}, если слово не может быть частью ФИО
     */
    public static boolean isInstitutionalWord(String word) {
        if (word == null || word.isBlank()) return false;
        String lower = word.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}]", "");
        return NOT_A_LATIN_NAME.contains(lower) || NOT_A_SURNAME.contains(lower);
    }

    /**
     * Является ли строка продолжением перечня соавторов.
     * <p>
     * Перечень из нескольких ФИО переносится по строкам, причём разрыв
     * приходится на середину ФИО. Такая строка начинается с обрывка
     * предыдущего имени и содержит несколько ФИО через запятую; включать
     * её в наименование работы недопустимо.
     *
     * @param line анализируемая строка
     * @return {@code true}, если строка содержит не менее двух ФИО через запятую
     */
    public static boolean isNameListLine(String line) {
        if (line == null || line.indexOf(',') < 0) return false;

        int names = 0;
        for (String part : line.split(",")) {
            if (parseNameLine(part) != null) names++;
        }
        return names >= 2;
    }

    private static boolean containsInstitutionalWord(String candidate) {
        for (String word : candidate.split("\\s+")) {
            String w = word.toLowerCase(Locale.ROOT);
            if (NOT_A_LATIN_NAME.contains(w) || NOT_A_SURNAME.contains(w)) return true;
        }
        return false;
    }

    private enum Layout {
        FULL_SURNAME_FIRST, FULL_NAME_FIRST,
        INITIALS_FIRST, SURNAME_FIRST,
        ONE_INITIAL_FIRST, ONE_INITIAL_LAST,
        LAT_NAME_INITIAL_SURNAME
    }

    /**
     * Конструкция, вводящая имя собственное в наименовании организации:
     * «Московский институт электроники и математики им. А.Н. Тихонова».
     * <p>
     * ФИО, следующее за такой конструкцией, относится к наименованию
     * организации и не является подписантом документа.
     */
    private static final Pattern NAMED_AFTER = Pattern.compile(
            // между «им.» и фамилией могут стоять инициалы: «им. А.Н. Тихонова»
            "(?:им(?:ени)?\\.?|named\\s+after)\\s*(?:[А-ЯЁA-Z]\\.\\s*){0,3}$",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE | Pattern.UNICODE_CHARACTER_CLASS);

    private static boolean isInstitutionEponym(String text, int start) {
        String before = text.substring(Math.max(0, start - 24), start);
        return NAMED_AFTER.matcher(before).find();
    }

    private static void collect(String text, boolean[] taken, List<Fio> out,
                                Pattern pattern, Layout layout) {
        Matcher m = pattern.matcher(text);
        while (m.find()) {
            if (overlaps(taken, m.start(), m.end())) continue;
            if (isInstitutionEponym(text, m.start())) continue;

            Fio fio = build(m, layout);
            if (fio == null) continue;

            out.add(fio);
            for (int i = m.start(); i < m.end(); i++) taken[i] = true;
        }
    }

    private static Fio build(Matcher m, Layout layout) {
        String surname, first = null, middle = null, firstInitial = null, middleInitial = null;

        switch (layout) {
            case FULL_SURNAME_FIRST -> {
                surname = m.group(1);
                first = m.group(2);
                middle = m.group(3);
            }
            case FULL_NAME_FIRST -> {
                first = m.group(1);
                middle = m.group(2);
                surname = m.group(3);
            }
            case INITIALS_FIRST -> {
                firstInitial = m.group(1);
                middleInitial = m.group(2);
                surname = m.group(3);
            }
            case SURNAME_FIRST -> {
                surname = m.group(1);
                firstInitial = m.group(2);
                middleInitial = m.group(3);
            }
            case ONE_INITIAL_FIRST -> {
                firstInitial = m.group(1);
                surname = m.group(2);
            }
            case ONE_INITIAL_LAST -> {
                surname = m.group(1);
                firstInitial = m.group(2);
            }
            case LAT_NAME_INITIAL_SURNAME -> {
                // «Marina Y. Berdina» приводим к тому же виду, что и русские: «Berdina M.Y.»
                firstInitial = m.group(1).substring(0, 1);
                middleInitial = m.group(2);
                surname = m.group(3);
            }
            default -> {
                return null;
            }
        }

        if (isNotSurname(surname)) return null;
        if (first != null && isNotSurname(first)) return null;
        if (middle != null && isNotSurname(middle)) return null;

        return new Fio(surname, first, middle, firstInitial, middleInitial,
                m.group(), m.start(), m.end());
    }

    private static boolean isNotSurname(String word) {
        if (word == null || word.length() < 2) return true;
        String lower = word.toLowerCase(Locale.ROOT);
        // Перечень латиницей применяется и здесь: без него сочетание
        // «U.S. Department» распознаётся как инициалы с фамилией «Department».
        return NOT_A_SURNAME.contains(lower) || NOT_A_LATIN_NAME.contains(lower);
    }

    private static boolean overlaps(boolean[] taken, int from, int to) {
        for (int i = from; i < to; i++) {
            if (taken[i]) return true;
        }
        return false;
    }
}
