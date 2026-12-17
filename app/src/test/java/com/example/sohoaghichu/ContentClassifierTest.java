package com.example.sohoaghichu;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.example.sohoaghichu.ai.ContentClassifier;
import com.example.sohoaghichu.ai.DueTime;
import com.example.sohoaghichu.ai.GeminiHelper;
import com.example.sohoaghichu.ai.NoteType;
import com.example.sohoaghichu.ai.PlannedReminder;
import com.example.sohoaghichu.ai.ReminderPlanner;
import com.example.sohoaghichu.ai.TaskItem;
import com.example.sohoaghichu.ai.VocabItem;

import org.junit.Test;

import java.util.Calendar;
import java.util.Collections;
import java.util.List;

public class ContentClassifierTest {

    private static final String VOCAB_LIST = "Unit 5: Travel\n"
            + "1. luggage (n): hành lý\n"
            + "2. destination /ˌdestɪˈneɪʃn/ (n) - điểm đến\n"
            + "Ex: Paris is a popular destination.\n"
            + "3. book (v): đặt chỗ\n"
            + "4. affordable (adj) giá phải chăng";

    private static final String ENGLISH_TEXT = "Climate change is one of the biggest problems of our time. "
            + "Scientists say that the temperature of the Earth is rising because of human activities.";

    private static final String WORK_NOTE = "Công việc tuần này\n"
            + "- Họp nhóm dự án lúc 9h thứ 2\n"
            + "- Gửi báo cáo tiến độ cho khách hàng trước 20/12\n"
            + "- Gọi điện xác nhận hợp đồng";

    private static final String ROUTINE_NOTE = "LỊCH UỐNG THUỐC HẰNG NGÀY\n"
            + "06:30 – Thuốc dạ dày (uống trước ăn sáng 30 phút)\n"
            + "07:30 – Thuốc huyết áp: 1 viên sau ăn sáng\n"
            + "12:00 – Vitamin tổng hợp: 1 viên sau ăn trưa\n"
            + "21h – Thuốc mỡ máu: 1 viên trước khi ngủ";

    private static final String HISTORY_NOTE = "LỊCH SỬ VĂN HÓA VIỆT NAM\n"
            + "Ngày 2/9/1945, tại Quảng trường Ba Đình, Chủ tịch Hồ Chí Minh đọc Tuyên ngôn Độc lập.\n"
            + "Ngày 23/11/1945, Người ký Sắc lệnh số 65/SL về bảo tồn cổ tích.\n"
            + "Năm 1993, Quần thể di tích Cố đô Huế trở thành di sản thế giới đầu tiên của Việt Nam.";

    /** 10:00 ngày 17/12/2026 (thứ Năm). */
    private static final long NOW = at(2026, 12, 17, 10, 0);

    private static long at(int year, int month, int day, int hour, int minute) {
        Calendar c = Calendar.getInstance();
        c.clear();
        c.set(year, month - 1, day, hour, minute, 0);
        return c.getTimeInMillis();
    }

    @Test
    public void detectsVocabularyListAndExtractsWords() {
        assertEquals(NoteType.VOCAB, ContentClassifier.classify(VOCAB_LIST));

        List<VocabItem> words = ContentClassifier.extractVocab(VOCAB_LIST);
        assertEquals(4, words.size());
        assertEquals("luggage", words.get(0).getWord());
        assertEquals("n", words.get(0).getPos());
        assertEquals("hành lý", words.get(0).getMeaning());
        assertEquals("ˌdestɪˈneɪʃn", words.get(1).getIpa());
        assertEquals("Paris is a popular destination.", words.get(1).getExample());
        assertEquals("giá phải chăng", words.get(3).getMeaning());
    }

    @Test
    public void vocabListIsStoredInMemoAndExported() {
        VocabItem item = new VocabItem("destination", "/ˌdestɪˈneɪʃn/", "(n)", "điểm đến", "Paris is a popular destination.");
        assertEquals("/ˌdestɪˈneɪʃn/", item.ipaText());
        assertEquals("n", item.posText());
        assertEquals("destination /ˌdestɪˈneɪʃn/ (n): điểm đến. Ví dụ: Paris is a popular destination.",
                item.toPlainText());

        List<VocabItem> words = ContentClassifier.extractVocab(VOCAB_LIST);
        String memo = ContentClassifier.encodeVocab(words);
        assertEquals(words, ContentClassifier.decodeVocab(memo));
        assertTrue(ContentClassifier.memoToPlainText(NoteType.VOCAB, memo).startsWith("• luggage (n): hành lý"));
    }

    @Test
    public void detectsEnglishParagraphAsVocabulary() {
        assertEquals(NoteType.VOCAB, ContentClassifier.classify(ENGLISH_TEXT));
    }

    @Test
    public void detectsWorkNoteAndExtractsTasksWithDeadline() {
        assertEquals(NoteType.WORK, ContentClassifier.classify(WORK_NOTE));

        List<TaskItem> tasks = ContentClassifier.extractTasks(WORK_NOTE);
        assertEquals(3, tasks.size());
        assertEquals("Họp nhóm dự án lúc 9h thứ 2", tasks.get(0).getText());
        assertEquals("9h thứ 2", tasks.get(0).getDue());
        assertEquals("20/12", tasks.get(1).getDue());
        assertEquals("", tasks.get(2).getDue());
    }

    @Test
    public void detectsStudyAndGeneralNotes() {
        String study = "Chương 3: Vòng đời Activity\n"
                + "onCreate: được gọi khi Activity được tạo lần đầu tiên.\n"
                + "onResume: Activity bắt đầu tương tác với người dùng.";
        assertEquals(NoteType.STUDY, ContentClassifier.classify(study));

        String general = "Đi chợ mua rau, trứng, sữa và một ít trái cây cho cả nhà.";
        assertEquals(NoteType.GENERAL, ContentClassifier.classify(general));
        assertEquals(NoteType.GENERAL, ContentClassifier.classify("   "));
    }

    @Test
    public void encodesAndDecodesMemoTasks() {
        List<TaskItem> tasks = ContentClassifier.extractTasks("[x] Nộp báo cáo | hạn: 17h thứ 6\n[ ] Gọi khách hàng");
        assertEquals("Nộp báo cáo", tasks.get(0).getText());
        assertTrue(tasks.get(0).isDone());
        assertFalse(tasks.get(1).isDone());

        String memo = ContentClassifier.encodeTasks(tasks);
        List<TaskItem> decoded = ContentClassifier.decodeTasks(memo);
        assertEquals(tasks, decoded);
        assertEquals(1, ContentClassifier.countPending(decoded));
        assertEquals("17h thứ 6", decoded.get(0).getDue());
    }

    @Test
    public void offlineFallbackFollowsNoteType() {
        GeminiHelper.SmartResult vocab = GeminiHelper.buildOfflineSmartResult("Travel", VOCAB_LIST, null, "Offline");
        assertEquals(NoteType.VOCAB, vocab.type);
        assertEquals(4, vocab.vocab.size());
        assertEquals("luggage", vocab.vocab.get(0).getWord());
        assertEquals("hành lý", vocab.vocab.get(0).getMeaning());
        assertTrue(vocab.tasks.isEmpty());

        GeminiHelper.SmartResult work = GeminiHelper.buildOfflineSmartResult("Tuần này", WORK_NOTE, null, "Offline");
        assertEquals(NoteType.WORK, work.type);
        assertTrue(work.vocab.isEmpty());
        assertEquals(3, work.tasks.size());

        GeminiHelper.SmartResult general = GeminiHelper.buildOfflineSmartResult(
                "Ghi chú", WORK_NOTE, NoteType.GENERAL, "Offline");
        assertEquals(NoteType.GENERAL, general.type);
        assertTrue(general.vocab.isEmpty());
        assertTrue(general.tasks.isEmpty());
        assertFalse(general.summary.isEmpty());
    }

    @Test
    public void detectsRoutineAndExtractsDailyTimes() {
        assertEquals(NoteType.ROUTINE, ContentClassifier.classify(ROUTINE_NOTE));

        List<TaskItem> items = ContentClassifier.extractSchedule(ROUTINE_NOTE);
        assertEquals(4, items.size());
        assertEquals("06:30", items.get(0).getDue());
        assertEquals("Thuốc dạ dày (uống trước ăn sáng 30 phút)", items.get(0).getText());
        assertEquals("21:00", items.get(3).getDue());

        GeminiHelper.SmartResult offline = GeminiHelper.buildOfflineSmartResult("Thuốc", ROUTINE_NOTE, null, "Offline");
        assertEquals(NoteType.ROUTINE, offline.type);
        assertEquals(4, offline.tasks.size());
    }

    @Test
    public void detectsHistoryAsStudyAndExtractsDatedEvents() {
        assertEquals(NoteType.STUDY, ContentClassifier.classify(HISTORY_NOTE));

        List<TaskItem> events = ContentClassifier.extractEvents(HISTORY_NOTE);
        assertEquals(2, events.size());
        assertEquals("02/09/1945", events.get(0).getDue());
        assertTrue(events.get(0).getText().startsWith("Ngày 2/9/1945"));
        assertEquals("23/11/1945", events.get(1).getDue());

        // Ngày AI trả về phải có trong ghi chú
        assertTrue(ContentClassifier.isDateInText("02/09/1945", HISTORY_NOTE));
        assertFalse(ContentClassifier.isDateInText("01/01/1993", HISTORY_NOTE));
        assertFalse(ContentClassifier.isDateInText("23/11/2005", HISTORY_NOTE));
    }

    @Test
    public void parsesDeadlinesRelativeToNow() {
        DueTime withDate = ContentClassifier.parseDue("17h00 25/12 thứ Sáu", NOW);
        assertEquals(at(2026, 12, 25, 17, 0), withDate.getMillis());
        assertTrue(withDate.getHasTime());

        assertEquals(at(2026, 12, 18, 9, 0), ContentClassifier.parseDue("9h thứ 6", NOW).getMillis());

        DueTime dateOnly = ContentClassifier.parseDue("05/01", NOW);
        assertEquals(at(2027, 1, 5, 8, 0), dateOnly.getMillis());
        assertFalse(dateOnly.getHasTime());

        assertNull(ContentClassifier.parseDue("sớm nhất có thể", NOW));
    }

    @Test
    public void plansDailyDeadlineAndAnniversaryReminders() {
        List<PlannedReminder> routine = ReminderPlanner.plan("Lịch uống thuốc", NoteType.ROUTINE,
                ContentClassifier.extractSchedule(ROUTINE_NOTE), NOW);
        assertEquals(4, routine.size());
        assertEquals(at(2026, 12, 17, 12, 0), routine.get(0).getTriggerAt());
        assertEquals(at(2026, 12, 18, 6, 30), routine.get(2).getTriggerAt());

        List<PlannedReminder> deadline = ReminderPlanner.plan("Dự án", NoteType.WORK,
                Collections.singletonList(new TaskItem("Nộp báo cáo", "17:00 25/12/2026", false)), NOW);
        assertEquals(2, deadline.size());
        assertEquals(at(2026, 12, 24, 17, 0), deadline.get(0).getTriggerAt());
        assertEquals(at(2026, 12, 25, 16, 0), deadline.get(1).getTriggerAt());
        assertTrue(ReminderPlanner.plan("Dự án", NoteType.WORK,
                Collections.singletonList(new TaskItem("Nộp báo cáo", "17:00 25/12/2026", true)), NOW).isEmpty());

        List<TaskItem> twoFiles = java.util.Arrays.asList(
                new TaskItem("Nộp báo cáo", "17:00 25/12/2026", false),
                new TaskItem("Nộp slide", "17:00 25/12/2026", false));
        List<PlannedReminder> grouped = ReminderPlanner.plan("Dự án", NoteType.WORK, twoFiles, NOW);
        assertEquals(2, grouped.size());
        assertEquals("Còn 1 ngày: 2 việc · Dự án", grouped.get(0).getTitle());
        assertTrue(grouped.get(0).getText().contains("• Nộp slide"));

        List<PlannedReminder> history = ReminderPlanner.plan("Lịch sử", NoteType.STUDY,
                ContentClassifier.extractEvents(HISTORY_NOTE), NOW);
        assertEquals(at(2027, 9, 2, 8, 0), history.get(0).getTriggerAt());
        assertEquals(at(2027, 11, 23, 8, 0), history.get(1).getTriggerAt());
    }
}
