package com.thesis.extractor.util;

import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Определение каталогов, в которых размещаются сопутствующие данные:
 * языковые данные Tesseract и файлы модели.
 * <p>
 * Расположение зависит от способа запуска. При запуске из среды разработки
 * рабочим каталогом является корень проекта, при запуске собранного
 * JAR-архива — каталог {@code target}, а у установленного приложения рабочий
 * каталог не связан с каталогом установки. Поэтому поиск ведётся по перечню
 * каталогов, включающему каталог установки приложения.
 */
public final class AppPaths {

    /**
     * Свойство, устанавливаемое запускающим модулем, который создаёт jpackage.
     * Содержит полный путь к исполняемому файлу приложения.
     */
    private static final String APP_PATH_PROPERTY = "jpackage.app-path";

    private AppPaths() {
    }

    /**
     * Возвращает каталоги, в которых следует искать сопутствующие данные,
     * в порядке убывания приоритета.
     *
     * @return существующие каталоги без повторов
     */
    public static List<Path> resourceRoots() {
        Set<Path> roots = new LinkedHashSet<>();

        Path installation = installationDirectory();
        if (installation != null) {
            roots.add(installation);
            // jpackage размещает содержимое приложения во вложенном каталоге app
            roots.add(installation.resolve("app"));
        }

        Path jar = jarDirectory();
        if (jar != null) {
            roots.add(jar);
            if (jar.getParent() != null) roots.add(jar.getParent());
        }

        roots.add(Paths.get("").toAbsolutePath());
        roots.add(Paths.get("..").toAbsolutePath().normalize());

        List<Path> existing = new ArrayList<>();
        for (Path root : roots) {
            if (root != null && Files.isDirectory(root)) existing.add(root.normalize());
        }
        return existing;
    }

    /**
     * Находит первый существующий каталог с указанным именем среди
     * {@link #resourceRoots()}.
     *
     * @param name имя искомого каталога
     * @return каталог либо {@code null}
     */
    public static Path findDirectory(String name) {
        for (Path root : resourceRoots()) {
            Path candidate = root.resolve(name);
            if (Files.isDirectory(candidate)) return candidate.normalize();
        }
        return null;
    }

    /** Каталог установленного приложения либо {@code null}. */
    private static Path installationDirectory() {
        String appPath = System.getProperty(APP_PATH_PROPERTY);
        if (appPath == null || appPath.isBlank()) return null;

        Path executable = Paths.get(appPath);
        return executable.getParent();
    }

    /** Каталог, содержащий JAR-архив приложения, либо {@code null}. */
    private static Path jarDirectory() {
        try {
            URI location = AppPaths.class.getProtectionDomain()
                    .getCodeSource().getLocation().toURI();
            Path path = Paths.get(location);
            return Files.isDirectory(path) ? path : path.getParent();
        } catch (Exception e) {
            return null;
        }
    }
}
