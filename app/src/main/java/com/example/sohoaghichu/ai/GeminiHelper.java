package com.example.sohoaghichu.ai;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * Tích hợp Gemini REST API cho 2 tác vụ chính:
 * 1. Khôi phục dấu tiếng Việt và sửa lỗi chính tả sau OCR.
 * 2. Tóm tắt ý chính và tự động sinh bộ Flashcard ôn tập.
 *
 * Nếu chưa cấu hình API key hoặc thiết bị mất mạng, ứng dụng tự động chuyển sang
 * chế độ xử lý Offline (fallback) để không làm gián đoạn trải nghiệm.
 */
public final class GeminiHelper {

    private static final String BASE_URL =
            "https://generativelanguage.googleapis.com/v1beta/models/%s:generateContent?key=%s";
    private static final int CONNECT_TIMEOUT_MS = 15_000;
    private static final int READ_TIMEOUT_MS = 30_000;

    public static final class FlashcardDraft {
        public final String question;
        public final String answer;

        public FlashcardDraft(String question, String answer) {
            this.question = question;
            this.answer = answer;
        }
    }

    public static final class StudyResult {
        public final String summary;
        public final List<FlashcardDraft> flashcards;
        public final boolean usedAi;
        public final String fallbackReason;

        public StudyResult(String summary, List<FlashcardDraft> flashcards,
                           boolean usedAi, String fallbackReason) {
            this.summary = summary;
            this.flashcards = flashcards;
            this.usedAi = usedAi;
            this.fallbackReason = fallbackReason;
        }
    }

    private GeminiHelper() {
    }

    /** Khôi phục dấu tiếng Việt và sửa lỗi nhận dạng OCR bằng Gemini API. */
    public static String fixVietnameseAndSpelling(Context context, String rawText) throws IOException {
        if (!AiPrefs.hasApiKey(context)) {
            throw new IOException("Chưa có Gemini API Key. Hãy nhập trong mục Cài đặt.");
        }
        String prompt = "Hãy sửa lỗi chính tả và khôi phục đầy đủ dấu tiếng Việt cho đoạn văn bản "
                + "được nhận dạng từ ảnh (OCR) dưới đây. Giữ nguyên ý nghĩa, bố cục dòng hợp lý, "
                + "chỉ trả về văn bản đã sửa, không thêm lời giải thích:\n\n" + rawText;
        String response = callGemini(AiPrefs.getApiKey(context), AiPrefs.getModel(context), prompt, false);
        return response.trim();
    }

    /**
     * Tóm tắt ghi chú và sinh 3-5 Flashcard.
     * Tự động dùng fallback Offline nếu chưa có API Key hoặc lỗi kết nối mạng.
     */
    public static StudyResult summarizeAndExtractFlashcards(Context context, String title, String content) {
        if (!AiPrefs.hasApiKey(context)) {
            return buildOfflineStudyResult(title, content, "Chưa cấu hình API Key");
        }
        try {
            String prompt = "Dựa vào ghi chú sau, hãy trả về đúng một đối tượng JSON có cấu trúc:\n"
                    + "{\"summary\": \"Tóm tắt ngắn gọn 2-4 câu bằng tiếng Việt\", "
                    + "\"flashcards\": [{\"question\": \"Câu hỏi ngắn\", \"answer\": \"Đáp án súc tích\"}]}\n"
                    + "Sinh từ 3 đến 5 flashcard trọng tâm nhất. Không bọc trong markdown.\n\n"
                    + "Tiêu đề: " + title + "\nNội dung:\n" + content;
            String rawJson = callGemini(AiPrefs.getApiKey(context), AiPrefs.getModel(context), prompt, true);
            return parseStudyJson(rawJson, title, content);
        } catch (IOException | JSONException e) {
            return buildOfflineStudyResult(title, content, "Mất mạng hoặc lỗi API (" + e.getMessage() + ")");
        }
    }

    /** Tách tóm tắt + flashcard cơ bản hoàn toàn offline khi không gọi được API. */
    public static StudyResult buildOfflineStudyResult(String title, String content, String reason) {
        String clean = content == null ? "" : content.trim();
        String[] sentences = clean.split("(?<=[.!?\\n])\\s+");
        StringBuilder summary = new StringBuilder();
        int count = 0;
        for (String s : sentences) {
            String t = s.trim();
            if (t.isEmpty()) continue;
            if (summary.length() > 0) summary.append(' ');
            summary.append(t);
            count++;
            if (count >= 3 || summary.length() >= 260) break;
        }
        if (summary.length() == 0 && title != null) {
            summary.append(title.trim());
        }

        List<FlashcardDraft> cards = new ArrayList<>();
        for (String line : clean.split("\\r?\\n")) {
            String trimmed = line.trim();
            if (trimmed.length() < 6) continue;
            int sepIdx = trimmed.indexOf(':');
            if (sepIdx <= 1) sepIdx = trimmed.indexOf(" - ");
            if (sepIdx > 1 && sepIdx < trimmed.length() - 2) {
                String q = trimmed.substring(0, sepIdx).replaceAll("^[-*•\\d.)\\s]+", "").trim();
                String a = trimmed.substring(sepIdx + (trimmed.charAt(sepIdx) == ':' ? 1 : 3)).trim();
                if (!q.isEmpty() && !a.isEmpty()) {
                    cards.add(new FlashcardDraft(q + " là gì?", a));
                }
            }
            if (cards.size() >= 5) break;
        }
        if (cards.isEmpty() && !clean.isEmpty()) {
            String topic = (title == null || title.trim().isEmpty()) ? "ghi chú này" : title.trim();
            cards.add(new FlashcardDraft("Nội dung chính của \"" + topic + "\" là gì?", summary.toString()));
        }
        return new StudyResult(summary.toString(), cards, false, reason);
    }

    private static StudyResult parseStudyJson(String raw, String title, String content) throws JSONException {
        String cleaned = raw.trim();
        if (cleaned.startsWith("```")) {
            int firstBrace = cleaned.indexOf('{');
            int lastBrace = cleaned.lastIndexOf('}');
            if (firstBrace >= 0 && lastBrace > firstBrace) {
                cleaned = cleaned.substring(firstBrace, lastBrace + 1);
            }
        }
        JSONObject root = new JSONObject(cleaned);
        String summary = root.optString("summary", "").trim();
        List<FlashcardDraft> drafts = new ArrayList<>();
        JSONArray arr = root.optJSONArray("flashcards");
        if (arr != null) {
            for (int i = 0; i < arr.length(); i++) {
                JSONObject item = arr.optJSONObject(i);
                if (item == null) continue;
                String q = item.optString("question", "").trim();
                String a = item.optString("answer", "").trim();
                if (!q.isEmpty() && !a.isEmpty()) {
                    drafts.add(new FlashcardDraft(q, a));
                }
            }
        }
        if (summary.isEmpty() && drafts.isEmpty()) {
            return buildOfflineStudyResult(title, content, "Phản hồi AI rỗng");
        }
        return new StudyResult(summary, drafts, true, null);
    }

    private static String callGemini(String apiKey, String model, String prompt, boolean expectJson)
            throws IOException {
        String encodedModel = URLEncoder.encode(model, "UTF-8");
        String encodedKey = URLEncoder.encode(apiKey, "UTF-8");
        URL url = new URL(String.format(BASE_URL, encodedModel, encodedKey));

        HttpURLConnection conn = (HttpURLConnection) url.openConnection();
        conn.setRequestMethod("POST");
        conn.setConnectTimeout(CONNECT_TIMEOUT_MS);
        conn.setReadTimeout(READ_TIMEOUT_MS);
        conn.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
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
        if (parts == null || parts.length() == 0) {
            throw new IOException("Nội dung trả về trống");
        }
        return parts.getJSONObject(0).optString("text", "");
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
