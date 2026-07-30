package com.thesis.extractor.model;

/**
 * Строка итоговой таблицы.
 * <p>
 * Обычный POJO без JavaFX-свойств: так консольный режим запускается через
 * {@code java -jar} вообще без JavaFX на classpath, а TableView всё равно
 * читает эти поля — PropertyValueFactory умеет работать с простыми геттерами.
 */
public class ExtractionResult {

    private String fileName = "";
    private String workTitle = "";
    private String authorName = "";
    private String supervisorName = "";
    private String supervisorPosition = "";
    private String status = "";
    private String method = "";
    private String llmFields = "";
    private String errorMessage = "";

    public ExtractionResult() {
    }

    public static ExtractionResult error(String fileName, String message) {
        ExtractionResult r = new ExtractionResult();
        r.setFileName(fileName);
        r.setStatus("ERROR");
        r.setErrorMessage(message);
        return r;
    }

    /** SUCCESS — найдены все три поля, PARTIAL — часть, EMPTY — ничего. */
    public void recomputeStatus() {
        int filled = 0;
        if (!isBlank(workTitle)) filled++;
        if (!isBlank(authorName)) filled++;
        if (!isBlank(supervisorName)) filled++;

        if (filled == 3) status = "SUCCESS";
        else if (filled > 0) status = "PARTIAL";
        else status = "EMPTY";
    }

    private static boolean isBlank(String s) {
        return s == null || s.isBlank();
    }

    private static String orEmpty(String s) {
        return s == null ? "" : s;
    }

    public String getFileName() { return fileName; }
    public void setFileName(String v) { this.fileName = orEmpty(v); }

    public String getWorkTitle() { return workTitle; }
    public void setWorkTitle(String v) { this.workTitle = orEmpty(v); }

    public String getAuthorName() { return authorName; }
    public void setAuthorName(String v) { this.authorName = orEmpty(v); }

    public String getSupervisorName() { return supervisorName; }
    public void setSupervisorName(String v) { this.supervisorName = orEmpty(v); }

    /**
     * Должность научного руководителя в том виде, в каком она указана
     * на титульном листе. Может включать учёную степень и звание, если
     * они приведены в том же блоке подписи.
     */
    public String getSupervisorPosition() { return supervisorPosition; }
    public void setSupervisorPosition(String v) { this.supervisorPosition = orEmpty(v); }

    public String getStatus() { return status; }
    public void setStatus(String v) { this.status = orEmpty(v); }

    /** Чем добыты поля: RULES, RULES+LLM или LLM — нужно для аудита качества. */
    public String getMethod() { return method; }
    public void setMethod(String v) { this.method = orEmpty(v); }

    /**
     * Перечень полей, заполненных языковой моделью.
     * <p>
     * Значения, полученные от языковой модели, выводятся в отдельный столбец
     * результирующей таблицы и подлежат проверке.
     */
    public String getLlmFields() { return llmFields; }
    public void setLlmFields(String v) { this.llmFields = orEmpty(v); }

    public String getErrorMessage() { return errorMessage; }
    public void setErrorMessage(String v) { this.errorMessage = orEmpty(v); }
}
