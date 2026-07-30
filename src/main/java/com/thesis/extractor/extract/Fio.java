package com.thesis.extractor.extract;

/**
 * Найденное на титульном листе ФИО с позицией в тексте.
 * Позиция нужна, чтобы привязать имя к ближайшему ролевому якорю.
 */
public record Fio(String surname,
                  String firstName,
                  String middleName,
                  String firstInitial,
                  String middleInitial,
                  String raw,
                  int start,
                  int end,
                  boolean verbatim) {

    public Fio(String surname, String firstName, String middleName,
               String firstInitial, String middleInitial, String raw, int start, int end) {
        this(surname, firstName, middleName, firstInitial, middleInitial, raw, start, end, false);
    }

    /**
     * Создаёт ФИО, подлежащее выводу без изменения порядка частей.
     * <p>
     * На англоязычных титульных листах порядок частей ФИО не унифицирован:
     * в записи «Abakhov Aleksandr» фамилия указана первой, в записи
     * «Qamar Abbas» — последней. Достоверное определение фамилии в этом случае
     * невозможно, поэтому такие ФИО выводятся в исходном виде.
     *
     * @param name  ФИО в том виде, в каком оно приведено на титульном листе
     * @param start позиция первого символа ФИО в тексте
     * @param end   позиция, следующая за последним символом ФИО
     */
    public static Fio verbatim(String name, int start, int end) {
        return new Fio(name, null, null, null, null, name, start, end, true);
    }

    /** Единая форма для итоговой таблицы: «Фамилия И.О.» либо «Фамилия Имя Отчество». */
    public String canonical() {
        if (verbatim) return surname;
        if (notBlank(firstName)) {
            StringBuilder sb = new StringBuilder(surname).append(' ').append(firstName);
            if (notBlank(middleName)) sb.append(' ').append(middleName);
            return sb.toString();
        }
        StringBuilder sb = new StringBuilder(surname);
        if (notBlank(firstInitial)) {
            sb.append(' ').append(firstInitial).append('.');
            if (notBlank(middleInitial)) sb.append(middleInitial).append('.');
        }
        return sb.toString();
    }

    /** Полнота имени — используется, когда на одну роль претендует несколько кандидатов. */
    public int completeness() {
        if (verbatim) return 3;
        int score = 0;
        if (notBlank(firstName)) score += 2;
        else if (notBlank(firstInitial)) score += 1;
        if (notBlank(middleName)) score += 2;
        else if (notBlank(middleInitial)) score += 1;
        return score;
    }

    private static boolean notBlank(String s) {
        return s != null && !s.isBlank();
    }
}
