package com.thesis.extractor.extract;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Ролевой якорь — найденная в тексте подпись-заголовок вроде «Научный руководитель».
 * Вокруг якоря строится окно, в котором ищется ФИО, и оно же уходит в LLM,
 * если правила не справились.
 */
public record RoleAnchor(Role role, int start, int end, String matched) {

    private record Rule(Role role, Pattern pattern) {
    }

    /**
     * Порядок здесь не влияет на результат — пересечения снимаются в {@link #findAll},
     * где более длинное совпадение вытесняет вложенное. Именно поэтому
     * «Академический руководитель» побеждает голое «Руководитель».
     */
    private static final List<Rule> RULES = List.of(
            // ── Утверждающие: ищем их явно, чтобы исключить из кандидатов ──
            rule(Role.APPROVER, "утверждаю"),
            rule(Role.APPROVER, "академическ\\w*\\s+руководител\\w*"),
            rule(Role.APPROVER, "заведующ\\w*\\s+кафедрой"),
            rule(Role.APPROVER, "зав\\.?\\s*кафедрой"),
            rule(Role.APPROVER, "декан\\w*\\s+факультета"),
            rule(Role.APPROVER, "директор\\w*\\s+(?:института|департамента|филиала|центра)"),
            rule(Role.APPROVER, "допустить\\s+к\\s+защите"),
            rule(Role.APPROVER, "к\\s+защите\\s+допус\\w+"),

            // ── Соруководитель / консультант / рецензент ──
            rule(Role.CO_SUPERVISOR, "со-?руководител\\w*"),
            rule(Role.CO_SUPERVISOR, "второй\\s+руководител\\w*"),
            rule(Role.CONSULTANT, "консультант\\w*"),
            rule(Role.CONSULTANT, "нормоконтрол\\w*"),
            rule(Role.REVIEWER, "рецензент\\w*"),
            rule(Role.REVIEWER, "оппонент\\w*"),

            // ── Научный руководитель ──
            rule(Role.SUPERVISOR, "научн\\w*\\s+руководител\\w*"),
            rule(Role.SUPERVISOR, "научн\\w*\\.?\\s*рук\\w*\\.?"),
            rule(Role.SUPERVISOR, "руководител\\w*\\s+вкр"),
            rule(Role.SUPERVISOR, "руководител\\w*\\s+(?:выпускной|дипломн\\w+|курсов\\w+|магистерск\\w+)"),
            rule(Role.SUPERVISOR, "руководител\\w*\\s+(?:работы|проекта|практики)"),
            // Голое «Руководитель», но не «Руководитель департамента/кафедры/программы» —
            // это должность подписанта, а не его роль на титульнике.
            // (?!\w) обязательно: без него \w* отступит назад и обойдёт проверку следом.
            rule(Role.SUPERVISOR, "руководител\\w*(?!\\w)(?!\\s*(?:департамент|кафедр|программ|отдел|направлен|"
                    + "образовательн|институт|центр|лаборатор|компани|организац|предприят|группы|проекта\\s+от))"),

            // ── Автор работы ──
            rule(Role.AUTHOR, "выполнил\\w*(?:\\s*\\(\\w+\\))?"),
            rule(Role.AUTHOR, "работу\\s+выполнил\\w*"),
            rule(Role.AUTHOR, "автор\\w*(?:\\s+(?:работы|вкр|проекта))?"),
            rule(Role.AUTHOR, "исполнител\\w*"),
            rule(Role.AUTHOR, "студент\\w*"),
            rule(Role.AUTHOR, "обучающ\\w+ся"),
            rule(Role.AUTHOR, "дипломник\\w*"),
            rule(Role.AUTHOR, "магистрант\\w*"),
            rule(Role.AUTHOR, "аспирант\\w*"),

            // ── Англоязычные титульные листы ──
            // Осторожно: «Academic supervisor» по-английски — это как раз научный
            // руководитель, тогда как русский «Академический руководитель» —
            // подписант из блока «УТВЕРЖДАЮ». Роли противоположные, поэтому
            // формулировки разведены по языкам, а не переведены механически.
            rule(Role.SUPERVISOR, "(?:scientific|academic|research|thesis|graduate)\\s+supervisor"),
            rule(Role.SUPERVISOR, "(?:scientific|academic|research)\\s+advis[eo]r"),
            rule(Role.SUPERVISOR, "supervised\\s+by"),
            rule(Role.SUPERVISOR, "supervisor(?!'s\\s+full)"),
            rule(Role.CO_SUPERVISOR, "co-?supervisor"),
            rule(Role.CONSULTANT, "consultant"),
            rule(Role.REVIEWER, "reviewer"),
            rule(Role.REVIEWER, "examiner"),
            rule(Role.APPROVER, "approved\\s+by"),
            rule(Role.APPROVER, "head\\s+of\\s+(?:the\\s+)?(?:department|school|chair)"),
            rule(Role.APPROVER, "dean\\s+of"),
            rule(Role.AUTHOR, "submitted\\s+by"),
            rule(Role.AUTHOR, "prepared\\s+by"),
            rule(Role.AUTHOR, "written\\s+by"),
            rule(Role.AUTHOR, "student'?s?"),
            rule(Role.AUTHOR, "author"),
            rule(Role.AUTHOR, "applicant"),
            // «BY» отдельной строкой над именем студента. Требование целой строки
            // обязательно: как слово «by» встречается в тексте на каждом шагу.
            rule(Role.AUTHOR, "(?m)^\\s*by\\s*:?\\s*$")
    );

    private static Rule rule(Role role, String regex) {
        // UNICODE_CHARACTER_CLASS обязателен: иначе \w — это ASCII [a-zA-Z0-9_],
        // и «руководител\w*» не подхватит кириллическое окончание.
        return new Rule(role, Pattern.compile(regex,
                Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE | Pattern.UNICODE_CHARACTER_CLASS));
    }

    public static List<RoleAnchor> findAll(String text) {
        if (text == null || text.isEmpty()) return List.of();

        List<RoleAnchor> raw = new ArrayList<>();
        for (Rule r : RULES) {
            Matcher m = r.pattern().matcher(text);
            while (m.find()) {
                if (m.end() > m.start()) {
                    raw.add(new RoleAnchor(r.role(), m.start(), m.end(), m.group()));
                }
            }
        }

        // Длинное совпадение вытесняет вложенное или пересекающееся более короткое.
        raw.sort((a, b) -> {
            int byLength = Integer.compare(b.length(), a.length());
            return byLength != 0 ? byLength : Integer.compare(a.start(), b.start());
        });

        List<RoleAnchor> kept = new ArrayList<>();
        boolean[] taken = new boolean[text.length()];
        for (RoleAnchor a : raw) {
            boolean clash = false;
            for (int i = a.start(); i < a.end() && !clash; i++) {
                if (taken[i]) clash = true;
            }
            if (clash) continue;
            for (int i = a.start(); i < a.end(); i++) taken[i] = true;
            kept.add(a);
        }

        kept.sort((a, b) -> Integer.compare(a.start(), b.start()));
        return kept;
    }

    public int length() {
        return end - start;
    }
}
