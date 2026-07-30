package com.thesis.extractor.service;

import com.thesis.extractor.model.ExtractionResult;

/**
 * Состав столбцов результирующей таблицы.
 * <p>
 * Описание вынесено отдельно, чтобы выгрузка в CSV и в XLSX формировала
 * одинаковый набор столбцов в одинаковом порядке.
 */
public final class ResultColumns {

    /** Заголовки столбцов. */
    public static final String[] HEADERS = {
            "Файл",
            "Название работы",
            "Автор (исполнитель)",
            "Научный руководитель",
            "Должность руководителя",
            "Статус",
            "Метод",
            "Проверить (заполнено LLM)",
            "Комментарий"
    };

    /** Ширина столбцов в знаках, применяется при выгрузке в XLSX. */
    public static final int[] WIDTHS = {36, 60, 30, 28, 45, 10, 12, 22, 40};

    private ResultColumns() {
    }

    /**
     * Возвращает значения строки таблицы в порядке {@link #HEADERS}.
     *
     * @param result результат обработки одного документа
     * @return значения столбцов
     */
    public static String[] valuesOf(ExtractionResult result) {
        return new String[]{
                result.getFileName(),
                result.getWorkTitle(),
                result.getAuthorName(),
                result.getSupervisorName(),
                result.getSupervisorPosition(),
                result.getStatus(),
                result.getMethod(),
                result.getLlmFields(),
                result.getErrorMessage()
        };
    }
}
