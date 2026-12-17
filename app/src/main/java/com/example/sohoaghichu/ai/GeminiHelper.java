package com.example.sohoaghichu.ai;

import android.content.Context;

import androidx.annotation.Nullable;

import com.example.sohoaghichu.util.TitleSplitter;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.SocketTimeoutException;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Tích hợp Gemini REST API cho 2 tác vụ chính:
 * 1. Sửa lỗi chính tả, khôi phục dấu tiếng Việt sau OCR và tách tiêu đề khỏi nội dung.
 * 2. Phân loại nội dung và xử lý theo loại: danh sách từ vựng tiếng Anh, ghi nhớ công việc,
 *    lịch sinh hoạt có giờ nhắc, tóm tắt + mốc thời gian học tập, hoặc chỉ tóm tắt.
 *
 * Nếu chưa cấu hình API key hoặc thiết bị mất mạng, ứng dụng tự động chuyển sang
 * chế độ xử lý Offline (fallback) để không làm gián đoạn trải nghiệm.
 */
public final class GeminiHelper {

    private static final String BASE_URL =
            "https://generativelanguage.googleapis.com/v1beta/models/%s:generateContent";
    private static final int CONNECT_TIMEOUT_MS = 15_000;
    private static final int READ_TIMEOUT_MS = 30_000;

    /** Lỗi do model (đã ngừng, hết lượt, quá tải) nên thử lại bằng model khác thì có thể thành công. */
    private static final class ModelUnavailableException extends IOException {
        ModelUnavailableException(String message) {
            super(message);
        }
    }

    /** Tiêu đề và nội dung sau khi AI sửa lỗi chính tả. */
    public static final class CleanText {
        public final String title;
        public final String content;

        public CleanText(String title, String content) {
            this.title = title;
            this.content = content;
        }
    }

    /** Kết quả xử lý ghi chú theo loại nội dung. */
    public static final class SmartResult {
        public final NoteType type;
        /** Tiêu đề AI đề xuất (đã sửa chính tả), rỗng khi xử lý offline. */
        public final String title;
        public final String summary;
        /** Danh sách từ vựng (VOCAB). */
        public final List<VocabItem> vocab;
        /** Việc cần làm (WORK), mục lịch hằng ngày (ROUTINE) hoặc mốc thời gian (STUDY). */
        public final List<TaskItem> tasks;
        public final boolean usedAi;
        public final String fallbackReason;

        public SmartResult(NoteType type, String title, String summary, List<VocabItem> vocab,
                           List<TaskItem> tasks, boolean usedAi, String fallbackReason) {
            this.type = type;
            this.title = title;
            this.summary = summary;
            this.vocab = vocab;
            this.tasks = tasks;
            this.usedAi = usedAi;
            this.fallbackReason = fallbackReason;
        }
    }

    private GeminiHelper() {
    }

    /** Gửi một yêu cầu ngắn để kiểm tra API Key và model; trả về câu trả lời của Gemini. */
    public static String testConnection(String apiKey, String model) throws IOException {
        String key = apiKey == null ? "" : apiKey.trim();
        if (key.isEmpty()) {
            throw new IOException("Chưa nhập API Key");
        }
        return callGemini(key, AiPrefs.normalizeModel(model), "Trả lời đúng một từ: OK", false).trim();
    }

    /**
     * Sửa lỗi chính tả, khôi phục dấu cho cả tiêu đề và nội dung; dòng tiêu đề ở đầu văn bản được
     * tách riêng để không lặp lại trong nội dung. Ảnh không có tiêu đề thì AI đặt tiêu đề ngắn.
     */
    public static CleanText fixSpelling(Context context, String title, String content) throws IOException {
        if (!AiPrefs.hasApiKey(context)) {
            throw new IOException("Chưa có Gemini API Key. Hãy nhập trong mục Cài đặt.");
        }
        String body = content == null ? "" : content.trim();
        String head = title == null ? "" : title.trim();
        // Gửi cả tiêu đề (nếu nội dung chưa có) để AI tự nhận ra đâu là dòng tiêu đề
        String source = head.isEmpty() || !TitleSplitter.stripLeadingTitle(body, head).equals(body)
                ? body : head + "\n" + body;
        String prompt = "Văn bản dưới đây được nhận dạng từ ảnh bằng OCR nên có thể sai chính tả, mất dấu, "
                + "dính hoặc tách sai chữ. Hãy:\n"
                + "1. Sửa lỗi chính tả và khôi phục đầy đủ dấu tiếng Việt. Phần tiếng Anh chỉ sửa lỗi chính tả, không dịch.\n"
                + "2. Giữ nguyên ý, số liệu, giờ, ngày tháng và cách xuống dòng; không thêm, không bớt thông tin.\n"
                + "3. \"title\": nếu đầu văn bản có dòng tiêu đề (có thể bị tách thành nhiều dòng) thì dùng đúng tiêu đề đó "
                + "đã sửa lỗi; nếu không có thì đặt một tiêu đề ngắn (tối đa 60 ký tự) nêu đúng chủ đề. "
                + "Viết hoa chữ cái đầu và tên riêng, không viết hoa toàn bộ.\n"
                + "4. \"content\": phần còn lại đã sửa lỗi, KHÔNG lặp lại dòng tiêu đề.\n"
                + "Trả về đúng một đối tượng JSON, không bọc markdown: {\"title\": \"...\", \"content\": \"...\"}\n\n"
                + "Văn bản:\n" + source;
        String raw = callGemini(AiPrefs.getApiKey(context), AiPrefs.getModel(context), prompt, true);
        try {
            JSONObject root = new JSONObject(extractJson(raw));
            String newTitle = str(root, "title").replaceAll("\\s+", " ");
            String newContent = TitleSplitter.stripLeadingTitle(str(root, "content"), newTitle);
            // AI trả về thiếu nội dung (bị cắt ngang) thì giữ nội dung cũ
            if (newContent.length() < body.length() / 2) newContent = TitleSplitter.stripLeadingTitle(body, head);
            if (newTitle.length() > TitleSplitter.MAX_TITLE_LENGTH * 2) newTitle = TitleSplitter.guessTitle(newTitle);
            return new CleanText(newTitle.isEmpty() ? head : newTitle, newContent);
        } catch (JSONException e) {
            throw new IOException("Phản hồi AI không đúng định dạng", e);
        }
    }

    /**
     * Phân loại (nếu forcedType = null) và xử lý ghi chú theo loại bằng một lần gọi Gemini.
     * Tự động dùng xử lý Offline nếu chưa có API Key, mất mạng hoặc phản hồi lỗi.
     */
    public static SmartResult analyzeNote(Context context, String title, String content,
                                          @Nullable NoteType forcedType) {
        if (!AiPrefs.hasApiKey(context)) {
            return buildOfflineSmartResult(title, content, forcedType, "Chưa cấu hình API Key");
        }
        try {
            String prompt = buildSmartPrompt(title, content, forcedType);
            String rawJson = callGemini(AiPrefs.getApiKey(context), AiPrefs.getModel(context), prompt, true);
            return parseSmartJson(rawJson, title, content, forcedType);
        } catch (IOException | JSONException e) {
            return buildOfflineSmartResult(title, content, forcedType,
                    "Mất mạng hoặc lỗi API (" + e.getMessage() + ")");
        }
    }

    /** Xử lý theo loại hoàn toàn offline bằng ContentClassifier. */
    public static SmartResult buildOfflineSmartResult(String title, String content,
                                                      @Nullable NoteType forcedType, String reason) {
        NoteType type = forcedType != null ? forcedType : ContentClassifier.classify(content);
        String summary = buildOfflineSummary(title, content);
        List<VocabItem> noVocab = Collections.emptyList();
        List<TaskItem> noTasks = Collections.emptyList();
        switch (type) {
            case VOCAB: {
                List<VocabItem> words = ContentClassifier.extractVocab(content);
                String vocabSummary = words.isEmpty() ? summary
                        : "Danh sách " + words.size() + " từ vựng tiếng Anh.";
                return new SmartResult(type, "", vocabSummary, words, noTasks, false, reason);
            }
            case WORK:
                return new SmartResult(type, "", summary, noVocab,
                        ContentClassifier.extractTasks(content), false, reason);
            case ROUTINE: {
                List<TaskItem> schedule = ContentClassifier.extractSchedule(content);
                String routineSummary = schedule.isEmpty() ? summary
                        : "Lịch hằng ngày gồm " + schedule.size() + " mốc giờ cần nhắc.";
                return new SmartResult(type, "", routineSummary, noVocab, schedule, false, reason);
            }
            case STUDY:
                return new SmartResult(type, "", summary, noVocab,
                        ContentClassifier.extractEvents(content), false, reason);
            default:
                return new SmartResult(NoteType.GENERAL, "", summary, noVocab, noTasks, false, reason);
        }
    }

    private static String buildSmartPrompt(String title, String content, @Nullable NoteType forcedType) {
        String today = new SimpleDateFormat("EEEE, dd/MM/yyyy", new Locale("vi", "VN")).format(new Date());
        StringBuilder sb = new StringBuilder()
                .append("Bạn là trợ lý số hóa ghi chú. Ghi chú dưới đây được quét từ ảnh bằng OCR nên có thể sai chính tả. ")
                .append("Hôm nay là ").append(today).append(".\n")
                .append("Trả về đúng một đối tượng JSON, không bọc markdown, có dạng:\n")
                .append("{\"type\": \"VOCAB|WORK|ROUTINE|STUDY|GENERAL\", \"title\": \"...\", \"summary\": \"...\", ")
                .append("\"vocab\": [{\"word\": \"\", \"ipa\": \"\", \"pos\": \"\", \"meaning\": \"\", \"example\": \"\"}], ")
                .append("\"tasks\": [{\"text\": \"\", \"due\": \"\"}], ")
                .append("\"schedule\": [{\"time\": \"HH:mm\", \"text\": \"\"}], ")
                .append("\"events\": [{\"date\": \"dd/MM/yyyy\", \"text\": \"\"}]}\n");
        if (forcedType != null) {
            sb.append("Người dùng đã chọn loại ").append(forcedType.name())
                    .append(": đặt \"type\" là \"").append(forcedType.name()).append("\" và xử lý theo loại này.\n");
        } else {
            sb.append("Phân loại \"type\":\n")
                    .append("- VOCAB: nội dung tiếng Anh (đoạn văn, bài đọc, danh sách từ vựng Anh - Việt) dùng để học từ vựng.\n")
                    .append("- WORK: công việc: hạn nộp, báo cáo, hồ sơ/tệp cần nộp, cuộc họp, khách hàng, việc cần làm.\n")
                    .append("- ROUTINE: lịch sinh hoạt lặp lại mỗi ngày theo giờ (lịch uống thuốc, giờ ăn, ngủ, tập luyện).\n")
                    .append("- STUDY: kiến thức học tập (bài giảng, định nghĩa, công thức, lịch sử, văn hóa...).\n")
                    .append("- GENERAL: còn lại (nhật ký, danh sách mua sắm, ý tưởng...).\n");
        }
        sb.append("\"title\": tiêu đề ngắn gọn cho ghi chú (tối đa 60 ký tự, đã sửa lỗi chính tả, không viết hoa toàn bộ).\n")
                .append("Cách điền theo loại (các mảng không dùng để rỗng []):\n")
                .append("- VOCAB: \"vocab\" gồm các từ/cụm từ tiếng Anh đáng học nhất (danh sách từ vựng thì lấy đủ, tối đa 20; ")
                .append("đoạn văn thì chọn 5-12 từ): ipa là phiên âm IPA, pos là từ loại viết tắt (n, v, adj, adv, phr...), ")
                .append("meaning là nghĩa tiếng Việt ngắn gọn, example là một câu ví dụ tiếng Anh ngắn (ưu tiên câu trong ghi chú). ")
                .append("\"summary\": 1-2 câu tiếng Việt nói chủ đề.\n")
                .append("- WORK: \"summary\": 1-2 câu tiếng Việt nêu việc chính, hạn chót, nơi/cách nộp; \"tasks\": mỗi việc/tệp cần nộp là một mục ")
                .append("(text ngắn gọn tối đa 12 từ, bắt đầu bằng động từ, ví dụ \"Nộp báo cáo tổng kết (Word + PDF)\", không lặp lại nơi/cách nộp), ")
                .append("due là hạn dạng \"HH:mm dd/MM/yyyy\" ")
                .append("(bỏ phần không có, để \"\" nếu không có hạn), tối đa 12 mục.\n")
                .append("- ROUTINE: \"summary\": 1 câu tiếng Việt; \"schedule\": mỗi mốc giờ trong ngày là một mục, time dạng HH:mm 24 giờ, ")
                .append("text ghi rõ việc cần làm (ví dụ tên thuốc, liều, trước/sau ăn).\n")
                .append("- STUDY: \"summary\" 3-5 câu tiếng Việt nêu ý chính để tra cứu nhanh; ")
                .append("\"events\": CHỈ các sự kiện mà ghi chú ghi rõ cả ngày và tháng (date dạng dd/MM/yyyy, đúng như ghi chú; ")
                .append("không tự suy ra hay bịa ngày, sự kiện chỉ có năm thì bỏ qua), text là một câu ngắn nêu sự kiện.\n")
                .append("- GENERAL: chỉ \"summary\" 2-3 câu tiếng Việt.\n\n")
                .append("Tiêu đề: ").append(title).append("\nNội dung:\n").append(content);
        return sb.toString();
    }

    private static SmartResult parseSmartJson(String raw, String title, String content,
                                              @Nullable NoteType forcedType) throws JSONException {
        JSONObject root = new JSONObject(extractJson(raw));
        NoteType type = forcedType != null ? forcedType : NoteType.fromKey(str(root, "type"));
        String summary = str(root, "summary");
        List<VocabItem> vocab = new ArrayList<>();
        List<TaskItem> tasks = new ArrayList<>();

        switch (type) {
            case VOCAB:
                for (JSONObject o : objects(root, "vocab")) {
                    VocabItem item = new VocabItem(str(o, "word"), str(o, "ipa"), str(o, "pos"),
                            str(o, "meaning"), str(o, "example"));
                    if (!item.getWord().isEmpty() && !item.getMeaning().isEmpty()) vocab.add(item);
                }
                break;
            case WORK:
                for (JSONObject o : objects(root, "tasks")) {
                    if (!str(o, "text").isEmpty()) tasks.add(new TaskItem(str(o, "text"), str(o, "due"), false));
                }
                break;
            case ROUTINE:
                for (JSONObject o : objects(root, "schedule")) {
                    int minutes = ContentClassifier.parseClockMinutes(str(o, "time"));
                    if (minutes >= 0 && !str(o, "text").isEmpty()) {
                        tasks.add(new TaskItem(str(o, "text"), ContentClassifier.formatMinutes(minutes), false));
                    }
                }
                break;
            case STUDY:
                for (JSONObject o : objects(root, "events")) {
                    // Chỉ nhận ngày thật sự có trong ghi chú
                    if (ContentClassifier.isDateInText(str(o, "date"), content) && !str(o, "text").isEmpty()) {
                        tasks.add(new TaskItem(str(o, "text"), str(o, "date"), false));
                    }
                }
                if (tasks.isEmpty()) tasks.addAll(ContentClassifier.extractEvents(content));
                break;
            default:
                break;
        }
        if (summary.isEmpty() && vocab.isEmpty() && tasks.isEmpty()) {
            return buildOfflineSmartResult(title, content, type, "Phản hồi AI rỗng");
        }
        return new SmartResult(type, str(root, "title"), summary, vocab, tasks, true, null);
    }

    /** Lấy phần JSON trong phản hồi (bỏ chữ thừa hoặc khung markdown nếu có). */
    private static String extractJson(String raw) {
        String cleaned = raw.trim();
        int firstBrace = cleaned.indexOf('{');
        int lastBrace = cleaned.lastIndexOf('}');
        return firstBrace >= 0 && lastBrace > firstBrace ? cleaned.substring(firstBrace, lastBrace + 1) : cleaned;
    }

    /** Giá trị chuỗi của khóa, "" nếu thiếu hoặc null (optString trả về "null" với giá trị null). */
    private static String str(JSONObject o, String key) {
        return o.isNull(key) ? "" : o.optString(key, "").trim();
    }

    private static List<JSONObject> objects(JSONObject root, String key) {
        List<JSONObject> list = new ArrayList<>();
        JSONArray arr = root.optJSONArray(key);
        if (arr == null) return list;
        for (int i = 0; i < arr.length(); i++) {
            JSONObject item = arr.optJSONObject(i);
            if (item != null) list.add(item);
        }
        return list;
    }

    /** Tóm tắt offline: lấy tối đa 3 câu đầu (khoảng 260 ký tự) khi không gọi được API. */
    public static String buildOfflineSummary(String title, String content) {
        String clean = content == null ? "" : content.trim();
        StringBuilder summary = new StringBuilder();
        int count = 0;
        for (String s : clean.split("(?<=[.!?\\n])\\s+")) {
            String t = s.trim();
            if (t.isEmpty()) continue;
            if (summary.length() > 0) summary.append(' ');
            summary.append(t);
            count++;
            if (count >= 3 || summary.length() >= 260) break;
        }
        if (summary.length() == 0 && title != null) summary.append(title.trim());
        return summary.toString();
    }

    /** Model đang dùng bị lỗi hoặc phản hồi quá lâu thì tự thử lại một lần bằng model khác. */
    private static String callGemini(String apiKey, String model, String prompt, boolean expectJson)
            throws IOException {
        try {
            return requestGemini(apiKey, model, prompt, expectJson);
        } catch (ModelUnavailableException | SocketTimeoutException e) {
            String fallback = AiPrefs.DEFAULT_MODEL.equals(model) ? AiPrefs.BACKUP_MODEL : AiPrefs.DEFAULT_MODEL;
            return requestGemini(apiKey, fallback, prompt, expectJson);
        }
    }

    private static String requestGemini(String apiKey, String model, String prompt, boolean expectJson)
            throws IOException {
        URL url = new URL(String.format(BASE_URL, URLEncoder.encode(model, "UTF-8")));

        HttpURLConnection conn = (HttpURLConnection) url.openConnection();
        conn.setRequestMethod("POST");
        conn.setConnectTimeout(CONNECT_TIMEOUT_MS);
        conn.setReadTimeout(READ_TIMEOUT_MS);
        conn.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
        // Gửi khóa qua header thay vì URL để không lộ trong log
        conn.setRequestProperty("x-goog-api-key", apiKey);
        conn.setDoOutput(true);

        try {
            JSONObject body = new JSONObject();
            JSONArray parts = new JSONArray().put(new JSONObject().put("text", prompt));
            body.put("contents", new JSONArray().put(new JSONObject().put("parts", parts)));
            if (expectJson) {
                body.put("generationConfig", new JSONObject().put("responseMimeType", "application/json"));
            }

            try (OutputStream os = conn.getOutputStream()) {
                os.write(body.toString().getBytes(StandardCharsets.UTF_8));
            }

            int status = conn.getResponseCode();
            InputStream stream = status >= 200 && status < 300 ? conn.getInputStream() : conn.getErrorStream();
            String responseText = readAll(stream);
            if (status == HttpURLConnection.HTTP_NOT_FOUND || status == 429 || status >= 500) {
                throw new ModelUnavailableException("HTTP " + status + " (" + model + "): "
                        + extractError(responseText));
            }
            if (status < 200 || status >= 300) {
                throw new IOException("HTTP " + status + ": " + extractError(responseText));
            }
            return extractTextFromResponse(responseText);
        } catch (JSONException e) {
            throw new IOException("Lỗi phân tích phản hồi JSON", e);
        } finally {
            conn.disconnect();
        }
    }

    private static String extractTextFromResponse(String responseText) throws JSONException, IOException {
        JSONObject root = new JSONObject(responseText);
        JSONArray candidates = root.optJSONArray("candidates");
        if (candidates == null || candidates.length() == 0) {
            throw new IOException("Không nhận được kết quả từ Gemini");
        }
        JSONObject content = candidates.getJSONObject(0).optJSONObject("content");
        JSONArray parts = content != null ? content.optJSONArray("parts") : null;
        StringBuilder text = new StringBuilder();
        if (parts != null) {
            for (int i = 0; i < parts.length(); i++) {
                JSONObject part = parts.optJSONObject(i);
                if (part == null || part.optBoolean("thought", false)) continue;
                text.append(part.optString("text", ""));
            }
        }
        if (text.toString().trim().isEmpty()) {
            throw new IOException("Gemini không trả về nội dung");
        }
        return text.toString();
    }

    private static String extractError(String errBody) {
        if (errBody == null || errBody.trim().isEmpty()) return "Không rõ nguyên nhân";
        try {
            JSONObject obj = new JSONObject(errBody);
            JSONObject err = obj.optJSONObject("error");
            if (err != null && err.has("message")) return err.getString("message");
        } catch (JSONException ignored) {
        }
        return errBody.length() > 140 ? errBody.substring(0, 140) : errBody;
    }

    private static String readAll(InputStream in) throws IOException {
        if (in == null) return "";
        StringBuilder sb = new StringBuilder();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                sb.append(line).append('\n');
            }
        }
        return sb.toString();
    }
}
