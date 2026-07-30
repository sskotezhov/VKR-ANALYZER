package com.thesis.extractor.extract;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Проверки на типовых макетах титульных листов.
 * Тексты имитируют то, что реально отдают PDFBox и POI: без разметки,
 * со строками-подсказками бланка и «шумными» подписями.
 */
class RuleBasedExtractorTest {

    @Test
    @DisplayName("НИУ ВШЭ: подпись из блока УТВЕРЖДАЮ и соруководитель не должны попасть в таблицу")
    void hseTitlePage() {
        String text = """
                ПРАВИТЕЛЬСТВО РОССИЙСКОЙ ФЕДЕРАЦИИ
                НАЦИОНАЛЬНЫЙ ИССЛЕДОВАТЕЛЬСКИЙ УНИВЕРСИТЕТ
                «ВЫСШАЯ ШКОЛА ЭКОНОМИКИ»

                Факультет компьютерных наук
                Образовательная программа «Программная инженерия»

                УТВЕРЖДАЮ
                Академический руководитель
                образовательной программы
                «Программная инженерия»,
                старший преподаватель департамента
                __________________ Н.А. Павлочев

                Выпускная квалификационная работа

                на тему «Система пропусков на частную территорию. Серверная часть и Телеграмм
                бот»

                по направлению подготовки 09.03.04 «Программная инженерия»

                Научный руководитель
                Руководитель департамента
                программной инженерии ФКН
                        Должность, место работы
                кандидат экономических наук, доцент
                         ученая степень, ученое звание
                С.А. Лебедев
                                   И.О. Фамилия

                Выполнил
                студент группы   БПИ226
                4 курса бакалавриата
                Г.Р. Альберштейн
                                          И.О. Фамилия

                Соруководитель
                Главный архитектор АО «Сбербанк-Технологии»
                М.С. Левицкий
                                   И.О. Фамилия

                Москва 2026
                """;

        Extraction e = RuleBasedExtractor.extract(text);

        assertEquals("Система пропусков на частную территорию. Серверная часть и Телеграмм бот",
                e.getWorkTitle());
        assertEquals("Альберштейн Г.Р.", e.getAuthorName());
        assertEquals("Лебедев С.А.", e.getSupervisorName());
        assertTrue(e.isComplete());
    }

    @Test
    @DisplayName("Типовой ГОСТ-макет: ФИО полностью, фамилия перед инициалами")
    void plainGostTitlePage() {
        String text = """
                МИНИСТЕРСТВО НАУКИ И ВЫСШЕГО ОБРАЗОВАНИЯ РОССИЙСКОЙ ФЕДЕРАЦИИ
                Федеральное государственное бюджетное образовательное учреждение
                Кафедра информационных систем

                ВЫПУСКНАЯ КВАЛИФИКАЦИОННАЯ РАБОТА
                на тему: Разработка информационной системы учёта заявок

                Выполнил студент группы ИС-41
                Иванов Иван Иванович

                Научный руководитель
                канд. техн. наук, доцент
                Петров П.П.

                Нормоконтроль
                Сидорова А.В.

                Москва 2025
                """;

        Extraction e = RuleBasedExtractor.extract(text);

        assertEquals("Разработка информационной системы учёта заявок", e.getWorkTitle());
        assertEquals("Иванов Иван Иванович", e.getAuthorName());
        assertEquals("Петров П.П.", e.getSupervisorName());
    }

    @Test
    @DisplayName("Название без кавычек отдельным блоком под шапкой вида работы")
    void titleUnderHeadingWithoutQuotes() {
        String text = """
                ДИПЛОМНАЯ РАБОТА

                Автоматизация складского учёта на предприятии малого бизнеса

                по специальности 09.02.07 Информационные системы

                Автор работы ______________ Кузнецов Д.А.
                Руководитель работы ______________ Морозова Е.В.

                Санкт-Петербург 2025
                """;

        Extraction e = RuleBasedExtractor.extract(text);

        assertEquals("Автоматизация складского учёта на предприятии малого бизнеса", e.getWorkTitle());
        assertEquals("Кузнецов Д.А.", e.getAuthorName());
        assertEquals("Морозова Е.В.", e.getSupervisorName());
    }

    @Test
    @DisplayName("Заведующий кафедрой и рецензент не подменяют научного руководителя")
    void competingSignatoriesAreIgnored() {
        String text = """
                КУРСОВАЯ РАБОТА
                на тему «Анализ методов кластеризации текстовых данных»

                Зав. кафедрой
                профессор Белов Б.Б.

                Рецензент
                Григорьев Г.Г.

                Научный руководитель ВКР
                Смирнов С.С.

                Выполнила
                студентка 4 курса Орлова О.О.
                """;

        Extraction e = RuleBasedExtractor.extract(text);

        assertEquals("Анализ методов кластеризации текстовых данных", e.getWorkTitle());
        assertEquals("Орлова О.О.", e.getAuthorName());
        assertEquals("Смирнов С.С.", e.getSupervisorName());
    }

    @Test
    @DisplayName("Название образовательной программы в кавычках не принимается за тему работы")
    void programmeNameIsNotATitle() {
        String text = """
                Образовательная программа «Бизнес-информатика»
                Факультет «Высшая школа экономики»

                Выпускная квалификационная работа
                на тему «Оптимизация складской логистики торговой сети»

                Выполнил: Волков В.В.
                Научный руководитель: Зайцева З.З.
                """;

        Extraction e = RuleBasedExtractor.extract(text);

        assertEquals("Оптимизация складской логистики торговой сети", e.getWorkTitle());
        assertEquals("Волков В.В.", e.getAuthorName());
        assertEquals("Зайцева З.З.", e.getSupervisorName());
    }

    @Test
    @DisplayName("Строка-подсказка бланка «И.О. Фамилия» не считается человеком")
    void formPlaceholderIsNotAPerson() {
        String text = """
                Научный руководитель
                _______________ И.О. Фамилия
                Подпись, Дата

                Выполнил
                _______________ И.О. Фамилия
                Подпись, Дата
                """;

        Extraction e = RuleBasedExtractor.extract(text);

        assertEquals("", e.getAuthorName());
        assertEquals("", e.getSupervisorName());
    }

    @Test
    @DisplayName("Пустой титульный лист не роняет разбор")
    void blankInputIsSafe() {
        Extraction e = RuleBasedExtractor.extract("   \n\n  ");
        assertEquals("", e.getWorkTitle());
        assertEquals(0, e.filledCount());
    }
}
