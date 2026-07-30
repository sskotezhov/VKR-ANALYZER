package com.thesis.extractor.service;

import com.thesis.extractor.extract.Extraction;
import com.thesis.extractor.extract.FieldSource;
import com.thesis.extractor.extract.Role;
import com.thesis.extractor.extract.RuleBasedExtractor;
import com.thesis.extractor.llm.LlmFieldFiller;
import com.thesis.extractor.model.ExtractionResult;

/**
 * Извлечение полей титульного листа по правилам с необязательным
 * дозаполнением средствами языковой модели.
 * <p>
 * Сначала применяются детерминированные правила. Если языковая модель
 * подключена и часть полей осталась незаполненной, для каждого такого поля
 * формируется отдельный запрос. В запрос передаётся фрагмент текста размером
 * {@value #WINDOW_RADIUS} символов в обе стороны от соответствующего ролевого
 * заголовка.
 *
 * @see RuleBasedExtractor
 * @see LlmFieldFiller
 */
public class HybridExtractor implements AutoCloseable {

    /** Сколько символов контекста брать слева и справа от якоря. */
    private static final int WINDOW_RADIUS = 300;

    private final LlmFieldFiller filler;

    /** Только правила: ни модели, ни GPU не требуется. */
    public HybridExtractor() {
        this(null);
    }

    public HybridExtractor(LlmFieldFiller filler) {
        this.filler = filler;
    }

    public boolean isLlmEnabled() {
        return filler != null;
    }

    public ExtractionResult extract(String titlePageText, String fileName) {
        ExtractionResult result = new ExtractionResult();
        result.setFileName(fileName);

        if (titlePageText == null || titlePageText.isBlank()) {
            result.setStatus("ERROR");
            result.setErrorMessage("Не удалось извлечь текст титульного листа "
                    + "(возможно, страница — скан без текстового слоя)");
            return result;
        }

        Extraction extraction = RuleBasedExtractor.extract(titlePageText);

        if (filler != null && !extraction.isComplete() && extraction.looksLikeTitlePage()) {
            fillGaps(extraction);
        }

        result.setWorkTitle(extraction.getWorkTitle());
        result.setAuthorName(extraction.getAuthorName());
        result.setSupervisorName(extraction.getSupervisorName());
        result.setSupervisorPosition(extraction.getSupervisorPosition());
        result.setMethod(describeMethod(extraction));
        result.setLlmFields(describeLlmFields(extraction));
        result.recomputeStatus();

        if (!extraction.isComplete()) {
            result.setErrorMessage(missingFields(extraction));
        }

        return result;
    }

    private void fillGaps(Extraction e) {
        if (e.getWorkTitle().isBlank()) {
            e.setWorkTitle(filler.askTitle(e.titleWindow(WINDOW_RADIUS)), FieldSource.LLM);
        }
        if (e.getAuthorName().isBlank()) {
            e.setAuthorName(filler.askAuthor(e.windowFor(Role.AUTHOR, WINDOW_RADIUS)), FieldSource.LLM);
        }
        if (e.getSupervisorName().isBlank()) {
            e.setSupervisorName(filler.askSupervisor(e.windowFor(Role.SUPERVISOR, WINDOW_RADIUS)),
                    FieldSource.LLM);
        }
    }

    private String describeMethod(Extraction e) {
        boolean rules = e.getTitleSource() == FieldSource.RULES
                || e.getAuthorSource() == FieldSource.RULES
                || e.getSupervisorSource() == FieldSource.RULES;
        boolean llm = e.getTitleSource() == FieldSource.LLM
                || e.getAuthorSource() == FieldSource.LLM
                || e.getSupervisorSource() == FieldSource.LLM;

        if (rules && llm) return "RULES+LLM";
        if (llm) return "LLM";
        if (rules) return "RULES";
        return "-";
    }

    /** Перечисляет поля, заполненные моделью, — их нужно проверять вручную. */
    private String describeLlmFields(Extraction e) {
        StringBuilder sb = new StringBuilder();
        if (e.getTitleSource() == FieldSource.LLM) sb.append("название, ");
        if (e.getAuthorSource() == FieldSource.LLM) sb.append("автор, ");
        if (e.getSupervisorSource() == FieldSource.LLM) sb.append("руководитель, ");
        return sb.length() == 0 ? "" : sb.substring(0, sb.length() - 2);
    }

    private String missingFields(Extraction e) {
        StringBuilder sb = new StringBuilder("Не найдено: ");
        int before = sb.length();
        if (e.getWorkTitle().isBlank()) sb.append("название, ");
        if (e.getAuthorName().isBlank()) sb.append("автор, ");
        if (e.getSupervisorName().isBlank()) sb.append("руководитель, ");
        if (sb.length() == before) return "";
        return sb.substring(0, sb.length() - 2);
    }

    @Override
    public void close() throws Exception {
        if (filler != null) filler.close();
    }
}
