package com.thesis.extractor.extract;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Поиск названия работы. Пробуем стратегии по убыванию надёжности:
 * кавычки после «на тему» → кавычки после «тема:» → строки под шапкой
 * «Выпускная квалификационная работа» → любые кавычки без «шумного» контекста.
 */
public final class TitleFinder {

    /** UNICODE_CHARACTER_CLASS нужен, чтобы \w и \b работали с кириллицей. */
    private static final int BASE = Pattern.CASE_INSENSITIVE
            | Pattern.UNICODE_CASE | Pattern.UNICODE_CHARACTER_CLASS;
    private static final int DOTALL = BASE | Pattern.DOTALL;

    /** «...на тему «Система пропусков...»» — самая частая и самая надёжная форма. */
    private static final Pattern ON_TOPIC_QUOTED =
            Pattern.compile("на\\s+тему[:\\s]*«([^«»]{6,300})»", DOTALL);

    /** «Тема ВКР: «...»» */
    private static final Pattern TOPIC_QUOTED =
            Pattern.compile("тем[аы](?:\\s+(?:вкр|работы|проекта|исследования|диссертации))?"
                    + "\\s*[:\\-]?\\s*«([^«»]{6,300})»", DOTALL);

    /** «на тему: Разработка системы...» — без кавычек, до конца абзаца. */
    private static final Pattern ON_TOPIC_BARE =
            Pattern.compile("на\\s+тему\\s*[:\\-]\\s*([^\\n]{6,200}(?:\\n[^\\n]{3,200})?)",
                    BASE);

    /** Любые кавычки — последний шанс, требует проверки контекста. */
    private static final Pattern ANY_QUOTED =
            Pattern.compile("«([^«»]{10,300})»", DOTALL);

    /**
     * Шапка вида работы, под которой обычно и стоит название.
     * <p>
     * Английские варианты намеренно требуют слова «thesis/paper/work»: голое
     * «Bachelor» матчило бы строку «Bachelor Degree programme: ...», под которой
     * стоит название программы, а не тема работы.
     */
    private static final Pattern WORK_TYPE_HEADING = Pattern.compile(
            "^\\s*(?:выпускная\\s+квалификационная\\s+работа|вкр"
                    + "|дипломн\\w+\\s+(?:работа|проект)"
                    + "|курсов\\w+\\s+(?:работа|проект)"
                    + "|магистерск\\w+\\s+диссертация"
                    + "|бакалаврск\\w+\\s+работа"
                    + "|отчет|отчёт"
                    + "|(?:master|bachelor|doctoral|graduation|diploma)'?s?\\s+(?:degree\\s+)?"
                    + "(?:thesis|paper|work|dissertation)"
                    + "|final\\s+graduation\\s+paper"
                    + "|graduation\\s+qualification\\s+work"
                    + "|term\\s+paper"
                    + "|thesis|dissertation)\\b.*$",
            BASE);

    /**
     * Уточнение вида работы, размещаемое отдельной строкой под её
     * наименованием: «(проектно-исследовательская)», «(бакалаврская работа)».
     * В состав наименования работы не входит.
     */
    private static final Pattern WORK_TYPE_QUALIFIER =
            Pattern.compile("^\\(\\s*[^)]{3,60}\\s*\\)[.,]?$", BASE);

    /**
     * Оборот, вводящий наименование работы. Может располагаться не в начале
     * блока: между шапкой вида работы и наименованием размещается уточнение
     * вида работы.
     */
    private static final Pattern ON_TOPIC_PREFIX =
            Pattern.compile("^на\\s+тему\\s*[:\\-]?\\s*", BASE);

    /** Стоп-строки для англоязычных макетов — конец блока с названием. */
    private static final Pattern STOP_LINE_EN = Pattern.compile(
            "^\\s*(?:bachelor|master|doctoral|final\\s+graduation|degree\\s+programme?"
                    + "|educational\\s+programme?|field\\s+of\\s+stud\\w+|in\\s+the\\s+field"
                    + "|faculty|department|school|university|institute|chair"
                    + "|academic|scientific|research\\s+supervisor|supervisor|supervised"
                    + "|reviewer|student|author|consultant|opponent|examiner"
                    + "|professor|candidate|associate|assistant|ph\\.?d"
                    + "|submitted|prepared|written\\s+by|approved"
                    + "|moscow|st\\.?\\s*petersburg|saint\\s+petersburg"
                    + "|word\\s+count|keywords?|abstract|contents?)\\b.*$",
            BASE);

    /** Строки, на которых сбор названия под шапкой прекращается. */
    private static final Pattern STOP_LINE = Pattern.compile(
            // Форма множественного числа «по направлениям подготовки»
            // используется на межфакультетских программах; без её учёта в состав
            // наименования включаются коды направлений подготовки
            "^\\s*(?:по\\s+направлени\\w+|по\\s+специальност\\w+|направление|специальность"
                    + "|основн\\w+\\s+(?:профессиональн\\w+\\s+)?образовательн\\w+"
                    + "|образовательн\\w+\\s+программ\\w*|бакалавриат\\w*|магистратур\\w*"
                    + "|профиль|квалификация|уровень"
                    + "|форма\\s+обучения|выполнил|автор|студент|исполнитель|обучающ"
                    + "|научн\\w+\\s+руководител|руководител|соруководител|консультант|рецензент"
                    + "|утверждаю|заведующ|зав\\.|декан|допустить|москва|санкт|"
                    + "\\d{4}\\s*г?\\.?\\s*$).*",
            BASE);

    /** Контекст перед кавычками, который означает «это не название работы». */
    private static final List<String> NOISE_CONTEXT = List.of(
            "программ", "направлени", "специальност", "университет", "школ", "институт",
            "кафедр", "факультет", "профиль", "департамент", "академи", "колледж", "лице",
            "компани", "предприят", "организац", "общество", "фирм",
            "ао ", "оао ", "зао ", "пао ", "ооо ", "нко ", "фгаоу", "фгбоу",
            // англоязычные шапки: «degree programme «Arts and Culture Management»»
            "programme", "program", "degree", "field", "university", "school",
            "faculty", "department", "institute", "chair", "campus"
    );

    /** Слова, которые сами по себе выдают, что в кавычках не название работы. */
    private static final List<String> NOISE_VALUE = List.of(
            "высшая школа экономики", "программная инженерия", "прикладная математика",
            "информатика и вычислительная техника", "бизнес-информатика"
    );

    private TitleFinder() {
    }

    /** @return название работы либо пустая строка. */
    public static String find(String text) {
        return find(text, true);
    }

    /**
     * @param text           нормализованный текст титульного листа
     * @param quotedFallback разрешает применение резервного способа — выбора
     *                       произвольной фразы в кавычках. Для страниц, не
     *                       содержащих признаков титульного листа, способ должен
     *                       быть отключён: основной текст работы содержит
     *                       значительное число кавычек, и результатом становится
     *                       цитата из содержательной части
     * @return наименование работы либо пустая строка
     */
    public static String find(String text, boolean quotedFallback) {
        if (text == null || text.isBlank()) return "";

        Matcher m = ON_TOPIC_QUOTED.matcher(text);
        if (m.find()) return clean(m.group(1));

        m = TOPIC_QUOTED.matcher(text);
        if (m.find()) return clean(m.group(1));

        String aboveLabel = findTitleAboveLabel(text);
        if (!aboveLabel.isBlank()) return aboveLabel;

        String fromBlock = longest(
                findUnderWorkTypeHeading(text),
                findTitleBeforeWorkTypeHeading(text),
                findTitleAfterAuthorLine(text),
                findTitleBeforeAuthorLine(text));
        if (!fromBlock.isBlank()) return fromBlock;

        m = ON_TOPIC_BARE.matcher(text);
        if (m.find()) return clean(m.group(1));

        if (!quotedFallback) return "";

        m = ANY_QUOTED.matcher(text);
        while (m.find()) {
            String candidate = clean(m.group(1));
            if (candidate.isBlank()) continue;
            if (isNoise(candidate, text, m.start())) continue;
            return candidate;
        }

        return "";
    }

    /**
     * Собирает строки, расположенные под шапкой вида работы, до первой
     * стоп-строки. Способ применяется к наименованиям, оформленным отдельным
     * блоком без кавычек.
     * <p>
     * Между шапкой и наименованием могут располагаться уточнение вида работы
     * и оборот «на тему»; они в состав наименования не включаются.
     */
    private static String findUnderWorkTypeHeading(String text) {
        String[] lines = text.split("\n");
        for (int i = 0; i < lines.length; i++) {
            if (!WORK_TYPE_HEADING.matcher(lines[i]).matches()) continue;

            StringBuilder sb = new StringBuilder();
            int collected = 0;
            for (int j = i + 1; j < lines.length && collected < 4; j++) {
                String line = lines[j].trim();
                // Пустые строки не завершают наименование: средства извлечения
                // текста размещают их между всеми строками подряд. Границу
                // блока задают стоп-строки, а не разбиение на строки.
                if (line.isEmpty()) continue;
                if (isStopLine(line) || FORM_HINT_LINE.matcher(line).matches()) break;
                if (FioFinder.isNameListLine(line)) break;
                if (WORK_TYPE_HEADING.matcher(line).matches()) continue;
                if (WORK_TYPE_QUALIFIER.matcher(line).matches()) continue;

                // Оборот «на тему» отмечает начало наименования. Всё, что
                // собрано до него, к наименованию не относится.
                Matcher topic = ON_TOPIC_PREFIX.matcher(line);
                if (topic.find()) {
                    sb.setLength(0);
                    collected = 0;
                    line = line.substring(topic.end()).trim();
                    if (line.isEmpty()) continue;
                }

                sb.append(line).append(' ');
                collected++;
            }

            String candidate = clean(sb.toString());
            if (candidate.length() >= 12 && !looksLikeProse(candidate)) return candidate;
        }
        return "";
    }

    /**
     * Титульники ВШЭ часто идут без шапки вида работы над названием: под шапкой
     * вуза стоит имя студента, сразу под ним — название, а вид работы и
     * направление подготовки идут уже ПОСЛЕ. Макет одинаков для русских
     * и английских работ, поэтому имя ищется на обоих алфавитах.
     */
    private static String findTitleAfterAuthorLine(String text) {
        String[] lines = text.split("\n");

        for (int i = 0; i < lines.length; i++) {
            // ФИО прописными буквами допускается в качестве начала блока, но
            // не в качестве его окончания: наименование работы на таких
            // титульных листах также набрано прописными и содержит
            // сопоставимое число слов.
            if (!isNameLine(lines[i]) && !isCapsNameLine(lines[i])) continue;

            StringBuilder sb = new StringBuilder();
            int collected = 0;
            for (int j = i + 1; j < lines.length && collected < 4; j++) {
                String line = lines[j].trim();
                if (line.isEmpty()) continue;
                if (isStopLine(line) || FORM_HINT_LINE.matcher(line).matches()) break;
                if (isNameLine(line) || FioFinder.isNameListLine(line)) break;
                // В этом макете шапка вида работы стоит ПОД названием и потому
                // завершает его, а не предшествует ему.
                if (WORK_TYPE_HEADING.matcher(line).matches()) break;

                sb.append(line).append(' ');
                collected++;
            }

            String candidate = clean(sb.toString());
            // название работы — это фраза, а не одно слово и не строка-подсказка
            if (candidate.length() >= 20 && candidate.split("\\s+").length >= 3
                    && !looksLikeProse(candidate)) {
                return candidate;
            }
        }
        return "";
    }

    /**
     * Название над шапкой вида работы: сначала тема, следом «Отчёт по ВКР»
     * или «Выпускная квалификационная работа». Зеркало
     * {@link #findUnderWorkTypeHeading}, которое собирает строки под шапкой.
     */
    private static String findTitleBeforeWorkTypeHeading(String text) {
        String[] lines = text.split("\n");
        for (int i = 1; i < lines.length; i++) {
            if (!WORK_TYPE_HEADING.matcher(lines[i].trim()).matches()) continue;

            String candidate = clean(String.join(" ", collectBackwards(lines, i)));
            if (candidate.length() >= 20 && candidate.split("\\s+").length >= 3
                    && !looksLikeProse(candidate)) {
                return candidate;
            }
        }
        return "";
    }

    /**
     * Выбирает наиболее полный из вариантов, полученных блочными способами.
     * <p>
     * Способы различаются положением наименования относительно шапки вида
     * работы и ФИО автора; на конкретном титульном листе применимы не все.
     * Выбор по порядку следования способов приводил к тому, что первый
     * сработавший возвращал часть наименования, тогда как другой способ давал
     * его целиком. Наименование работы протяжённее сопутствующих реквизитов,
     * поэтому предпочтение отдаётся наиболее длинному варианту.
     *
     * @param candidates варианты, полученные блочными способами
     * @return наиболее длинный непустой вариант либо пустая строка
     */
    private static String longest(String... candidates) {
        String best = "";
        for (String candidate : candidates) {
            if (candidate != null && candidate.length() > best.length()) {
                best = candidate;
            }
        }
        return best;
    }

    /**
     * Определяет наименование работы по подписи к полю.
     * <p>
     * В ряде бланков под заполняемым полем размещается его подпись —
     * «Название темы». Наименование работы располагается непосредственно
     * над такой строкой.
     */
    private static String findTitleAboveLabel(String text) {
        String[] lines = text.split("\n");
        for (int i = 1; i < lines.length; i++) {
            if (!TITLE_LABEL_LINE.matcher(lines[i]).matches()) continue;

            String candidate = clean(String.join(" ", collectBackwards(lines, i)));
            if (candidate.length() >= 20 && !looksLikeProse(candidate)) {
                return candidate;
            }
        }
        return "";
    }

    /** Собирает строки вверх от позиции до первой «чужой»: шапки вуза, имени, стоп-строки. */
    private static List<String> collectBackwards(String[] lines, int from) {
        List<String> collected = new ArrayList<>();
        for (int j = from - 1; j >= 0 && collected.size() < 4; j--) {
            String line = lines[j].trim();
            if (line.isEmpty()) continue;
            if (isStopLine(line) || isInstitutional(line)) break;
            if (FORM_HINT_LINE.matcher(line).matches() || TITLE_LABEL_LINE.matcher(line).matches()) break;
            if (isNameLine(line) || isCapsNameLine(line) || FioFinder.isNameListLine(line)) break;
            if (WORK_TYPE_HEADING.matcher(line).matches()) break;
            collected.add(0, line);
        }
        return collected;
    }

    /**
     * У части макетов название стоит НАД именем студента, между шапкой вуза
     * и подписью. Собираем строки вверх от имени до первой институциональной.
     */
    private static String findTitleBeforeAuthorLine(String text) {
        String[] lines = text.split("\n");

        for (int i = 1; i < lines.length; i++) {
            if (!isNameLine(lines[i]) && !isCapsNameLine(lines[i])) continue;

            // Только ПЕРВОЕ имя на странице. Ниже идут подписи руководителя
            // и рецензента, и текст над ними — это их должности, а не название.
            String candidate = clean(String.join(" ", collectBackwards(lines, i)));
            if (candidate.length() >= 20 && candidate.split("\\s+").length >= 3
                    && !looksLikeProse(candidate)) {
                return candidate;
            }
            return "";   // разбираем только первое имя, дальше не идём
        }
        return "";
    }

    /**
     * Похожа ли страница на титульный лист вообще.
     * <p>
     * Нужно, чтобы разрешать последний способ поиска названия — «любая фраза
     * в кавычках. На титульном листе, не содержащем ролевых заголовков, этот
     * способ обеспечивает корректный результат; на странице содержательной
     * части работы он приводит к выбору произвольной цитаты.
     *
     * @param text анализируемый текст
     * @return {@code true}, если текст содержит признаки титульного листа
     */
    public static boolean hasTitlePageMarkers(String text) {
        if (text == null || text.isBlank()) return false;

        // Признаки определяются только в верхней части страницы. При анализе
        // всего текста работа без титульного листа удовлетворяет условию
        // из-за вхождений соответствующих слов в содержательной части.
        String head = text.substring(0, Math.min(text.length(), 1000));
        for (String line : head.split("\n")) {
            if (WORK_TYPE_HEADING.matcher(line.trim()).matches()) return true;
        }
        String lower = head.toLowerCase(Locale.ROOT);
        return lower.contains("университет") || lower.contains("university")
                || lower.contains("факультет") || lower.contains("faculty")
                || lower.contains("министерств") || lower.contains("правительств")
                || lower.contains("government") || lower.contains("школа экономики")
                || lower.contains("school of economics");
    }

    /**
     * Существительные, однозначно указывающие на наименование организации
     * или её подразделения.
     * <p>
     * Перечень намеренно узкий и не совпадает с {@link #NOISE_CONTEXT}: тот
     * применяется к контексту перед кавычками, где допустима избыточность.
     * При классификации строки избыточность недопустима — слова «компания»,
     * «программа», «направление» встречаются в наименованиях работ
     * («Развитие бренда работодателя Компании X ...»), и их включение
     * приводило к обрыву сбора наименования.
     */
    private static final Pattern INSTITUTION_LINE = Pattern.compile(
            ".*(?:университет|институт|факультет|кафедр|департамент|академи|колледж|лице"
                    + "|высшая\\s+школа|школа\\s+экономики|министерств|правительств"
                    + "|university|faculty|department|institute|school\\s+of).*",
            BASE);

    /** Строка с наименованием организации — граница блока с наименованием работы. */
    private static boolean isInstitutional(String line) {
        if (INSTITUTION_LINE.matcher(line).matches()) return true;
        // Строка из одних лишь институциональных слов: «Economics», «Higher School»
        String[] words = line.trim().split("[\\s,]+");
        if (words.length == 0 || words.length > 4) return false;
        for (String word : words) {
            if (!FioFinder.isInstitutionalWord(word)) return false;
        }
        return true;
    }

    /**
     * Поясняющая строка бланка, размещаемая под заполняемым полем:
     * «Ф.И.О.», «степень, звание, должность Ф.И.О.», «Подпись, Дата».
     * В состав наименования работы не входит и завершает его сбор.
     */
    private static final Pattern FORM_HINT_LINE = Pattern.compile(
            "^\\s*(?:[«\"]?(?:ф\\.?\\s?и\\.?\\s?о\\.?|и\\.?\\s?о\\.?\\s+фамилия|фамилия|инициалы"
                    + "|подпись|дата|степень|звание|должность|расшифровка|уч[её]ная\\s+степень"
                    + "|last\\s+name|first\\s+name|signature|position|academic\\s+degree)"
                    + "[»\"]?[\\s,;.\\-]*)+$",
            BASE);

    /** Подпись к полю с наименованием работы: «Название темы», «Тема работы». */
    private static final Pattern TITLE_LABEL_LINE = Pattern.compile(
            "^\\s*(?:название\\s+(?:темы|работы)|тема\\s+(?:работы|вкр|исследования)"
                    + "|thesis\\s+title|title\\s+of\\s+the\\s+(?:thesis|work))[:.\\s]*$",
            BASE);

    /** Строка, целиком состоящая из имени человека (латиница или кириллица). */
    private static boolean isNameLine(String line) {
        return FioFinder.parseNameLine(line) != null;
    }

    /** Имя, набранное капслоком, — на таких титульниках капсом набрано всё. */
    private static boolean isCapsNameLine(String line) {
        return FioFinder.parseCapsNameLine(line) != null;
    }

    /**
     * Отсеивает связный текст, попавший в кандидаты.
     * <p>
     * Нужно для работ, у которых титульного листа нет вовсе — творческие
     * проекты начинаются прямо с текста, и без этой проверки его первый абзац
     * уезжает в колонку «название работы».
     */
    private static boolean looksLikeProse(String candidate) {
        // Пороги подняты: настоящие названия ВКР бывают очень длинными —
        // «...на примере Toyota Motor Corporation и Nissan Motor Corporation
        // в Японии и Северной Америке» это 28 слов, и это законное название.
        if (candidate.length() > 320) return true;
        if (candidate.split("\\s+").length > 40) return true;
        // точка в середине с продолжением со строчной буквы — признак фразы,
        // а не заголовка (в названиях точка обычно только разделяет части)
        return candidate.matches(".*[.!?]\\s+[а-яёa-z].*");
    }

    private static boolean isStopLine(String line) {
        return STOP_LINE.matcher(line).matches() || STOP_LINE_EN.matcher(line).matches();
    }

    private static boolean isNoise(String candidate, String text, int quoteStart) {
        String lower = candidate.toLowerCase(Locale.ROOT);
        for (String bad : NOISE_VALUE) {
            if (lower.equals(bad)) return true;
        }
        // название работы почти всегда содержит строчные буквы;
        // капслоком набирают вузы и программы
        if (candidate.equals(candidate.toUpperCase(Locale.ROOT))) return true;

        String before = text.substring(Math.max(0, quoteStart - 60), quoteStart)
                .toLowerCase(Locale.ROOT);
        for (String bad : NOISE_CONTEXT) {
            if (before.contains(bad)) return true;
        }
        return false;
    }

    private static String clean(String raw) {
        if (raw == null) return "";
        String s = raw.replaceAll("\\s+", " ").trim();
        s = s.replaceAll("^[\\s:\\-]+", "").replaceAll("\\s+$", "");
        s = stripSurroundingQuotes(s);
        s = s.replaceAll("(?i)^(?:на\\s+тему|тема|topic|title)[:\\s]+", "");
        s = s.replaceAll("\\s*,\\s*$", "").trim();
        return s.length() < 6 ? "" : s;
    }

    /**
     * Снимает кавычки, обрамляющие наименование целиком.
     * <p>
     * Безусловное удаление кавычек по краям недопустимо: наименование может
     * оканчиваться закавыченной частью, и завершающая кавычка относится
     * к ней, а не к обрамлению наименования.
     */
    private static String stripSurroundingQuotes(String value) {
        String s = value;
        boolean paired = (s.startsWith("«") && s.endsWith("»"))
                || (s.startsWith("\"") && s.endsWith("\""));
        if (paired && s.length() > 2) {
            String inner = s.substring(1, s.length() - 1).trim();
            if (count(inner, '«') == count(inner, '»')) return inner;
        }
        if (s.startsWith("«") && count(s, '»') == 0) return s.substring(1).trim();
        if (s.endsWith("»") && count(s, '«') == 0) return s.substring(0, s.length() - 1).trim();
        return s;
    }

    private static int count(String value, char symbol) {
        int total = 0;
        for (int i = 0; i < value.length(); i++) {
            if (value.charAt(i) == symbol) total++;
        }
        return total;
    }
}
