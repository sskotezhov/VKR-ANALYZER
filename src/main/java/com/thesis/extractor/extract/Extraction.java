package com.thesis.extractor.extract;

import java.util.ArrayList;
import java.util.List;

/**
 * Результат разбора титульного листа правилами.
 * Хранит не только значения, но и нормализованный текст с якорями,
 * чтобы гибридный слой мог собрать компактное окно для LLM.
 */
public class Extraction {

    private final String normalizedText;
    private final List<RoleAnchor> anchors;

    private String workTitle = "";
    private String authorName = "";
    private String supervisorName = "";
    private String supervisorPosition = "";

    private FieldSource titleSource = FieldSource.NONE;
    private FieldSource authorSource = FieldSource.NONE;
    private FieldSource supervisorSource = FieldSource.NONE;

    public Extraction(String normalizedText, List<RoleAnchor> anchors) {
        this.normalizedText = normalizedText == null ? "" : normalizedText;
        this.anchors = anchors == null ? List.of() : anchors;
    }

    /**
     * Окно вокруг якорей заданной роли — контекст слева и справа,
     * который уходит в LLM вместо всей страницы. Если якоря нет, отдаём начало
     * страницы: название работы обычно в верхней трети.
     */
    public String windowFor(Role role, int radius) {
        List<RoleAnchor> matching = new ArrayList<>();
        for (RoleAnchor a : anchors) {
            if (a.role() == role) matching.add(a);
        }
        if (matching.isEmpty()) {
            return normalizedText.substring(0, Math.min(normalizedText.length(), radius * 3));
        }

        int from = Integer.MAX_VALUE;
        int to = Integer.MIN_VALUE;
        for (RoleAnchor a : matching) {
            from = Math.min(from, a.start() - radius);
            to = Math.max(to, a.end() + radius);
        }
        from = Math.max(0, from);
        to = Math.min(normalizedText.length(), to);
        return normalizedText.substring(from, to).trim();
    }

    /** Окно для названия работы: шапка страницы, где стоит «на тему». */
    public String titleWindow(int radius) {
        int len = normalizedText.length();
        return normalizedText.substring(0, Math.min(len, Math.max(radius * 3, 600)));
    }

    /**
     * Определяет, содержит ли разобранная страница признаки титульного листа.
     * <p>
     * Проверка выполняется перед обращением к языковой модели. Отдельные
     * документы не содержат титульного листа, и в разбор поступает текст
     * содержательной части. На таком входе модель формирует значения,
     * не соответствующие документу, поэтому обращение к ней не производится.
     *
     * @return {@code true}, если страница содержит признаки титульного листа
     */
    public boolean looksLikeTitlePage() {
        return !anchors.isEmpty() || TitleFinder.hasTitlePageMarkers(normalizedText);
    }

    public boolean isComplete() {
        return !workTitle.isBlank() && !authorName.isBlank() && !supervisorName.isBlank();
    }

    public int filledCount() {
        int n = 0;
        if (!workTitle.isBlank()) n++;
        if (!authorName.isBlank()) n++;
        if (!supervisorName.isBlank()) n++;
        return n;
    }

    public String getNormalizedText() { return normalizedText; }
    public List<RoleAnchor> getAnchors() { return anchors; }

    public String getWorkTitle() { return workTitle; }
    public String getAuthorName() { return authorName; }
    public String getSupervisorName() { return supervisorName; }

    public String getSupervisorPosition() { return supervisorPosition; }

    public void setSupervisorPosition(String v) {
        if (v != null && !v.isBlank()) this.supervisorPosition = v.trim();
    }

    public FieldSource getTitleSource() { return titleSource; }
    public FieldSource getAuthorSource() { return authorSource; }
    public FieldSource getSupervisorSource() { return supervisorSource; }

    public void setWorkTitle(String v, FieldSource s) {
        if (v != null && !v.isBlank()) {
            this.workTitle = v.trim();
            this.titleSource = s;
        }
    }

    public void setAuthorName(String v, FieldSource s) {
        if (v != null && !v.isBlank()) {
            this.authorName = v.trim();
            this.authorSource = s;
        }
    }

    public void setSupervisorName(String v, FieldSource s) {
        if (v != null && !v.isBlank()) {
            this.supervisorName = v.trim();
            this.supervisorSource = s;
        }
    }
}
