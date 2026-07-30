package com.thesis.extractor.controller;

import com.thesis.extractor.llm.LlmFieldFiller;
import com.thesis.extractor.llm.ModelManager;
import com.thesis.extractor.llm.OnnxLLM;
import com.thesis.extractor.model.ExtractionResult;
import com.thesis.extractor.service.BatchProcessor;
import com.thesis.extractor.service.CsvExporter;
import com.thesis.extractor.service.XlsxExporter;
import com.thesis.extractor.service.HybridExtractor;
import com.thesis.extractor.strategy.AutoTitlePageStrategy;
import com.thesis.extractor.strategy.NthPageStrategy;
import com.thesis.extractor.strategy.TitlePageStrategy;
import javafx.application.Platform;
import javafx.collections.FXCollections;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ProgressBar;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.cell.PropertyValueFactory;
import javafx.stage.FileChooser;
import javafx.util.StringConverter;

import java.io.File;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;
import java.util.ResourceBundle;

public class MainController implements Initializable {

    @FXML private Label lblSelection;
    @FXML private Label lblStatus;
    @FXML private ComboBox<TitlePageStrategy> cbStrategy;
    @FXML private CheckBox chkUseLlm;
    @FXML private Button btnProcess;
    @FXML private Button btnExportCsv;
    @FXML private Button btnExportXlsx;
    @FXML private Button btnDownloadModel;
    @FXML private ProgressBar progressBar;
    @FXML private TableView<ExtractionResult> tableResults;

    @FXML private TableColumn<ExtractionResult, String> colFile;
    @FXML private TableColumn<ExtractionResult, String> colTitle;
    @FXML private TableColumn<ExtractionResult, String> colAuthor;
    @FXML private TableColumn<ExtractionResult, String> colSupervisor;
    @FXML private TableColumn<ExtractionResult, String> colPosition;
    @FXML private TableColumn<ExtractionResult, String> colStatus;
    @FXML private TableColumn<ExtractionResult, String> colMethod;

    private final List<File> selectedFiles = new ArrayList<>();
    private List<ExtractionResult> lastResults;
    private final ModelManager modelManager = new ModelManager();

    @Override
    public void initialize(URL url, ResourceBundle rb) {
        cbStrategy.setItems(FXCollections.observableArrayList(
                new AutoTitlePageStrategy(),
                new NthPageStrategy(1),
                new NthPageStrategy(2),
                new NthPageStrategy(3)
        ));
        cbStrategy.setConverter(new StringConverter<>() {
            @Override public String toString(TitlePageStrategy s) {
                return s == null ? "" : s.getDisplayName();
            }
            @Override public TitlePageStrategy fromString(String s) {
                return null;
            }
        });
        cbStrategy.getSelectionModel().selectFirst();

        colFile.setCellValueFactory(new PropertyValueFactory<>("fileName"));
        colTitle.setCellValueFactory(new PropertyValueFactory<>("workTitle"));
        colAuthor.setCellValueFactory(new PropertyValueFactory<>("authorName"));
        colSupervisor.setCellValueFactory(new PropertyValueFactory<>("supervisorName"));
        colPosition.setCellValueFactory(new PropertyValueFactory<>("supervisorPosition"));
        colStatus.setCellValueFactory(new PropertyValueFactory<>("status"));
        colMethod.setCellValueFactory(new PropertyValueFactory<>("method"));

        // Языковая модель применяется только к полям, не определённым правилами
        boolean modelReady = modelManager.isModelAvailable();
        chkUseLlm.setDisable(!modelReady);
        chkUseLlm.setSelected(false);
        lblStatus.setText(modelReady
                ? "Готово. Модель: " + modelManager.getModelPath()
                : "Готово. Извлечение по правилам; модель не найдена.");
    }

    @FXML
    private void onSelectFiles() {
        FileChooser chooser = new FileChooser();
        chooser.setTitle("Выберите файлы работ");
        chooser.getExtensionFilters().addAll(
                new FileChooser.ExtensionFilter("Работы (*.pdf, *.docx)", "*.pdf", "*.docx"),
                new FileChooser.ExtensionFilter("Документы PDF", "*.pdf"),
                new FileChooser.ExtensionFilter("Документы Word", "*.docx"));

        List<File> chosen = chooser.showOpenMultipleDialog(btnProcess.getScene().getWindow());
        if (chosen == null || chosen.isEmpty()) return;

        selectedFiles.clear();
        selectedFiles.addAll(chosen);
        lblSelection.setText(describeSelection());
    }

    /** Краткое описание выбора: число файлов и каталог, в котором они находятся. */
    private String describeSelection() {
        if (selectedFiles.isEmpty()) return "Файлы не выбраны";
        if (selectedFiles.size() == 1) return selectedFiles.get(0).getAbsolutePath();

        File parent = selectedFiles.get(0).getParentFile();
        String location = parent == null ? "" : " из " + parent.getAbsolutePath();
        return "Выбрано файлов: " + selectedFiles.size() + location;
    }

    @FXML
    private void onDownloadModel() {
        btnDownloadModel.setDisable(true);
        lblStatus.setText("Начинаю загрузку модели...");
        new Thread(() -> {
            try {
                modelManager.downloadModel((file, progress) ->
                        Platform.runLater(() -> lblStatus.setText(
                                String.format("Загрузка %s: %.0f%%", file, progress * 100))));
                Platform.runLater(() -> {
                    lblStatus.setText("Модель готова: " + modelManager.getModelPath());
                    chkUseLlm.setDisable(false);
                    btnDownloadModel.setDisable(false);
                });
            } catch (Exception e) {
                Platform.runLater(() -> {
                    alert("Ошибка загрузки: " + e.getMessage());
                    btnDownloadModel.setDisable(false);
                });
            }
        }, "model-download").start();
    }

    @FXML
    private void onProcess() {
        if (selectedFiles.isEmpty()) {
            alert("Сначала выберите файлы работ");
            return;
        }

        boolean useLlm = chkUseLlm.isSelected() && modelManager.isModelAvailable();
        TitlePageStrategy strategy = cbStrategy.getValue();
        List<File> files = List.copyOf(selectedFiles);

        btnProcess.setDisable(true);
        progressBar.setProgress(0);
        setStatus(useLlm ? "Загружаю модель..." : "Обработка...");

        new Thread(() -> {
            try (HybridExtractor extractor = buildExtractor(useLlm);
                 BatchProcessor processor = new BatchProcessor(strategy, extractor,
                         Runtime.getRuntime().availableProcessors())) {

                setStatus("Обработка: " + files.size() + " файл(ов)...");
                long startedAt = System.currentTimeMillis();
                List<ExtractionResult> results = processor.process(files, p ->
                        Platform.runLater(() -> progressBar.setProgress(p)));
                long elapsed = System.currentTimeMillis() - startedAt;

                Platform.runLater(() -> {
                    lastResults = results;
                    tableResults.getItems().setAll(results);
                    long ok = results.stream().filter(r -> "SUCCESS".equals(r.getStatus())).count();
                    long partial = results.stream().filter(r -> "PARTIAL".equals(r.getStatus())).count();
                    lblStatus.setText(String.format(
                            "Полностью: %d, частично: %d, из %d. Время: %.1f с",
                            ok, partial, results.size(), elapsed / 1000.0));
                    btnProcess.setDisable(false);
                });
            } catch (Exception e) {
                Platform.runLater(() -> {
                    alert("Ошибка: " + e.getMessage());
                    btnProcess.setDisable(false);
                    lblStatus.setText("Готово");
                });
            }
        }, "batch-process").start();
    }

    private HybridExtractor buildExtractor(boolean useLlm) {
        if (!useLlm) return new HybridExtractor();
        try {
            OnnxLLM llm = new OnnxLLM(modelManager.getModelPath(),
                    modelManager.getTokenizerPath(), 64, false);
            return new HybridExtractor(new LlmFieldFiller(llm));
        } catch (Exception e) {
            setStatus("Модель не загрузилась (" + e.getMessage() + "), работаю на правилах");
            return new HybridExtractor();
        }
    }

    @FXML
    private void onExportCsv() {
        export("results.csv", "CSV", "*.csv",
                (results, file) -> new CsvExporter().export(results, file));
    }

    @FXML
    private void onExportXlsx() {
        export("results.xlsx", "Книга Excel", "*.xlsx",
                (results, file) -> new XlsxExporter().export(results, file));
    }

    /** Действие выгрузки в конкретный формат. */
    @FunctionalInterface
    private interface ExportAction {
        void write(List<ExtractionResult> results, File target) throws Exception;
    }

    /**
     * Запрашивает имя файла и выполняет выгрузку.
     *
     * @param defaultName имя файла, предлагаемое по умолчанию
     * @param filterName  наименование формата в диалоге сохранения
     * @param extension   маска расширения
     * @param action      выгрузка в выбранном формате
     */
    private void export(String defaultName, String filterName, String extension,
                        ExportAction action) {
        if (lastResults == null || lastResults.isEmpty()) {
            alert("Нет данных для выгрузки");
            return;
        }

        FileChooser chooser = new FileChooser();
        chooser.setTitle("Сохранить таблицу");
        chooser.setInitialFileName(defaultName);
        chooser.getExtensionFilters().add(
                new FileChooser.ExtensionFilter(filterName, extension));

        File file = chooser.showSaveDialog(btnProcess.getScene().getWindow());
        if (file == null) return;

        try {
            action.write(lastResults, file);
            lblStatus.setText("Сохранено: " + file.getAbsolutePath());
        } catch (Exception e) {
            alert("Ошибка выгрузки: " + e.getMessage());
        }
    }

    private void setStatus(String text) {
        Platform.runLater(() -> lblStatus.setText(text));
    }

    private void alert(String msg) {
        Alert a = new Alert(Alert.AlertType.INFORMATION, msg, ButtonType.OK);
        a.setHeaderText(null);
        a.showAndWait();
    }
}
