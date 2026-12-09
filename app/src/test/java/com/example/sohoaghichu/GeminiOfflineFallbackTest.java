package com.example.sohoaghichu;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.example.sohoaghichu.ai.GeminiHelper;

import org.junit.Test;

public class GeminiOfflineFallbackTest {

    @Test
    public void extractsDefinitionLinesIntoFlashcardsOffline() {
        String content = "Activity: Thành phần biểu diễn một màn hình giao diện.\n"
                + "SQLite - Hệ quản trị cơ sở dữ liệu nhúng nhẹ trên Android.\n"
                + "FileProvider: Cung cấp URI an toàn giữa các ứng dụng.";

        GeminiHelper.StudyResult result =
                GeminiHelper.buildOfflineStudyResult("Kiến thức Android", content, "Chưa cấu hình API Key");

        assertFalse(result.usedAi);
        assertFalse(result.summary.isEmpty());
        assertEquals(3, result.flashcards.size());
        assertEquals("Activity là gì?", result.flashcards.get(0).question);
        assertTrue(result.flashcards.get(1).answer.contains("SQLite") == false);
    }

    @Test
    public void createsFallbackCardWhenNoColonOrDashExists() {
        String content = "ML Kit chạy trực tiếp trên thiết bị và không cần kết nối mạng.";

        GeminiHelper.StudyResult result =
                GeminiHelper.buildOfflineStudyResult("ML Kit OCR", content, "Offline");

        assertEquals(1, result.flashcards.size());
        assertTrue(result.flashcards.get(0).question.contains("ML Kit OCR"));
    }
}
