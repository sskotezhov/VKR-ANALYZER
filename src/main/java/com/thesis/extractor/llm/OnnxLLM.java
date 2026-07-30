package com.thesis.extractor.llm;

import ai.djl.huggingface.tokenizers.HuggingFaceTokenizer;
import ai.onnxruntime.NodeInfo;
import ai.onnxruntime.OnnxTensor;
import ai.onnxruntime.OrtEnvironment;
import ai.onnxruntime.OrtException;
import ai.onnxruntime.OrtSession;
import ai.onnxruntime.TensorInfo;
import com.thesis.extractor.util.Diagnostics;

import java.nio.FloatBuffer;
import java.nio.LongBuffer;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Минимальный greedy-декодер Qwen2.5 поверх ONNX Runtime.
 * <p>
 * Работает на CPU или на GPU с 3 ГБ: сессия одна, KV-cache переиспользуется
 * без копирования в Java heap.
 */
public class OnnxLLM implements AutoCloseable {

    private static final int IM_END_ID = 151645;      // <|im_end|>
    private static final int END_OF_TEXT_ID = 151643; // <|endoftext|>
    private static final int MAX_PROMPT_TOKENS = 1536;

    private final OrtEnvironment env;
    private final OrtSession session;
    private final HuggingFaceTokenizer tokenizer;

    private final boolean useKvCache;
    private final boolean needsPositionIds;
    private final Set<String> presentOutputs = new LinkedHashSet<>();

    private final int maxNewTokens;

    public OnnxLLM(Path modelPath, Path tokenizerPath) throws Exception {
        // Поля титульного листа коротки: ФИО — единицы токенов, название — десятки.
        // Держать запас в сотню токенов незачем, каждый лишний шаг стоит времени.
        this(modelPath, tokenizerPath, 40, false);
    }

    public OnnxLLM(Path modelPath, Path tokenizerPath, int maxNewTokens, boolean tryGpu) throws Exception {
        this.env = OrtEnvironment.getEnvironment();
        this.maxNewTokens = maxNewTokens;

        OrtSession.SessionOptions opts = new OrtSession.SessionOptions();
        if (tryGpu && !attachGpu(opts)) {
            Diagnostics.info("[ORT] GPU недоступен, используется CPU");
        }

        int cores = Runtime.getRuntime().availableProcessors();
        opts.setIntraOpNumThreads(Math.max(1, Math.min(cores, 8)));
        opts.setInterOpNumThreads(1);
        opts.setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT);
        // Формы входов растут на каждом шаге (маска и KV-кэш), а планирование
        // памяти рассчитано на статические формы — при динамических оно только
        // переигрывает план заново.
        opts.setMemoryPatternOptimization(false);

        this.session = env.createSession(modelPath.toString(), opts);

        Set<String> inputNames = session.getInputInfo().keySet();
        this.needsPositionIds = inputNames.contains("position_ids");
        long pastInputs = inputNames.stream().filter(n -> n.startsWith("past_key_values")).count();
        this.useKvCache = pastInputs > 0;

        for (String name : session.getOutputInfo().keySet()) {
            if (name.startsWith("present")) presentOutputs.add(name);
        }

        Diagnostics.info("[ORT] KV-cache=%s, position_ids=%s", useKvCache, needsPositionIds);

        this.tokenizer = HuggingFaceTokenizer.builder()
                .optTokenizerPath(tokenizerPath)
                .optMaxLength(MAX_PROMPT_TOKENS)
                .optTruncation(true)
                .build();
    }

    private boolean attachGpu(OrtSession.SessionOptions opts) {
        try {
            opts.addCUDA(0);
            Diagnostics.info("[ORT] подключён CUDA");
            return true;
        } catch (Throwable ignored) {
            // на 3 ГБ CUDA часто не тянет — пробуем DirectML, он экономнее
        }
        try {
            opts.addDirectML(0);
            Diagnostics.info("[ORT] подключён DirectML");
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    public synchronized String generate(String systemPrompt, String userPrompt) throws OrtException {
        long[] promptIds = tokenizer.encode(buildChatPrompt(systemPrompt, userPrompt)).getIds();
        long prefillMs = 0;
        long decodeMs = 0;

        List<Long> generated = new ArrayList<>(maxNewTokens);
        OrtSession.Result previous = null;
        int pastLength = 0;

        try {
            for (int step = 0; step < maxNewTokens; step++) {
                long[] currentIds = (step == 0)
                        ? promptIds
                        : new long[]{generated.get(generated.size() - 1)};

                Map<String, OnnxTensor> inputs = new HashMap<>();
                List<OnnxTensor> owned = new ArrayList<>();

                OnnxTensor ids = OnnxTensor.createTensor(env,
                        LongBuffer.wrap(currentIds), new long[]{1, currentIds.length});
                inputs.put("input_ids", ids);
                owned.add(ids);

                // Маска покрывает ВЕСЬ контекст: уже закэшированный плюс текущий шаг.
                // Длина 1 на шаге декодирования — самая частая причина «модель
                // после первого токена несёт чушь».
                int totalLength = pastLength + currentIds.length;
                long[] mask = new long[totalLength];
                Arrays.fill(mask, 1L);
                OnnxTensor maskTensor = OnnxTensor.createTensor(env,
                        LongBuffer.wrap(mask), new long[]{1, totalLength});
                inputs.put("attention_mask", maskTensor);
                owned.add(maskTensor);

                if (needsPositionIds) {
                    long[] positions = new long[currentIds.length];
                    for (int i = 0; i < positions.length; i++) positions[i] = pastLength + i;
                    OnnxTensor posTensor = OnnxTensor.createTensor(env,
                            LongBuffer.wrap(positions), new long[]{1, positions.length});
                    inputs.put("position_ids", posTensor);
                    owned.add(posTensor);
                }

                if (useKvCache) {
                    if (previous == null) {
                        addEmptyPast(inputs, owned);
                    } else {
                        // Тензоры остаются во владении previous — отдаём их как вход
                        // напрямую, без getValue()/createTensor. Именно этот круг
                        // через Java heap и делал генерацию медленной.
                        for (String name : presentOutputs) {
                            OnnxTensor t = (OnnxTensor) previous.get(name)
                                    .orElseThrow(() -> new OrtException("Нет выхода " + name));
                            inputs.put(name.replace("present", "past_key_values"), t);
                        }
                    }
                }

                long runStart = System.currentTimeMillis();
                OrtSession.Result current = session.run(inputs);
                long elapsed = System.currentTimeMillis() - runStart;
                if (step == 0) prefillMs = elapsed; else decodeMs += elapsed;

                int nextToken;
                try {
                    OnnxTensor logitsTensor = (OnnxTensor) current.get("logits")
                            .orElseThrow(() -> new OrtException("Нет выхода logits"));
                    nextToken = argmaxOfLastRow(logitsTensor);
                } finally {
                    for (OnnxTensor t : owned) t.close();
                    if (previous != null) previous.close();
                    previous = current;
                }

                pastLength = totalLength;

                if (nextToken == IM_END_ID || nextToken == END_OF_TEXT_ID) break;
                generated.add((long) nextToken);
            }
        } finally {
            if (previous != null) previous.close();
        }

        if (Diagnostics.isEnabled()) {
            int steps = Math.max(1, generated.size());
            Diagnostics.info("[LLM] промпт %d ток., сгенерировано %d ток.; "
                            + "префилл %d мс, декодирование %d мс (%d мс на токен)",
                    promptIds.length, generated.size(), prefillMs, decodeMs, decodeMs / steps);
        }

        if (generated.isEmpty()) return "";
        long[] out = new long[generated.size()];
        for (int i = 0; i < out.length; i++) out[i] = generated.get(i);
        return tokenizer.decode(out).trim();
    }

    /** Первый шаг: past длины 0, но с корректной формой — иначе ORT ругается на ранг. */
    private void addEmptyPast(Map<String, OnnxTensor> inputs, List<OnnxTensor> owned) throws OrtException {
        for (Map.Entry<String, NodeInfo> entry : session.getInputInfo().entrySet()) {
            String name = entry.getKey();
            if (!name.startsWith("past_key_values")) continue;

            long[] shape = ((TensorInfo) entry.getValue().getInfo()).getShape().clone();
            for (int i = 0; i < shape.length; i++) {
                if (shape[i] < 0) shape[i] = 1;
            }
            if (shape.length >= 3) shape[shape.length - 2] = 0; // sequence length

            OnnxTensor t = OnnxTensor.createTensor(env, FloatBuffer.allocate(0), shape);
            inputs.put(name, t);
            owned.add(t);
        }
    }

    /**
     * Формирует запрос в разметке ChatML, применяемой моделями семейства Qwen.
     * <p>
     * Корректность служебных маркеров {@code <|im_start|>} и {@code <|im_end|>}
     * критична: при их искажении модель продолжает диалог вместо формирования
     * ответа на поставленный вопрос.
     *
     * @param system системная инструкция
     * @param user   текст запроса
     * @return готовый запрос в разметке ChatML
     */
    private String buildChatPrompt(String system, String user) {
        return "<|im_start|>system\n" + system + "<|im_end|>\n"
                + "<|im_start|>user\n" + user + "<|im_end|>\n"
                + "<|im_start|>assistant\n";
    }

    /**
     * Argmax по последней позиции без материализации всего тензора.
     * <p>
     * Тензор логитов имеет форму [1, длина, размер словаря]. При размере словаря
     * 151 936 вызов {@code getValue()} на этапе предварительного прохода
     * копирует в память виртуальной машины Java порядка сотни мегабайт, тогда
     * как требуется единственная строка тензора. Чтение выполняется
     * непосредственно из буфера по смещению последней позиции.
     *
     * @param logits тензор логитов
     * @return идентификатор наиболее вероятного токена
     * @throws OrtException при ошибке доступа к тензору
     */
    private int argmaxOfLastRow(OnnxTensor logits) throws OrtException {
        long[] shape = logits.getInfo().getShape();
        int length = (int) shape[shape.length - 2];
        int vocab = (int) shape[shape.length - 1];
        int offset = (length - 1) * vocab;

        try {
            FloatBuffer buffer = logits.getFloatBuffer();
            int best = 0;
            float max = Float.NEGATIVE_INFINITY;
            for (int i = 0; i < vocab; i++) {
                float v = buffer.get(offset + i);
                if (v > max) {
                    max = v;
                    best = i;
                }
            }
            return best;
        } catch (Exception fallback) {
            // некоторые сборки ORT не отдают прямой буфер — тогда старый путь
            float[][][] value = (float[][][]) logits.getValue();
            float[] row = value[0][value[0].length - 1];
            int best = 0;
            float max = Float.NEGATIVE_INFINITY;
            for (int i = 0; i < row.length; i++) {
                if (row[i] > max) {
                    max = row[i];
                    best = i;
                }
            }
            return best;
        }
    }

    @Override
    public void close() throws OrtException {
        session.close();
    }
}
