package com.thesis.extractor.util;

import java.io.PrintStream;

/**
 * Вывод диагностических сообщений о ходе обработки.
 * <p>
 * Сообщения о подключении внешних компонентов, применении оптического
 * распознавания и параметрах языковой модели относятся к диагностике и
 * по умолчанию не выводятся. Вывод включается ключами {@code --verbose}
 * и {@code --debug}.
 * <p>
 * Сообщения об ошибках выводятся всегда, поскольку означают, что часть
 * данных не была получена.
 */
public final class Diagnostics {

    private static volatile boolean enabled;

    private Diagnostics() {
    }

    /**
     * Включает или отключает вывод диагностических сообщений.
     *
     * @param value {@code true} — выводить сообщения
     */
    public static void setEnabled(boolean value) {
        enabled = value;
    }

    public static boolean isEnabled() {
        return enabled;
    }

    /**
     * Выводит диагностическое сообщение, если вывод включён.
     *
     * @param format строка формата в нотации {@link String#format}
     * @param args   аргументы строки формата
     */
    public static void info(String format, Object... args) {
        if (enabled) {
            stream(System.out).println(args.length == 0 ? format : String.format(format, args));
        }
    }

    /**
     * Выводит сообщение об ошибке. Выводится независимо от настройки.
     *
     * @param format строка формата в нотации {@link String#format}
     * @param args   аргументы строки формата
     */
    public static void error(String format, Object... args) {
        stream(System.err).println(args.length == 0 ? format : String.format(format, args));
    }

    private static PrintStream stream(PrintStream target) {
        return target;
    }
}
