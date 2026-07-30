package com.thesis.extractor.extract;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Детерминированное извлечение полей титульного листа на основе ролевых
 * якорей и шаблонов ФИО.
 * <p>
 * Каждое найденное ФИО связывается с ближайшим предшествующим ролевым
 * заголовком, а не выбирается по порядку следования в тексте. Такой подход
 * обусловлен структурой типового титульного листа: подпись располагается
 * под наименованием роли. Это позволяет отличить научного руководителя от
 * подписанта блока «УТВЕРЖДАЮ» и от соруководителя.
 *
 * @see RoleAnchor
 * @see FioFinder
 */
public final class RuleBasedExtractor {

    /** Максимальное расстояние от ФИО до предшествующего ролевого заголовка, символов. */
    private static final int MAX_LOOK_BACK = 700;

    /** Максимальное расстояние поиска ФИО после ролевого заголовка, символов. */
    private static final int MAX_LOOK_FORWARD = 400;

    /**
     * Максимальное расстояние поиска ФИО перед ролевым заголовком, символов.
     * <p>
     * Значение существенно меньше {@link #MAX_LOOK_FORWARD}, поскольку подпись
     * располагается под наименованием роли. При симметричном радиусе заголовок
     * «Academic supervisor» связывался с ФИО студента, размещённым в верхней
     * части страницы без наименования роли.
     */
    private static final int MAX_RESCUE_BACK = 120;

    private RuleBasedExtractor() {
    }

    public static Extraction extract(String rawTitlePage) {
        String text = TextNormalizer.normalizeTitlePage(rawTitlePage);
        List<RoleAnchor> anchors = RoleAnchor.findAll(text);
        Extraction result = new Extraction(text, anchors);

        if (text.isBlank()) return result;

        // Резервный способ поиска названия по кавычкам применяется только к
        // страницам, содержащим признаки титульного листа. В противном случае
        // в результат попадает цитата из основного текста работы.
        boolean titlePageLike = !anchors.isEmpty() || TitleFinder.hasTitlePageMarkers(text);
        result.setWorkTitle(TitleFinder.find(text, titlePageLike), FieldSource.RULES);

        Map<Role, Fio> byRole = assignRoles(FioFinder.findAll(text), anchors);
        fillFromCapsLines(byRole, text, anchors);
        findUnlabelledCapsAuthor(byRole, text, anchors);

        Fio author = byRole.get(Role.AUTHOR);
        if (author != null) {
            result.setAuthorName(withCoAuthors(author, FioFinder.findAll(text), text),
                    FieldSource.RULES);
        }

        Fio supervisor = byRole.get(Role.SUPERVISOR);
        if (supervisor != null) {
            result.setSupervisorName(supervisor.canonical(), FieldSource.RULES);
            result.setSupervisorPosition(findPosition(text, anchors, supervisor));
        }

        return result;
    }

    /**
     * Определяет должность научного руководителя.
     * <p>
     * Должность располагается между наименованием роли и ФИО подписанта.
     *
     * @param text       нормализованный текст титульного листа
     * @param anchors    ролевые заголовки, упорядоченные по позиции
     * @param supervisor ФИО научного руководителя
     * @return должность либо пустая строка
     */
    private static String findPosition(String text, List<RoleAnchor> anchors, Fio supervisor) {
        RoleAnchor best = null;
        for (RoleAnchor anchor : anchors) {
            if (anchor.role() != Role.SUPERVISOR) continue;
            if (anchor.end() > supervisor.start()) break;
            best = anchor;
        }
        if (best == null || supervisor.start() - best.end() > MAX_LOOK_BACK) return "";

        return PositionFinder.between(text, best.end(), supervisor.start());
    }

    /**
     * Формирует перечень авторов для работ, выполненных коллективом.
     * <p>
     * Соавторы размещаются на титульном листе последовательными строками,
     * при этом в реестре ВКР каждому из них соответствует отдельная запись.
     * Критерий отнесения к соавторам намеренно строгий: между ФИО не должно
     * быть иных символов, кроме пробельных. Ослабление критерия приводит
     * к включению в перечень руководителя, подпись которого расположена ниже.
     *
     * @param author  ФИО, определённое как основной автор
     * @param people  все ФИО, найденные на титульном листе
     * @param text    нормализованный текст титульного листа
     * @return перечень авторов, разделённых символом «;»
     */
    private static String withCoAuthors(Fio author, List<Fio> people, String text) {
        StringBuilder sb = new StringBuilder(author.canonical());
        int previousEnd = author.end();

        for (Fio next : people) {
            if (next.start() < previousEnd) continue;
            if (!text.substring(previousEnd, next.start()).isBlank()) break;

            sb.append("; ").append(next.canonical());
            previousEnd = next.end();
        }
        return sb.toString();
    }

    /**
     * Связывает ролевые заголовки и ФИО при двухколоночной вёрстке подписей.
     * <p>
     * Если блоки подписей размещены в двух колонках, извлечённый текст содержит
     * сначала последовательность ролевых заголовков, затем последовательность
     * ФИО. Правило ближайшего предшествующего заголовка в этом случае даёт
     * смещение на одну позицию. При наличии N последовательных заголовков и
     * следующих за ними ровно N ФИО связывание выполняется попарно по порядку.
     *
     * @param people   все ФИО, найденные на титульном листе
     * @param anchors  ролевые заголовки, упорядоченные по позиции
     * @param assigned карта уже связанных ФИО, дополняется методом
     * @param chosen   карта выбранных исполнителей ролей, дополняется методом
     */
    private static void pairColumnRuns(List<Fio> people, List<RoleAnchor> anchors,
                                       Map<Fio, Role> assigned, Map<Role, Fio> chosen) {
        int i = 0;
        while (i < anchors.size()) {
            int j = i;
            while (j + 1 < anchors.size() && noNameBetween(people, anchors.get(j), anchors.get(j + 1))) {
                j++;
            }
            int anchorCount = j - i + 1;

            if (anchorCount >= 2) {
                int runEnd = anchors.get(j).end();
                int limit = j + 1 < anchors.size() ? anchors.get(j + 1).start() : Integer.MAX_VALUE;

                List<Fio> following = new ArrayList<>();
                for (Fio fio : people) {
                    if (fio.start() >= runEnd && fio.start() < limit && !assigned.containsKey(fio)) {
                        following.add(fio);
                    }
                }

                if (following.size() == anchorCount) {
                    for (int k = 0; k < anchorCount; k++) {
                        Role role = anchors.get(i + k).role();
                        Fio fio = following.get(k);
                        assigned.put(fio, role);
                        chosen.putIfAbsent(role, fio);
                    }
                }
            }
            i = j + 1;
        }
    }

    private static boolean noNameBetween(List<Fio> people, RoleAnchor left, RoleAnchor right) {
        for (Fio fio : people) {
            if (fio.start() >= left.end() && fio.start() < right.start()) return false;
        }
        return true;
    }

    /**
     * Определяет ФИО, набранные прописными буквами, в пределах области,
     * следующей за ролевым заголовком.
     * <p>
     * Отдельные титульные листы набраны прописными буквами полностью, включая
     * ФИО. Применение соответствующего шаблона ко всему тексту недопустимо:
     * название работы на таких листах также набрано прописными и содержит
     * сопоставимое число слов. Ограничение области поиска окрестностью
     * ролевого заголовка устраняет неоднозначность.
     */
    private static void fillFromCapsLines(Map<Role, Fio> chosen, String text,
                                          List<RoleAnchor> anchors) {
        for (Role needed : List.of(Role.AUTHOR, Role.SUPERVISOR)) {
            if (chosen.containsKey(needed)) continue;

            for (RoleAnchor anchor : anchors) {
                if (anchor.role() != needed) continue;

                int from = anchor.end();
                int to = Math.min(text.length(), from + MAX_LOOK_FORWARD);
                int cursor = from;
                for (String line : text.substring(from, to).split("\n")) {
                    int start = cursor;
                    cursor += line.length() + 1;

                    // Последовательно применяются два шаблона: ФИО прописными
                    // буквами и ФИО в конце строки, содержащей номер группы и
                    // курс. Оба избыточно широки для всего текста страницы,
                    // однако допустимы в окрестности ролевого заголовка.
                    String name = FioFinder.parseCapsNameLine(line);
                    if (name == null) name = FioFinder.parseTrailingName(line);
                    if (name == null) continue;

                    int offset = start + Math.max(0, line.indexOf(line.trim()));
                    chosen.put(needed, Fio.verbatim(name, offset, offset + name.length()));
                    break;
                }
                if (chosen.containsKey(needed)) break;
            }
        }
    }

    /**
     * Связывает найденные ФИО с ролями в три прохода.
     * <ol>
     *   <li>Каждое ФИО связывается с ближайшим предшествующим заголовком.</li>
     *   <li>Роли, оставшиеся незаполненными, связываются с ближайшим свободным
     *       ФИО в окрестности своего заголовка.</li>
     *   <li>Если автор не определён, применяется поиск ФИО без наименования
     *       роли (см. {@link #findUnlabelledAuthor}).</li>
     * </ol>
     *
     * @param people  все ФИО, найденные на титульном листе
     * @param anchors ролевые заголовки, упорядоченные по позиции
     * @return соответствие ролей и определённых для них ФИО
     */
    private static Map<Role, Fio> assignRoles(List<Fio> people, List<RoleAnchor> anchors) {
        Map<Role, Fio> chosen = new EnumMap<>(Role.class);
        if (people.isEmpty() || anchors.isEmpty()) return chosen;

        Map<Fio, Role> assigned = new LinkedHashMap<>();

        pairColumnRuns(people, anchors, assigned, chosen);

        for (Fio fio : people) {
            if (assigned.containsKey(fio)) continue;
            RoleAnchor best = null;
            for (RoleAnchor a : anchors) {
                if (a.end() > fio.start()) break;   // заголовки упорядочены по позиции
                if (fio.start() - a.end() > MAX_LOOK_BACK) continue;
                best = a;                           // последний подходящий и есть ближайший
            }
            if (best != null) {
                assigned.put(fio, best.role());
                // Подписантом роли считается первое ФИО, следующее за заголовком
                chosen.putIfAbsent(best.role(), fio);
            }
        }

        for (Role needed : List.of(Role.AUTHOR, Role.SUPERVISOR)) {
            if (chosen.containsKey(needed)) continue;
            Fio rescued = rescue(needed, people, anchors, assigned);
            if (rescued != null) {
                assigned.put(rescued, needed);
                chosen.put(needed, rescued);
            }
        }

        if (!chosen.containsKey(Role.AUTHOR)) {
            Fio unlabelled = findUnlabelledAuthor(people, anchors, assigned);
            if (unlabelled != null) chosen.put(Role.AUTHOR, unlabelled);
        }

        return chosen;
    }

    /**
     * Определяет ФИО автора, набранное прописными буквами и не сопровождаемое
     * наименованием роли.
     * <p>
     * Поиск ограничен областью до первого ролевого заголовка, не относящегося
     * к автору, что исключает ошибочное определение руководителя или рецензента.
     */
    private static void findUnlabelledCapsAuthor(Map<Role, Fio> chosen, String text,
                                                 List<RoleAnchor> anchors) {
        if (chosen.containsKey(Role.AUTHOR)) return;

        int limit = text.length();
        for (RoleAnchor a : anchors) {
            if (a.role() != Role.AUTHOR) limit = Math.min(limit, a.start());
        }

        int cursor = 0;
        for (String line : text.split("\n")) {
            int start = cursor;
            cursor += line.length() + 1;
            if (start >= limit) break;

            String name = FioFinder.parseCapsNameLine(line);
            if (name == null) continue;
            chosen.put(Role.AUTHOR, Fio.verbatim(name, start, start + name.length()));
            return;
        }
    }

    /**
     * Определяет ФИО автора, не сопровождаемое наименованием роли.
     * <p>
     * На ряде титульных листов ФИО студента размещается отдельной строкой под
     * реквизитами организации, выше наименования работы. Результатом является
     * первое ФИО, расположенное до первого ролевого заголовка, не относящегося
     * к автору, и не связанное с иной ролью на предшествующих проходах.
     * Указанные ограничения исключают выбор подписанта блока «УТВЕРЖДАЮ»,
     * который к этому моменту уже связан с ролью {@link Role#APPROVER}.
     *
     * @return ФИО автора либо {@code null}, если определить его не удалось
     */
    private static Fio findUnlabelledAuthor(List<Fio> people, List<RoleAnchor> anchors,
                                            Map<Fio, Role> assigned) {
        int firstForeignAnchor = Integer.MAX_VALUE;
        for (RoleAnchor a : anchors) {
            if (a.role() != Role.AUTHOR) {
                firstForeignAnchor = Math.min(firstForeignAnchor, a.start());
            }
        }

        for (Fio fio : people) {
            if (assigned.containsKey(fio)) continue;
            if (fio.start() >= firstForeignAnchor) continue;
            return fio;
        }
        return null;
    }

    /**
     * Выполняет поиск ближайшего несвязанного ФИО в окрестности заголовков
     * заданной роли.
     *
     * @return ближайшее подходящее ФИО либо {@code null}
     */
    private static Fio rescue(Role role, List<Fio> people, List<RoleAnchor> anchors,
                              Map<Fio, Role> assigned) {
        List<RoleAnchor> ours = new ArrayList<>();
        for (RoleAnchor a : anchors) {
            if (a.role() == role) ours.add(a);
        }
        if (ours.isEmpty()) return null;

        Fio best = null;
        int bestDistance = Integer.MAX_VALUE;

        for (RoleAnchor a : ours) {
            for (Fio fio : people) {
                if (assigned.containsKey(fio)) continue;
                boolean forward = fio.start() >= a.end();
                int distance = forward ? fio.start() - a.end() : a.start() - fio.end();
                int limit = forward ? MAX_LOOK_FORWARD : MAX_RESCUE_BACK;
                if (distance < 0 || distance > limit) continue;
                if (distance < bestDistance) {
                    bestDistance = distance;
                    best = fio;
                }
            }
        }
        return best;
    }
}
