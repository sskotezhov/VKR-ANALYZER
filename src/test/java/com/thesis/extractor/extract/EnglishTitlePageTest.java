package com.thesis.extractor.extract;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Англоязычные титульные листы НИУ ВШЭ. Тексты сняты с реальных ВКР из выборки:
 * четыре программы — четыре разных макета.
 */
class EnglishTitlePageTest {

    @Test
    @DisplayName("Имя студента без подписи роли, руководитель — Academic supervisor")
    void unlabelledAuthorAboveTitle() {
        String text = """
                FEDERAL STATE AUTONOMOUS EDUCATIONAL INSTITUTION FOR HIGHER EDUCATION NATIONAL RESEARCH UNIVERSITY HIGHER SCHOOL OF ECONOMICS
                Faculty of World Economy and International Affairs

                Abakhov Aleksandr

                Features of the Medical Device Market Structure in Japan in 2020-2024

                Bachelor Degree programme: «HSE and Kyung Hee University
                Double Degree Programme «Economics and Politics in Asia»»
                Field of study: 41.03.01 Foreign regional studies

                Academic supervisor
                Emelyanova O.N.,
                PhD in Economics, Assistant Professor, HSE University,

                Moscow, 2026
                Abstract
                This thesis examines the structure of Japan's medical device market.
                """;

        Extraction e = RuleBasedExtractor.extract(text);

        assertEquals("Features of the Medical Device Market Structure in Japan in 2020-2024",
                e.getWorkTitle());
        assertEquals("Abakhov Aleksandr", e.getAuthorName());
        assertEquals("Emelyanova O.N.", e.getSupervisorName());
    }

    @Test
    @DisplayName("Название в две строки капслоком, рецензент не подменяет руководителя")
    void multiLineTitleAndReviewer() {
        String text = """
                NATIONAL RESEARCH UNIVERSITY HIGHER SCHOOL OF ECONOMICS

                ST. PETERSBURG SCHOOL OF ECONOMICS AND MANAGEMENT

                Abarike Innocent Oyifioda, Bankole Toheeb Adebayo

                DIGITAL ENGAGEMENT STRATEGIES FOR AUDIENCE DEVELOPMENT IN

                NIGERIAN NATIONAL MUSEUMS

                Final Graduation Paper - MASTER'S THESIS, written

                in the field 38.04.02 «Management»

                degree programme «Arts and Culture Management»

                Reviewer

                Candidate of Economic Sciences, Associate

                Professor

                Marina Y. Berdina

                Supervisor

                Candidate of Economic Sciences,

                Associate Professor,

                E. L. Shekova

                St. Petersburg, 2026
                """;

        Extraction e = RuleBasedExtractor.extract(text);

        assertEquals("DIGITAL ENGAGEMENT STRATEGIES FOR AUDIENCE DEVELOPMENT IN NIGERIAN NATIONAL MUSEUMS",
                e.getWorkTitle());
        assertEquals("Abarike Innocent Oyifioda", e.getAuthorName());
        assertEquals("Shekova E.L.", e.getSupervisorName());
    }

    @Test
    @DisplayName("Шапка «Thesis», роли Student и Supervisor, звание перед именем")
    void thesisHeadingWithLabelledRoles() {
        String text = """
                GOVERNMENT OF THE RUSSIAN FEDERATION
                NATIONAL RESEARCH UNIVERSITY HIGHER SCHOOL OF ECONOMICS
                Faculty of World Economy and International Affairs
                Educational Programme
                «Socio-Economic and Political Development of Modern Asia»

                Thesis
                Opportunities and Challenges of Transport Corridors: Pakistan as a Link between South and Central Asia»

                Student
                Qamar Abbas

                Supervisor
                Professor Chedia Anri Robertovich

                Moscow, 2026
                Table of Content
                Abstract 4
                """;

        Extraction e = RuleBasedExtractor.extract(text);

        assertEquals("Opportunities and Challenges of Transport Corridors: "
                + "Pakistan as a Link between South and Central Asia", e.getWorkTitle());
        assertEquals("Qamar Abbas", e.getAuthorName());
        assertEquals("Chedia Anri Robertovich", e.getSupervisorName());
    }

    @Test
    @DisplayName("Подсказка бланка «Student's name, surname» стоит после имени")
    void hintLineAfterAuthorName() {
        String text = """
                FEDERAL STATE AUTONOMOUS EDUCATIONAL
                INSTITUTION FOR HIGHER EDUCATION
                NATIONAL RESEARCH UNIVERSITY
                HIGHER SCHOOL OF ECONOMICS
                Faculty of Social Sciences

                Shehroz Ali Abid
                Student's name, surname

                Master thesis

                Opportunities and Limitations of Russia Pakistan Security Cooperation

                Field of study 41.04.04 Political Science
                Master's program 'Politics. Economics. Philosophy'
                Department of politics and governance

                Reviewer
                Candidate of Sciences (Phd)
                Иванов Иван Иванович
                Reviewer's full name
                Scientific Supervisor
                Professor
                Миронюк Михаил Григорьевич
                """;

        Extraction e = RuleBasedExtractor.extract(text);

        assertEquals("Opportunities and Limitations of Russia Pakistan Security Cooperation",
                e.getWorkTitle());
        assertEquals("Shehroz Ali Abid", e.getAuthorName());
        assertEquals("Миронюк Михаил Григорьевич", e.getSupervisorName());
    }

    @Test
    @DisplayName("Институциональные словосочетания не принимаются за имена людей")
    void institutionalPhrasesAreNotNames() {
        String text = """
                Higher School of Economics
                Political Science
                Transport Corridors
                Master thesis
                Public Administration
                """;

        Extraction e = RuleBasedExtractor.extract(text);

        assertEquals("", e.getAuthorName());
        assertEquals("", e.getSupervisorName());
    }
}
