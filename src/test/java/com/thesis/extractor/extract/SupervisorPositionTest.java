package com.thesis.extractor.extract;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Извлечение должности научного руководителя. Макеты соответствуют реальным
 * титульным листам: должность располагается между наименованием роли и ФИО
 * и перемежается поясняющими строками бланка.
 */
class SupervisorPositionTest {

    @Test
    @DisplayName("Поясняющие строки бланка в должность не входят")
    void skipsFormHints() {
        String text = """
                НАЦИОНАЛЬНЫЙ ИССЛЕДОВАТЕЛЬСКИЙ УНИВЕРСИТЕТ
                «ВЫСШАЯ ШКОЛА ЭКОНОМИКИ»

                Выпускная квалификационная работа
                на тему «Система пропусков на частную территорию»

                Научный руководитель
                Руководитель департамента
                программной инженерии ФКН
                        Должность, место работы
                кандидат экономических наук, доцент
                         ученая степень, ученое звание
                С.А. Лебедев
                                   И.О. Фамилия
                """;

        Extraction e = RuleBasedExtractor.extract(text);

        assertEquals("Лебедев С.А.", e.getSupervisorName());
        assertEquals("Руководитель департамента программной инженерии ФКН "
                + "кандидат экономических наук, доцент", e.getSupervisorPosition());
    }

    @Test
    @DisplayName("Должность на одной строке с наименованием роли")
    void positionOnSameLine() {
        String text = """
                National Research University
                Higher School of Economics

                Master's Thesis

                Skill-Biased Technological Change and Educational Incentives

                Supervisor: Assoc. Prof. Dmitry Veselov
                """;

        Extraction e = RuleBasedExtractor.extract(text);

        assertEquals("Dmitry Veselov", e.getSupervisorName());
        assertEquals("Assoc. Prof.", e.getSupervisorPosition());
    }

    @Test
    @DisplayName("Должность отсутствует, если между ролью и ФИО ничего нет")
    void emptyWhenNoPosition() {
        String text = """
                МИНИСТЕРСТВО НАУКИ И ВЫСШЕГО ОБРАЗОВАНИЯ РОССИЙСКОЙ ФЕДЕРАЦИИ

                ДИПЛОМНАЯ РАБОТА
                на тему «Автоматизация складского учёта»

                Выполнил
                Кузнецов Д.А.

                Научный руководитель
                Морозова Е.В.
                """;

        Extraction e = RuleBasedExtractor.extract(text);

        assertEquals("Морозова Е.В.", e.getSupervisorName());
        assertEquals("", e.getSupervisorPosition());
    }
}
