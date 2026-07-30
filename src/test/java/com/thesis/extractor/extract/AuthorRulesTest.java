package com.thesis.extractor.extract;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Правила для поля «автор». Все случаи взяты с реальных титульных листов
 * выборки — это самое слабое из трёх полей, и каждый шаблон здесь
 * соответствует конкретной работе, на которой разбор ломался.
 */
class AuthorRulesTest {

    @Test
    @DisplayName("Работа трёх соавторов: в таблицу идут все, а не только первый")
    void collectsCoAuthors() {
        String text = """
                НАЦИОНАЛЬНЫЙ ИССЛЕДОВАТЕЛЬСКИЙ УНИВЕРСИТЕТ
                «ВЫСШАЯ ШКОЛА ЭКОНОМИКИ»
                Факультет социальных наук

                Побирченко Александра Александровна

                Андрюнина Татьяна Дмитриевна

                Андреева Ольга Геннадьевна

                ЧТО ДВИЖЕТ ЖЕНЩИНОЙ-ЛИДЕРОМ: ПСИХОАНАЛИТИЧЕСКИЙ ВЗГЛЯД

                Выпускная квалификационная работа - МАГИСТЕРСКАЯ ДИССЕРТАЦИЯ
                по направлению подготовки 37.04.01 «Психология»

                Рецензент
                Смирнова С.С.
                """;

        Extraction e = RuleBasedExtractor.extract(text);

        assertTrue(e.getAuthorName().contains("Побирченко Александра Александровна"),
                "первый автор: " + e.getAuthorName());
        assertTrue(e.getAuthorName().contains("Андрюнина Татьяна Дмитриевна"),
                "второй автор: " + e.getAuthorName());
        assertTrue(e.getAuthorName().contains("Андреева Ольга Геннадьевна"),
                "третий автор: " + e.getAuthorName());
    }

    @Test
    @DisplayName("Имя в хвосте строки с группой и курсом")
    void nameAtEndOfGroupLine() {
        String text = """
                NATIONAL RESEARCH UNIVERSITY
                HIGHER SCHOOL OF ECONOMICS
                Faculty of Computer Science

                BACHELOR'S THESIS
                Research Project on the Topic:
                Dialogue System for Medical Applications

                Submitted by the Student:
                group 223, 4th year of study Aleksanyan Emilia Davidovna

                Thesis Supervisor: Lazarev Mikhail Vladimirovich
                """;

        Extraction e = RuleBasedExtractor.extract(text);

        assertEquals("Aleksanyan Emilia Davidovna", e.getAuthorName());
        assertEquals("Lazarev Mikhail Vladimirovich", e.getSupervisorName());
    }

    @Test
    @DisplayName("Имя в названии института («им. А.Н. Тихонова») не считается подписантом")
    void institutionEponymIsNotAPerson() {
        String text = """
                НАЦИОНАЛЬНЫЙ ИССЛЕДОВАТЕЛЬСКИЙ УНИВЕРСИТЕТ
                «ВЫСШАЯ ШКОЛА ЭКОНОМИКИ»
                Московский институт электроники и математики им. А.Н. Тихонова

                Разработка системы мониторинга промышленных установок

                Отчёт по ВКР

                Студент
                Петров Пётр Петрович
                Руководитель
                Сидоров С.С.
                """;

        Extraction e = RuleBasedExtractor.extract(text);

        assertEquals("Петров Пётр Петрович", e.getAuthorName());
        assertEquals("Сидоров С.С.", e.getSupervisorName());
    }

    @Test
    @DisplayName("Заголовок руководителя не забирает имя студента, стоящее выше по странице")
    void supervisorDoesNotStealAuthorNameFromAbove() {
        String text = """
                FEDERAL STATE AUTONOMOUS EDUCATIONAL INSTITUTION
                NATIONAL RESEARCH UNIVERSITY HIGHER SCHOOL OF ECONOMICS
                Faculty of World Economy and International Affairs

                Arutyunova Stefaniya

                «The challenge of expanding soft power via education and culture»

                Bachelor Degree programme: «Economics and Politics in Asia»

                Academic supervisor
                """;

        Extraction e = RuleBasedExtractor.extract(text);

        // Имя вверху страницы принадлежит студенту: подпись руководителя идёт
        // ПОД своим заголовком, а не над ним.
        assertEquals("Arutyunova Stefaniya", e.getAuthorName());
        assertEquals("", e.getSupervisorName());
    }
}
