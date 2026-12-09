package com.example.sohoaghichu;

import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.FileProvider;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.bumptech.glide.Glide;
import com.example.sohoaghichu.ai.GeminiHelper;
import com.example.sohoaghichu.data.Category;
import com.example.sohoaghichu.data.Flashcard;
import com.example.sohoaghichu.data.Note;
import com.example.sohoaghichu.data.NoteDbHelper;
import com.example.sohoaghichu.ocr.OcrHelper;
import com.example.sohoaghichu.util.DateTimeUtils;
import com.example.sohoaghichu.util.ExportUtils;
import com.example.sohoaghichu.util.ImageUtils;
import com.google.android.material.appbar.AppBarLayout;
import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.progressindicator.LinearProgressIndicator;
import com.google.android.material.textfield.TextInputEditText;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Tạo ghi chú mới từ ảnh (tự chạy OCR) hoặc xem/sửa ghi chú đã lưu.
 * Hỗ trợ AI khôi phục dấu tiếng Việt, tóm tắt + sinh Flashcard, đọc to (TTS),
 * phân loại danh mục, xuất TXT/PDF, chia sẻ và xóa.
 */
public class NoteEditActivity extends AppCompatActivity {

    public static final String EXTRA_NOTE_ID = "extra_note_id";
    public static final String EXTRA_IMAGE_PATH = "extra_image_path";
    private static final String STATE_OCR_DONE = "state_ocr_done";
    private static final int MAX_TITLE_LENGTH = 60;

    private MaterialToolbar toolbar;
    private LinearProgressIndicator progressOcr;
    private MaterialCardView cardImage, cardSummary;
    private ImageView ivImage;
    private TextView tvOcrStatus, tvStats, tvSummary, tvFlashcardCount;
    private TextInputEditText edtTitle, edtContent;
    private Spinner spCategory;
    private MaterialButton btnAiFix, btnAiSummarize, btnSpeak, btnAddFlashcard;

    private NoteDbHelper db;
    private OcrHelper ocrHelper;
    private TextToSpeech tts;
    private boolean ttsReady;
    private boolean ttsSpeaking;
    private final ExecutorService executor = Executors.newSingleThreadExecutor();

    private final List<Category> categories = new ArrayList<>();
    /** Ghi chú đang mở; id = -1 nghĩa là ghi chú mới chưa lưu. */
    private Note note;
    private String imagePath;
    private String originalTitle = "";
    private String originalContent = "";
    private Long originalCategoryId;
    private boolean ocrDone;
    private boolean ocrRunning;
    private boolean aiRunning;

    private final ActivityResultLauncher<String> exportTxtLauncher =
            registerForActivityResult(new ActivityResultContracts.CreateDocument("text/plain"), uri -> {
                if (uri == null) return;
                Note snapshot = buildSnapshot();
                ExportUtils.runAsync(this, executor,
                        () -> ExportUtils.writeText(this, uri, ExportUtils.buildNoteText(this, snapshot)));
            });

    private final ActivityResultLauncher<String> exportPdfLauncher =
            registerForActivityResult(new ActivityResultContracts.CreateDocument("application/pdf"), uri -> {
                if (uri == null) return;
                Note snapshot = buildSnapshot();
                ExportUtils.runAsync(this, executor, () -> ExportUtils.writePdf(this, uri, snapshot));
            });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_note_edit);

        toolbar = findViewById(R.id.toolbar);
        progressOcr = findViewById(R.id.progressOcr);
        cardImage = findViewById(R.id.cardImage);
        cardSummary = findViewById(R.id.cardSummary);
        ivImage = findViewById(R.id.ivImage);
        tvOcrStatus = findViewById(R.id.tvOcrStatus);
        tvStats = findViewById(R.id.tvStats);
        tvSummary = findViewById(R.id.tvSummary);
        tvFlashcardCount = findViewById(R.id.tvFlashcardCount);
        edtTitle = findViewById(R.id.edtTitle);
        edtContent = findViewById(R.id.edtContent);
        spCategory = findViewById(R.id.spCategory);
        btnAiFix = findViewById(R.id.btnAiFix);
        btnAiSummarize = findViewById(R.id.btnAiSummarize);
        btnSpeak = findViewById(R.id.btnSpeak);
        btnAddFlashcard = findViewById(R.id.btnAddFlashcard);
        AppBarLayout appBar = findViewById(R.id.appBar);

        db = NoteDbHelper.getInstance(this);
        ocrHelper = new OcrHelper();
        initTextToSpeech();

        long noteId = getIntent().getLongExtra(EXTRA_NOTE_ID, -1);
        if (noteId != -1) {
            note = db.getNoteById(noteId);
            if (note == null) {
                Toast.makeText(this, R.string.note_not_found, Toast.LENGTH_SHORT).show();
                finish();
                return;
            }
            imagePath = note.getImagePath();
            originalTitle = note.getTitle();
            originalContent = note.getContent();
            originalCategoryId = note.getCategoryId();
            edtTitle.setText(originalTitle);
            edtContent.setText(originalContent);
            ocrDone = true;
        } else {
            note = new Note();
            imagePath = getIntent().getStringExtra(EXTRA_IMAGE_PATH);
            ocrDone = savedInstanceState != null && savedInstanceState.getBoolean(STATE_OCR_DONE);
        }

        setupCategorySpinner();
        setupToolbar();
        showImage();
        renderSummaryAndFlashcardCount();

        btnAiFix.setOnClickListener(v -> runAiFixVietnamese());
        btnAiSummarize.setOnClickListener(v -> runAiSummarizeAndFlashcards());
        btnSpeak.setOnClickListener(v -> toggleSpeak());
        btnAddFlashcard.setOnClickListener(v -> showAddFlashcardDialog());

        edtContent.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                updateStats();
            }
        });
        updateStats();

        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                handleBack();
            }
        });

        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main), (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.ime());
            v.setPadding(bars.left, 0, bars.right, bars.bottom);
            appBar.setPadding(0, bars.top, 0, 0);
            return insets;
        });

        // Ghi chú mới: tự nhận dạng ngay (chạy lại nếu bị xoay màn hình giữa chừng)
        if (!ocrDone && imagePath != null) startOcr(false);
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putBoolean(STATE_OCR_DONE, ocrDone);
    }

    @Override
    protected void onStop() {
        super.onStop();
        stopSpeaking();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (ocrHelper != null) ocrHelper.close();
        if (tts != null) {
            tts.stop();
            tts.shutdown();
        }
        executor.shutdown();
    }

    private boolean isNewNote() {
        return note.getId() == -1;
    }

    private void setupCategorySpinner() {
        categories.clear();
        categories.add(new Category(-1, getString(R.string.category_none), 0));
        categories.addAll(db.getAllCategories());

        ArrayAdapter<Category> catAdapter = new ArrayAdapter<>(
                this, android.R.layout.simple_spinner_item, categories);
        catAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spCategory.setAdapter(catAdapter);

        Long targetId = note.getCategoryId();
        int selectedPos = 0;
        if (targetId != null) {
            for (int i = 1; i < categories.size(); i++) {
                if (categories.get(i).getId() == targetId) {
                    selectedPos = i;
                    break;
                }
            }
        }
        spCategory.setSelection(selectedPos);
    }

    private Long getSelectedCategoryId() {
        int pos = spCategory.getSelectedItemPosition();
        if (pos <= 0 || pos >= categories.size()) return null;
        return categories.get(pos).getId();
    }

    private void setupToolbar() {
        toolbar.setTitle(isNewNote() ? R.string.title_new_note : R.string.title_edit_note);
        toolbar.setNavigationOnClickListener(v -> handleBack());
        toolbar.inflateMenu(R.menu.menu_note_edit);
        refreshMenuState();
        toolbar.setOnMenuItemClickListener(this::onMenuItemClick);
    }

    private void refreshMenuState() {
        Menu menu = toolbar.getMenu();
        menu.findItem(R.id.action_ocr_again).setVisible(imagePath != null);
        menu.findItem(R.id.action_delete).setVisible(!isNewNote());
        MenuItem pinItem = menu.findItem(R.id.action_pin);
        pinItem.setTitle(note.isPinned() ? R.string.action_unpin : R.string.action_pin);
    }

    private boolean onMenuItemClick(MenuItem item) {
        int id = item.getItemId();
        if (id == R.id.action_save) {
            saveNote();
        } else if (id == R.id.action_copy) {
            copyContent();
        } else if (id == R.id.action_ocr_again) {
            confirmOcrAgain();
        } else if (id == R.id.action_pin) {
            note.setPinned(!note.isPinned());
            if (!isNewNote()) {
                db.setPinned(note.getId(), note.isPinned());
            }
            refreshMenuState();
            Toast.makeText(this, note.isPinned() ? R.string.note_pinned : R.string.note_unpinned,
                    Toast.LENGTH_SHORT).show();
        } else if (id == R.id.action_export_txt) {
            exportTxtLauncher.launch(ExportUtils.suggestFileName(buildSnapshot().getTitle(), "txt"));
        } else if (id == R.id.action_export_pdf) {
            exportPdfLauncher.launch(ExportUtils.suggestFileName(buildSnapshot().getTitle(), "pdf"));
        } else if (id == R.id.action_share) {
            ExportUtils.shareText(this, buildSnapshot());
        } else if (id == R.id.action_delete) {
            confirmDelete();
        } else {
            return false;
        }
        return true;
    }

    private void showImage() {
        if (imagePath == null) {
            cardImage.setVisibility(View.GONE);
            return;
        }
        Glide.with(this).load(new File(imagePath)).into(ivImage);
        cardImage.setOnClickListener(v -> openImageViewer());
    }

    /** Mở ảnh gốc bằng ứng dụng xem ảnh để phóng to. */
    private void openImageViewer() {
        Uri uri = FileProvider.getUriForFile(this, ImageUtils.getAuthority(this), new File(imagePath));
        Intent intent = new Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, "image/jpeg")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try {
            startActivity(intent);
        } catch (ActivityNotFoundException e) {
            Toast.makeText(this, R.string.error_no_viewer, Toast.LENGTH_SHORT).show();
        }
    }

    // ---------------------------------------------------------------- OCR

    private void confirmOcrAgain() {
        if (ocrRunning || aiRunning) return;
        if (textOf(edtContent).trim().isEmpty()) {
            startOcr(false);
            return;
        }
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.dialog_ocr_title)
                .setMessage(R.string.dialog_ocr_message)
                .setPositiveButton(R.string.btn_replace, (d, w) -> startOcr(false))
                .setNeutralButton(R.string.btn_append, (d, w) -> startOcr(true))
                .setNegativeButton(R.string.btn_cancel, null)
                .show();
    }

    private void startOcr(boolean append) {
        setOcrRunning(true);
        ocrHelper.recognize(this, new File(imagePath), new OcrHelper.Callback() {
            @Override
            public void onSuccess(@NonNull String text, int lineCount) {
                if (isFinishing() || isDestroyed()) return;
                setOcrRunning(false);
                ocrDone = true;
                if (text.isEmpty()) {
                    showStatus(getString(R.string.ocr_empty));
                    return;
                }
                String current = textOf(edtContent).trim();
                edtContent.setText(append && !current.isEmpty() ? current + "\n\n" + text : text);
                if (textOf(edtTitle).trim().isEmpty()) edtTitle.setText(suggestTitle(text));
                showStatus(getString(R.string.ocr_done, lineCount));
            }

            @Override
            public void onFailure(@NonNull Exception e) {
                if (isFinishing() || isDestroyed()) return;
                setOcrRunning(false);
                ocrDone = true;
                showStatus(getString(R.string.ocr_failed, e.getLocalizedMessage()));
            }
        });
    }

    private void setOcrRunning(boolean running) {
        ocrRunning = running;
        updateBusyUi();
        if (running) showStatus(getString(R.string.ocr_running));
    }

    private void setAiRunning(boolean running) {
        aiRunning = running;
        updateBusyUi();
        if (running) showStatus(getString(R.string.ai_running));
    }

    private void updateBusyUi() {
        boolean busy = ocrRunning || aiRunning;
        progressOcr.setVisibility(busy ? View.VISIBLE : View.GONE);
        toolbar.getMenu().findItem(R.id.action_ocr_again).setEnabled(!busy);
        btnAiFix.setEnabled(!busy);
        btnAiSummarize.setEnabled(!busy);
    }

    private void showStatus(String message) {
        tvOcrStatus.setVisibility(View.VISIBLE);
        tvOcrStatus.setText(message);
    }

    // ---------------------------------------------------------------- AI & TTS & Flashcard

    private void runAiFixVietnamese() {
        if (aiRunning || ocrRunning) return;
        String raw = textOf(edtContent).trim();
        if (raw.isEmpty()) {
            Toast.makeText(this, R.string.ai_no_content, Toast.LENGTH_SHORT).show();
            return;
        }
        setAiRunning(true);
        executor.execute(() -> {
            try {
                String fixed = GeminiHelper.fixVietnameseAndSpelling(this, raw);
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    setAiRunning(false);
                    edtContent.setText(fixed);
                    if (textOf(edtTitle).trim().isEmpty()) {
                        edtTitle.setText(suggestTitle(fixed));
                    }
                    showStatus(getString(R.string.ai_fix_done));
                    Toast.makeText(this, R.string.ai_fix_done, Toast.LENGTH_SHORT).show();
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    setAiRunning(false);
                    String msg = getString(R.string.ai_fix_failed, e.getLocalizedMessage());
                    showStatus(msg);
                    Toast.makeText(this, msg, Toast.LENGTH_LONG).show();
                });
            }
        });
    }

    private void runAiSummarizeAndFlashcards() {
        if (aiRunning || ocrRunning) return;
        String content = textOf(edtContent).trim();
        if (content.isEmpty()) {
            Toast.makeText(this, R.string.ai_no_content, Toast.LENGTH_SHORT).show();
            return;
        }
        String title = resolveTitle(textOf(edtTitle).trim(), content);
        setAiRunning(true);
        executor.execute(() -> {
            GeminiHelper.StudyResult result = GeminiHelper.summarizeAndExtractFlashcards(this, title, content);
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                setAiRunning(false);
                if (!ensureNoteSaved()) return;

                note.setSummary(result.summary);
                note.setUpdatedAt(System.currentTimeMillis());
                db.updateNote(note);

                long now = System.currentTimeMillis();
                for (GeminiHelper.FlashcardDraft draft : result.flashcards) {
                    db.insertFlashcard(new Flashcard(
                            -1, note.getId(), draft.question, draft.answer, 0, 0, 2.5, now, now
                    ));
                }
                renderSummaryAndFlashcardCount();

                String msg = result.usedAi
                        ? getString(R.string.ai_summary_online_done, result.flashcards.size())
                        : getString(R.string.ai_summary_offline_done, result.fallbackReason, result.flashcards.size());
                showStatus(msg);
                Toast.makeText(this, msg, Toast.LENGTH_LONG).show();
            });
        });
    }

    private void showAddFlashcardDialog() {
        LinearLayout container = new LinearLayout(this);
        container.setOrientation(LinearLayout.VERTICAL);
        int pad = (20 * getResources().getDisplayMetrics().density) > 0
                ? (int) (20 * getResources().getDisplayMetrics().density) : 40;
        container.setPadding(pad, pad / 2, pad, 0);

        TextInputEditText edtQ = new TextInputEditText(this);
        edtQ.setHint(R.string.hint_question);
        TextInputEditText edtA = new TextInputEditText(this);
        edtA.setHint(R.string.hint_answer);
        container.addView(edtQ);
        container.addView(edtA);

        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.dialog_add_flashcard_title)
                .setView(container)
                .setNegativeButton(R.string.btn_cancel, null)
                .setPositiveButton(R.string.btn_add, (d, w) -> {
                    String q = textOf(edtQ).trim();
                    String a = textOf(edtA).trim();
                    if (q.isEmpty() || a.isEmpty()) {
                        Toast.makeText(this, R.string.flashcard_invalid, Toast.LENGTH_SHORT).show();
                        return;
                    }
                    if (!ensureNoteSaved()) return;
                    long now = System.currentTimeMillis();
                    db.insertFlashcard(new Flashcard(-1, note.getId(), q, a, 0, 0, 2.5, now, now));
                    renderSummaryAndFlashcardCount();
                    Toast.makeText(this, R.string.flashcard_added, Toast.LENGTH_SHORT).show();
                })
                .show();
    }

    private void renderSummaryAndFlashcardCount() {
        String sum = note.getSummary() == null ? "" : note.getSummary().trim();
        if (sum.isEmpty()) {
            cardSummary.setVisibility(View.GONE);
        } else {
            cardSummary.setVisibility(View.VISIBLE);
            tvSummary.setText(sum);
        }
        int cardCount = isNewNote() ? 0 : db.getFlashcardsByNoteId(note.getId()).size();
        tvFlashcardCount.setText(getString(R.string.flashcard_count_info, cardCount));
    }

    private void initTextToSpeech() {
        tts = new TextToSpeech(this, status -> {
            if (status == TextToSpeech.SUCCESS) {
                int res = tts.setLanguage(new Locale("vi", "VN"));
                if (res == TextToSpeech.LANG_MISSING_DATA || res == TextToSpeech.LANG_NOT_SUPPORTED) {
                    tts.setLanguage(Locale.getDefault());
                }
                tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                    @Override
                    public void onStart(String utteranceId) {
                    }

                    @Override
                    public void onDone(String utteranceId) {
                        runOnUiThread(() -> {
                            ttsSpeaking = false;
                            btnSpeak.setText(R.string.btn_tts_speak);
                        });
                    }

                    @Override
                    public void onError(String utteranceId) {
                        runOnUiThread(() -> {
                            ttsSpeaking = false;
                            btnSpeak.setText(R.string.btn_tts_speak);
                        });
                    }
                });
                ttsReady = true;
            }
        });
    }

    private void toggleSpeak() {
        if (ttsSpeaking) {
            stopSpeaking();
            return;
        }
        String text = textOf(edtContent).trim();
        if (text.isEmpty()) {
            Toast.makeText(this, R.string.ai_no_content, Toast.LENGTH_SHORT).show();
            return;
        }
        if (!ttsReady) {
            Toast.makeText(this, R.string.tts_not_ready, Toast.LENGTH_SHORT).show();
            return;
        }
        ttsSpeaking = true;
        btnSpeak.setText(R.string.btn_tts_stop);
        tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "note_tts");
    }

    private void stopSpeaking() {
        if (tts != null && ttsSpeaking) {
            tts.stop();
        }
        ttsSpeaking = false;
        if (btnSpeak != null) btnSpeak.setText(R.string.btn_tts_speak);
    }

    // ---------------------------------------------------------------- Lưu / xóa

    private boolean ensureNoteSaved() {
        String title = textOf(edtTitle).trim();
        String content = textOf(edtContent).trim();
        if (title.isEmpty() && content.isEmpty() && imagePath == null) {
            Toast.makeText(this, R.string.note_empty, Toast.LENGTH_SHORT).show();
            return false;
        }
        long now = System.currentTimeMillis();
        String resolvedTitle = resolveTitle(title, content);
        Long catId = getSelectedCategoryId();
        note.setTitle(resolvedTitle);
        note.setContent(content);
        note.setImagePath(imagePath);
        note.setCategoryId(catId);
        note.setUpdatedAt(now);
        if (isNewNote()) {
            note.setCreatedAt(now);
            db.insertNote(note);
            refreshMenuState();
            toolbar.setTitle(R.string.title_edit_note);
        } else {
            db.updateNote(note);
        }
        originalTitle = resolvedTitle;
        originalContent = content;
        originalCategoryId = catId;
        return true;
    }

    private void saveNote() {
        if (!ensureNoteSaved()) return;
        Toast.makeText(this, R.string.note_saved, Toast.LENGTH_SHORT).show();
        setResult(RESULT_OK);
        finish();
    }

    private void confirmDelete() {
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.dialog_delete_title)
                .setMessage(getString(R.string.dialog_delete_message, note.getTitle()))
                .setNegativeButton(R.string.btn_cancel, null)
                .setPositiveButton(R.string.btn_delete, (d, w) -> {
                    db.deleteNote(note.getId());
                    ImageUtils.deleteImage(imagePath);
                    Toast.makeText(this, R.string.note_deleted, Toast.LENGTH_SHORT).show();
                    finish();
                })
                .show();
    }

    private boolean hasUnsavedChanges() {
        Long currentCat = getSelectedCategoryId();
        boolean catChanged = (originalCategoryId == null ? currentCat != null : !originalCategoryId.equals(currentCat));
        return isNewNote()
                || catChanged
                || !textOf(edtTitle).trim().equals(originalTitle.trim())
                || !textOf(edtContent).trim().equals(originalContent.trim());
    }

    private void handleBack() {
        if (!hasUnsavedChanges()) {
            finish();
            return;
        }
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.dialog_unsaved_title)
                .setMessage(R.string.dialog_unsaved_message)
                .setPositiveButton(R.string.btn_save, (d, w) -> saveNote())
                .setNegativeButton(R.string.btn_discard, (d, w) -> {
                    // Ghi chú mới bị bỏ thì xóa luôn ảnh đã chụp/chọn để không chiếm bộ nhớ
                    if (isNewNote()) ImageUtils.deleteImage(imagePath);
                    finish();
                })
                .setNeutralButton(R.string.btn_cancel, null)
                .show();
    }

    // ---------------------------------------------------------------- Tiện ích

    private void copyContent() {
        String content = textOf(edtContent);
        if (content.trim().isEmpty()) {
            Toast.makeText(this, R.string.nothing_to_copy, Toast.LENGTH_SHORT).show();
            return;
        }
        ClipboardManager clipboard = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
        clipboard.setPrimaryClip(ClipData.newPlainText(getString(R.string.app_name), content));
        // Android 13+ đã tự hiện thông báo khi sao chép
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            Toast.makeText(this, R.string.copied, Toast.LENGTH_SHORT).show();
        }
    }

    /** Ghi chú với nội dung đang hiển thị (kể cả chưa lưu) để xuất tệp / chia sẻ. */
    private Note buildSnapshot() {
        long now = System.currentTimeMillis();
        String content = textOf(edtContent).trim();
        Note snapshot = new Note();
        snapshot.setId(note.getId());
        snapshot.setTitle(resolveTitle(textOf(edtTitle).trim(), content));
        snapshot.setContent(content);
        snapshot.setImagePath(imagePath);
        snapshot.setCategoryId(getSelectedCategoryId());
        snapshot.setPinned(note.isPinned());
        snapshot.setSummary(note.getSummary());
        snapshot.setCreatedAt(note.getCreatedAt() > 0 ? note.getCreatedAt() : now);
        snapshot.setUpdatedAt(note.getUpdatedAt() > 0 ? note.getUpdatedAt() : now);
        return snapshot;
    }

    /** Tiêu đề trống thì lấy dòng đầu của nội dung, nếu vẫn trống thì dùng ngày giờ. */
    private String resolveTitle(String title, String content) {
        if (!title.isEmpty()) return title;
        String suggested = suggestTitle(content);
        if (!suggested.isEmpty()) return suggested;
        return getString(R.string.default_title, DateTimeUtils.format(System.currentTimeMillis()));
    }

    private static String suggestTitle(String text) {
        for (String line : text.split("\\r?\\n")) {
            String trimmed = line.trim();
            if (!trimmed.isEmpty()) {
                return trimmed.length() > MAX_TITLE_LENGTH
                        ? trimmed.substring(0, MAX_TITLE_LENGTH).trim() + "…"
                        : trimmed;
            }
        }
        return "";
    }

    private void updateStats() {
        String content = textOf(edtContent);
        String trimmed = content.trim();
        int words = trimmed.isEmpty() ? 0 : trimmed.split("\\s+").length;
        tvStats.setText(getString(R.string.stats_format, content.length(), words));
    }

    private static String textOf(TextInputEditText editText) {
        return editText.getText() == null ? "" : editText.getText().toString();
    }
}
