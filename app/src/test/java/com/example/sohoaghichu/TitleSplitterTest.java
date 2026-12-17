package com.example.sohoaghichu;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.example.sohoaghichu.util.OcrLine;
import com.example.sohoaghichu.util.SplitText;
import com.example.sohoaghichu.util.TitleSplitter;

import org.junit.Test;

import java.util.Arrays;
import java.util.List;

public class TitleSplitterTest {

    @Test
    public void bigHeadingOnTwoLinesBecomesTitleAndLeavesContent() {
        List<OcrLine> lines = Arrays.asList(
                new OcrLine("LỊCH UỐNG THUỐC HẰNG", 62, 0),
                new OcrLine("NGÀY", 60, 0),
                new OcrLine("Dán ở tủ lạnh, uống đúng giờ mỗi ngày", 34, 1),
                new OcrLine("06:30 – Thuốc dạ dày: 1 viên, trước ăn sáng", 44, 2),
                new OcrLine("07:30 – Thuốc huyết áp: 1 viên, sau ăn sáng", 44, 2));

        SplitText split = TitleSplitter.split(lines);

        assertTrue(split.getFromHeading());
        assertEquals("LỊCH UỐNG THUỐC HẰNG NGÀY", split.getTitle());
        assertTrue(split.getContent().startsWith("Dán ở tủ lạnh"));
        assertFalse(split.getContent().contains("LỊCH UỐNG"));
    }

    @Test
    public void allCapsHeadingIsSplitEvenWithSameHeight() {
        List<OcrLine> lines = Arrays.asList(
                new OcrLine("XA", 30, 0),
                new OcrLine("A WEEKEND IN HOI AN", 40, 1),
                new OcrLine("Last summer, my family visited the ancient town of Hoi An.", 40, 2),
                new OcrLine("We wandered along the narrow streets.", 40, 2));

        SplitText split = TitleSplitter.split(lines);

        assertEquals("A WEEKEND IN HOI AN", split.getTitle());
        assertTrue(split.getContent().startsWith("Last summer"));
        assertFalse(split.getContent().contains("XA"));
    }

    @Test
    public void paragraphWithoutHeadingKeepsWholeContent() {
        List<OcrLine> lines = Arrays.asList(
                new OcrLine("Climate change is one of the biggest problems of our time.", 40, 0),
                new OcrLine("Scientists say the temperature of the Earth is rising.", 40, 0));

        SplitText split = TitleSplitter.split(lines);

        assertFalse(split.getFromHeading());
        assertEquals("Climate change is one of the biggest problems of our time.", split.getTitle());
        assertTrue(split.getContent().startsWith("Climate change"));
    }

    @Test
    public void stripsTitleRepeatedAtStartOfContent() {
        String content = "LỊCH UỐNG THUỐC HẰNG\nNGÀY\n06:30 – Thuốc dạ dày";
        assertEquals("06:30 – Thuốc dạ dày", TitleSplitter.stripLeadingTitle(content, "Lịch uống thuốc hằng ngày"));
        assertEquals(content, TitleSplitter.stripLeadingTitle(content, "Ghi chú khác"));
    }
}
