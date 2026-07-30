package com.thesis.extractor.llm;

import com.thesis.extractor.util.AppPaths;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

/**
 * Поиск и загрузка ONNX-модели, используемой гибридным режимом извлечения.
 * <p>
 * Поиск выполняется по нескольким каталогам, поскольку рабочий каталог зависит
 * от способа запуска: при запуске из среды разработки им является корень
 * проекта, при запуске собранного JAR-архива — каталог {@code target}.
 * Каталог может быть задан явно через параметр конструктора либо через
 * переменную окружения {@code EXTRACTOR_MODELS_DIR}.
 */
public class ModelManager {

    /**
     * Модель, загружаемая по умолчанию: инструктивная версия Qwen2.5 объёмом
     * 1,5 млрд параметров в кванте q4.
     */
    private static final String DEFAULT_REPO = "onnx-community/Qwen2.5-1.5B-Instruct";
    private static final String DEFAULT_DIR_NAME = "qwen2.5-1.5b-instruct-q4";
    private static final String MODEL_FILE = "model_q4.onnx";

    private final List<Path> searchRoots = new ArrayList<>();
    private Path modelPath;
    private Path tokenizerPath;

    public ModelManager() {
        this(null);
    }

    /**
     * @param explicitPath путь к каталогу модели либо к файлу .onnx.
     *                     Когда моделей на диске несколько, автопоиск берёт
     *                     первую попавшуюся
     */
    public ModelManager(String explicitPath) {
        if (explicitPath != null && !explicitPath.isBlank()) {
            useExplicit(Paths.get(explicitPath));
            return;
        }
        String fromEnv = System.getenv("EXTRACTOR_MODELS_DIR");
        if (fromEnv != null && !fromEnv.isBlank()) searchRoots.add(Paths.get(fromEnv));

        // Каталог установленного приложения и каталоги проекта
        for (Path root : AppPaths.resourceRoots()) {
            searchRoots.add(root.resolve("models"));
        }
        searchRoots.add(Paths.get("target", "models"));
        locate();
    }

    private void useExplicit(Path path) {
        searchRoots.add(path);
        if (Files.isRegularFile(path)) {
            this.modelPath = path;
            this.tokenizerPath = path.getParent() == null
                    ? Paths.get("tokenizer.json")
                    : path.getParent().resolve("tokenizer.json");
            return;
        }
        if (Files.isDirectory(path)) {
            this.modelPath = firstOnnx(path);
            this.tokenizerPath = path.resolve("tokenizer.json");
        }
    }

    /** Ищет вложенный каталог, содержащий и файл модели, и файл токенизатора. */
    private void locate() {
        for (Path root : searchRoots) {
            if (!Files.isDirectory(root)) continue;
            try (Stream<Path> dirs = Files.list(root)) {
                for (Path dir : dirs.filter(Files::isDirectory).toList()) {
                    Path model = firstOnnx(dir);
                    Path tokenizer = dir.resolve("tokenizer.json");
                    if (model != null && Files.exists(tokenizer)) {
                        this.modelPath = model;
                        this.tokenizerPath = tokenizer;
                        return;
                    }
                }
            } catch (IOException ignored) {
                // недоступную папку просто пропускаем
            }
        }
    }

    private Path firstOnnx(Path dir) {
        try (Stream<Path> files = Files.list(dir)) {
            return files.filter(p -> p.getFileName().toString().endsWith(".onnx"))
                    .findFirst().orElse(null);
        } catch (IOException e) {
            return null;
        }
    }

    public boolean isModelAvailable() {
        return modelPath != null && tokenizerPath != null
                && Files.exists(modelPath) && Files.exists(tokenizerPath);
    }

    public Path getModelPath() { return modelPath; }

    public Path getTokenizerPath() { return tokenizerPath; }

    /** Куда именно смотрели — чтобы подсказка в интерфейсе была конкретной. */
    public String describeSearchPaths() {
        StringBuilder sb = new StringBuilder();
        for (Path p : searchRoots) {
            if (sb.length() > 0) sb.append(", ");
            sb.append(p.toAbsolutePath().normalize());
        }
        return sb.toString();
    }

    public void downloadModel(ProgressListener listener) throws Exception {
        Path dir = Paths.get("models", DEFAULT_DIR_NAME);
        Files.createDirectories(dir);

        HttpClient client = HttpClient.newBuilder()
                .followRedirects(HttpClient.Redirect.NORMAL)
                .build();

        String base = "https://huggingface.co/" + DEFAULT_REPO + "/resolve/main";

        download(client, base + "/onnx/" + MODEL_FILE, dir.resolve(MODEL_FILE), MODEL_FILE, listener, true);
        // Большие модели HF режет на .onnx + .onnx_data; у 1.5B второго файла нет,
        // поэтому его отсутствие — не ошибка.
        download(client, base + "/onnx/" + MODEL_FILE + "_data", dir.resolve(MODEL_FILE + "_data"),
                MODEL_FILE + "_data", listener, false);
        download(client, base + "/tokenizer.json", dir.resolve("tokenizer.json"),
                "tokenizer.json", listener, true);
        download(client, base + "/tokenizer_config.json", dir.resolve("tokenizer_config.json"),
                "tokenizer_config.json", listener, false);

        locate();
    }

    private void download(HttpClient client, String url, Path target, String label,
                          ProgressListener listener, boolean required) throws Exception {
        HttpRequest req = HttpRequest.newBuilder(URI.create(url)).GET().build();
        HttpResponse<InputStream> resp = client.send(req, HttpResponse.BodyHandlers.ofInputStream());

        // Без этой проверки при 404 на диск молча ложилась HTML-страница
        // с именем model_q4.onnx, и падало уже создание сессии ORT.
        if (resp.statusCode() != 200) {
            resp.body().close();
            if (required) {
                throw new IOException("HTTP " + resp.statusCode() + " при загрузке " + label);
            }
            return;
        }

        long total = resp.headers().firstValueAsLong("Content-Length").orElse(-1);
        Path temp = target.resolveSibling(target.getFileName() + ".part");

        try (InputStream in = resp.body(); OutputStream out = Files.newOutputStream(temp)) {
            byte[] buffer = new byte[1 << 16];
            long done = 0;
            int read;
            while ((read = in.read(buffer)) != -1) {
                out.write(buffer, 0, read);
                done += read;
                if (listener != null && total > 0) {
                    listener.onProgress(label, (double) done / total);
                }
            }
        }
        Files.move(temp, target, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
    }

    @FunctionalInterface
    public interface ProgressListener {
        void onProgress(String file, double progress);
    }
}
