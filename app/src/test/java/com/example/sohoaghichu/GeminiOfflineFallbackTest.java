package com.example.sohoaghichu;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.example.sohoaghichu.ai.GeminiHelper;
import com.example.sohoaghichu.ai.NoteType;

import org.junit.Test;

public class GeminiOfflineFallbackTest {

    @Test
    public void summarizesFirstSentencesOffline() {
        String content = "Activity là thành phần biểu diễn một màn hình giao diện. "
                + "SQLite là hệ quản trị cơ sở dữ liệu nhúng trên Android. "
                + "FileProvider cung cấp URI an toàn giữa các ứng dụng. "
                + "Câu thứ tư không được đưa vào tóm tắt.";

        String summary = GeminiHelper.buildOfflineSummary("Kiến thức Android", content);

        assertTrue(summary.startsWith("Activity là thành phần"));
        assertTrue(summary.contains("FileProvider"));
        assertFalse(summary.contains("Câu thứ tư"));
    }

    @Test
    public void offlineStudyNoteKeepsSummaryAndDatedEvents() {
        String content = "Ngày 2/9/1945, Chủ tịch Hồ Chí Minh đọc Tuyên ngôn Độc lập.\n"
                + "Năm 1993, Cố đô Huế trở thành di sản thế giới.";

        GeminiHelper.SmartResult result =
                GeminiHelper.buildOfflineSmartResult("Lịch sử", content, NoteType.STUDY, "Offline");

        assertFalse(result.usedAi);
        assertFalse(result.summary.isEmpty());
        assertEquals(1, result.tasks.size());
        assertEquals("02/09/1945", result.tasks.get(0).getDue());
        assertTrue(result.vocab.isEmpty());
    }
}
