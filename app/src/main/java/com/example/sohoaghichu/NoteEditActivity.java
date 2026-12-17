package com.example.sohoaghichu;

import android.Manifest;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.Paint;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.ColorRes;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.content.FileProvider;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.bumptech.glide.Glide;
import com.example.sohoaghichu.ai.AiPrefs;
import com.example.sohoaghichu.ai.ContentClassifier;
import com.example.sohoaghichu.ai.GeminiHelper;
import com.example.sohoaghichu.ai.NoteType;
import com.example.sohoaghichu.ai.PlannedReminder;
import com.example.sohoaghichu.ai.ReminderPlanner;
import com.example.sohoaghichu.ai.TaskItem;
import com.example.sohoaghichu.ai.VocabItem;
import com.example.sohoaghichu.data.Category;
import com.example.sohoaghichu.data.Note;
import com.example.sohoaghichu.data.NoteDbHelper;
import com.example.sohoaghichu.ocr.OcrHelper;
import com.example.sohoaghichu.reminder.ReminderScheduler;
import com.example.sohoaghichu.util.DateTimeUtils;
import com.example.sohoaghichu.util.ExportUtils;
import com.example.sohoaghichu.util.ImageUtils;
import com.example.sohoaghichu.util.OcrLine;
import com.example.sohoaghichu.util.SplitText;
import com.example.sohoaghichu.util.TextNormalizer;
import com.example.sohoaghichu.util.TitleSplitter;
import com.google.android.material.appbar.AppBarLayout;
import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.checkbox.MaterialCheckBox;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.progressindicator.LinearProgressIndicator;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Tạo ghi chú mới từ ảnh (tự chạy OCR) hoặc xem/sửa ghi chú đã lưu.
 * Sau khi quét chữ, dòng tiêu đề của ảnh được tách riêng khỏi nội dung; nếu có Gemini thì AI tự
 * sửa lỗi chính tả cả tiêu đề lẫn nội dung. App nhận diện loại nội dung (từ vựng tiếng Anh,
 * công việc, lịch sinh hoạt, học tập, ghi chú chung) và xử lý theo loại: danh sách từ vựng,
 * ghi nhớ việc cần làm, lịch nhắc hằng ngày, tóm tắt + mốc thời gian; các mốc được đặt thông báo.
 * Ngoài ra: đọc to (TTS), danh mục, xuất TXT/PDF, chia sẻ và xóa.
 */
public class NoteEditActivity extends AppCompatActivity {

    public static final String EXTRA_NOTE_ID = "extra_note_id";
    public static final String EXTRA_IMAGE_PATH = "extra_image_path";
    private static final String STATE_OCR_DONE = "state_ocr_done";
    private static final String STATE_NOTE_ID = "state_note_id";
    private static final String STATE_TYPE = "state_type";
    private static final String STATE_TYPE_LOCKED = "state_type_locked";
    private static final String STATE_AUTO_TITLE = "state_auto_title";
    private static final String STATE_TITLE_FIXED = "state_title_fixed";
    private static final String TTS_LAST_CHUNK = "note_tts_last";
    private static final String TTS_WORD = "note_tts_word";

    private MaterialToolbar toolbar;
    private LinearProgressIndicator progressOcr;
    private MaterialCardView cardImage, cardSummary, cardMemo, cardVocab;
    private ImageView ivImage, ivMemoIcon;
    private TextView tvOcrStatus, tvStats, tvMeta, tvSummary, tvTypeHint, tvMemoTitle, tvMemoProgress, tvVocabCount;
    private LinearLayout layoutTasks, layoutVocab;
    private ChipGroup chipGroupType;
    private EditText edtTitle, edtContent;
    private Spinner spCategory;
    private MaterialButton btnAiFix, btnAiSummarize, btnSpeak;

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

    /** Tiêu đề do app tự điền (từ ảnh hoặc AI); người dùng sửa tiêu đề thì app không ghi đè nữa. */
    private String autoTitle = "";
    /** true khi tiêu đề là dòng tiêu đề thật của ảnh hoặc đã được AI sửa: không thay bằng tiêu đề tóm tắt. */
    private boolean titleFixed;

    /** Việc cần làm / mốc giờ / mốc ngày của ghi chú; memoType là loại lúc tạo ra danh sách này. */
    private final List<TaskItem> tasks = new ArrayList<>();
    /** Danh sách từ vựng của ghi chú tiếng Anh. */
    private final List<VocabItem> vocab = new ArrayList<>();
    private NoteType memoType = NoteType.GENERAL;
    private String originalType = NoteType.GENERAL.name();
    /** true khi người dùng đã tự chọn loại (hoặc đã xử lý) thì không tự nhận diện đè lên nữa. */
    private boolean typeLocked;
    private boolean updatingTypeChips;
    /** Danh mục do app tự chọn theo loại; người dùng chọn danh mục khác thì không đổi theo nữa. */
    private Long autoCategoryId;

    private final ActivityResultLauncher<String> notificationPermissionLauncher =
            registerForActivityResult(new ActivityResultContracts.RequestPermission(), granted -> {
                if (granted) {
                    checkExactAlarmPermission();
                } else {
                    Toast.makeText(this, R.string.notification_permission_denied, Toast.LENGTH_LONG).show();
                }
            });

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
        cardMemo = findViewById(R.id.cardMemo);
        cardVocab = findViewById(R.id.cardVocab);
        ivMemoIcon = findViewById(R.id.ivMemoIcon);
        tvTypeHint = findViewById(R.id.tvTypeHint);
        tvMemoTitle = findViewById(R.id.tvMemoTitle);
        tvMemoProgress = findViewById(R.id.tvMemoProgress);
        tvVocabCount = findViewById(R.id.tvVocabCount);
        layoutTasks = findViewById(R.id.layoutTasks);
        layoutVocab = findViewById(R.id.layoutVocab);
        chipGroupType = findViewById(R.id.chipGroupType);
        ivImage = findViewById(R.id.ivImage);
        tvOcrStatus = findViewById(R.id.tvOcrStatus);
        tvStats = findViewById(R.id.tvStats);
        tvMeta = findViewById(R.id.tvMeta);
        tvSummary = findViewById(R.id.tvSummary);
        edtTitle = findViewById(R.id.edtTitle);
        edtContent = findViewById(R.id.edtContent);
        spCategory = findViewById(R.id.spCategory);
        btnAiFix = findViewById(R.id.btnAiFix);
        btnAiSummarize = findViewById(R.id.btnAiSummarize);
        btnSpeak = findViewById(R.id.btnSpeak);
        AppBarLayout appBar = findViewById(R.id.appBar);

        db = NoteDbHelper.getInstance(this);
        ocrHelper = new OcrHelper();
        initTextToSpeech();

        long noteId = getIntent().getLongExtra(EXTRA_NOTE_ID, -1);
        // Ghi chú mới đã lưu trước khi xoay màn hình thì mở lại đúng ghi chú đó, tránh tạo bản trùng
        if (noteId == -1 && savedInstanceState != null) {
            noteId = savedInstanceState.getLong(STATE_NOTE_ID, -1);
        }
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
            originalType = note.getNoteType();
            memoType = NoteType.fromKey(note.getNoteType());
            if (memoType == NoteType.VOCAB) {
                vocab.addAll(ContentClassifier.decodeVocab(note.getMemo()));
            } else {
                tasks.addAll(ContentClassifier.decodeTasks(note.getMemo()));
            }
            edtTitle.setText(originalTitle);
            edtContent.setText(originalContent);
            titleFixed = true;
            ocrDone = true;
        } else {
            note = new Note();
            imagePath = getIntent().getStringExtra(EXTRA_IMAGE_PATH);
            ocrDone = savedInstanceState != null && savedInstanceState.getBoolean(STATE_OCR_DONE);
        }
        if (savedInstanceState != null) {
            autoTitle = savedInstanceState.getString(STATE_AUTO_TITLE, "");
            titleFixed = savedInstanceState.getBoolean(STATE_TITLE_FIXED, titleFixed);
        }

        NoteType initialType = NoteType.fromKey(note.getNoteType());
        typeLocked = !isNewNote() && initialType != NoteType.GENERAL;
        if (savedInstanceState != null && savedInstanceState.containsKey(STATE_TYPE)) {
            initialType = NoteType.fromKey(savedInstanceState.getString(STATE_TYPE));
            typeLocked = savedInstanceState.getBoolean(STATE_TYPE_LOCKED);
        }

        setupCategorySpinner();
        setupTypeChips(initialType);
        setupToolbar();
        showImage();
        updateMeta();

        btnAiFix.setOnClickListener(v -> runAiFix(false));
        btnAiSummarize.setOnClickListener(v -> runSmartProcessing());
        btnSpeak.setOnClickListener(v -> toggleSpeak());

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
        outState.putLong(STATE_NOTE_ID, note.getId());
        outState.putString(STATE_TYPE, getSelectedType().name());
        outState.putBoolean(STATE_TYPE_LOCKED, typeLocked);
        outState.putString(STATE_AUTO_TITLE, autoTitle);
        outState.putBoolean(STATE_TITLE_FIXED, titleFixed);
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

    // ---------------------------------------------------------------- Loại nội dung

    private void setupTypeChips(NoteType initial) {
        selectTypeChip(initial);
        chipGroupType.setOnCheckedStateChangeListener((group, checkedIds) -> {
            if (!updatingTypeChips) {
                typeLocked = true;
                applyTypeCategory(getSelectedType());
            }
            onTypeChanged();
        });
        onTypeChanged();
    }

    private void selectTypeChip(NoteType type) {
        updatingTypeChips = true;
        chipGroupType.check(chipIdFor(type));
        updatingTypeChips = false;
    }

    private NoteType getSelectedType() {
        int id = chipGroupType.getCheckedChipId();
        if (id == R.id.chipTypeVocab) return NoteType.VOCAB;
        if (id == R.id.chipTypeWork) return NoteType.WORK;
        if (id == R.id.chipTypeRoutine) return NoteType.ROUTINE;
        if (id == R.id.chipTypeStudy) return NoteType.STUDY;
        return NoteType.GENERAL;
    }

    private void onTypeChanged() {
        NoteType type = getSelectedType();
        btnAiSummarize.setText(actionLabelRes(type));
        btnAiSummarize.setIconResource(typeIconRes(type));
        tvTypeHint.setText(hintRes(type));
        renderResults();
    }

    /** Tự chọn danh mục theo loại nếu người dùng chưa tự chọn danh mục. */
    private void applyTypeCategory(NoteType type) {
        Long current = getSelectedCategoryId();
        if (current != null && !current.equals(autoCategoryId)) return;
        String name = categoryNameFor(type);
        for (int i = 1; i < categories.size(); i++) {
            if (categories.get(i).getName().equals(name)) {
                spCategory.setSelection(i);
                autoCategoryId = categories.get(i).getId();
                return;
            }
        }
    }

    private static int chipIdFor(NoteType type) {
        switch (type) {
            case VOCAB: return R.id.chipTypeVocab;
            case WORK: return R.id.chipTypeWork;
            case ROUTINE: return R.id.chipTypeRoutine;
            case STUDY: return R.id.chipTypeStudy;
            default: return R.id.chipTypeGeneral;
        }
    }

    private static int typeLabelRes(NoteType type) {
        switch (type) {
            case VOCAB: return R.string.type_vocab;
            case WORK: return R.string.type_work;
            case ROUTINE: return R.string.type_routine;
            case STUDY: return R.string.type_study;
            default: return R.string.type_general;
        }
    }

    private static int actionLabelRes(NoteType type) {
        switch (type) {
            case VOCAB: return R.string.btn_make_vocab;
            case WORK: return R.string.btn_make_memo;
            case ROUTINE: return R.string.btn_make_routine;
            case STUDY: return R.string.btn_make_study;
            default: return R.string.btn_make_summary;
        }
    }

    private static int typeIconRes(NoteType type) {
        switch (type) {
            case VOCAB: return R.drawable.ic_translate;
            case WORK: return R.drawable.ic_checklist;
            case ROUTINE: return R.drawable.ic_schedule;
            case STUDY: return R.drawable.ic_event;
            default: return R.drawable.ic_subject;
        }
    }

    private static int hintRes(NoteType type) {
        switch (type) {
            case VOCAB: return R.string.type_hint_vocab;
            case WORK: return R.string.type_hint_work;
            case ROUTINE: return R.string.type_hint_routine;
            case STUDY: return R.string.type_hint_study;
            default: return R.string.type_hint_general;
        }
    }

    private static int memoTitleRes(NoteType type) {
        switch (type) {
            case ROUTINE: return R.string.memo_title_routine;
            case STUDY: return R.string.memo_title_study;
            default: return R.string.memo_title_work;
        }
    }

    /** Màu nền / màu chữ của khung ghi nhớ theo loại (cùng màu với nhãn loại ở danh sách). */
    @ColorRes
    private static int memoBgRes(NoteType type) {
        switch (type) {
            case ROUTINE: return R.color.feature_green_bg;
            case STUDY: return R.color.feature_blue_bg;
            default: return R.color.feature_orange_bg;
        }
    }

    @ColorRes
    private static int memoFgRes(NoteType type) {
        switch (type) {
            case ROUTINE: return R.color.feature_green_fg;
            case STUDY: return R.color.feature_blue_fg;
            default: return R.color.feature_orange_fg;
        }
    }

    private static String categoryNameFor(NoteType type) {
        switch (type) {
            case VOCAB: return NoteDbHelper.CATEGORY_ENGLISH;
            case WORK: return NoteDbHelper.CATEGORY_WORK;
            case ROUTINE: return NoteDbHelper.CATEGORY_ROUTINE;
            case STUDY: return NoteDbHelper.CATEGORY_STUDY;
            default: return NoteDbHelper.CATEGORY_GENERAL;
        }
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
        menu.findItem(R.id.action_test_reminder).setVisible(!isNewNote() && !tasks.isEmpty());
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
        } else if (id == R.id.action_test_reminder) {
            sendTestReminder();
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

    private void updateMeta() {
        if (isNewNote()) {
            tvMeta.setText(R.string.meta_new_note);
        } else {
            tvMeta.setText(getString(R.string.meta_updated, DateTimeUtils.format(note.getUpdatedAt())));
        }
    }

    // ---------------------------------------------------------------- Tiêu đề

    /** App chỉ tự đổi tiêu đề khi tiêu đề đang trống hoặc vẫn là tiêu đề app đã tự điền. */
    private boolean canAutoTitle() {
        String current = textOf(edtTitle).trim();
        return current.isEmpty() || current.equals(autoTitle);
    }

    private void setAutoTitle(String title, boolean fixed) {
        autoTitle = title.trim();
        titleFixed = fixed;
        edtTitle.setText(autoTitle);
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
            public void onSuccess(@NonNull String text, @NonNull List<OcrLine> lines) {
                if (isFinishing() || isDestroyed()) return;
                setOcrRunning(false);
                ocrDone = true;
                if (text.isEmpty()) {
                    showStatus(getString(R.string.ocr_empty));
                    return;
                }
                String current = textOf(edtContent).trim();
                if (append && !current.isEmpty()) {
                    edtContent.setText(current + "\n\n" + text);
                } else {
                    // Dòng tiêu đề của ảnh làm tiêu đề, phần còn lại làm nội dung (không lặp tiêu đề)
                    SplitText split = TitleSplitter.split(lines);
                    if (canAutoTitle()) setAutoTitle(split.getTitle(), split.getFromHeading());
                    edtContent.setText(TitleSplitter.stripLeadingTitle(split.getContent(), textOf(edtTitle)));
                }
                String status = getString(R.string.ocr_done, lines.size());
                if (!typeLocked) {
                    NoteType detected = ContentClassifier.classify(textOf(edtContent));
                    selectTypeChip(detected);
                    applyTypeCategory(detected);
                    status = getString(R.string.ocr_done_detected, lines.size(), getString(typeLabelRes(detected)));
                }
                showStatus(status);
                // Có Gemini thì sửa lỗi chính tả ngay, cả tiêu đề lẫn nội dung
                if (AiPrefs.hasApiKey(NoteEditActivity.this)) runAiFix(true);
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

    // ---------------------------------------------------------------- AI

    /** Sửa lỗi chính tả cho tiêu đề và nội dung; auto = true khi tự chạy ngay sau khi quét ảnh. */
    private void runAiFix(boolean auto) {
        if (aiRunning || ocrRunning) return;
        String title = textOf(edtTitle).trim();
        String content = textOf(edtContent).trim();
        if (content.isEmpty() && title.isEmpty()) {
            Toast.makeText(this, R.string.ai_no_content, Toast.LENGTH_SHORT).show();
            return;
        }
        setAiRunning(true);
        showStatus(getString(R.string.ai_fix_running));
        executor.execute(() -> {
            try {
                GeminiHelper.CleanText fixed = GeminiHelper.fixSpelling(this, title, content);
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    setAiRunning(false);
                    // Người dùng đã tự gõ tiêu đề khác trong lúc chờ thì giữ tiêu đề của họ
                    boolean titleUntouched = textOf(edtTitle).trim().equals(title);
                    if (!fixed.title.isEmpty() && titleUntouched && (!auto || canAutoTitle())) {
                        setAutoTitle(fixed.title, true);
                    }
                    edtContent.setText(TitleSplitter.stripLeadingTitle(fixed.content, textOf(edtTitle)));
                    if (!typeLocked) {
                        NoteType detected = ContentClassifier.classify(fixed.content);
                        selectTypeChip(detected);
                        applyTypeCategory(detected);
                    }
                    showStatus(getString(R.string.ai_fix_done));
                    if (!auto) Toast.makeText(this, R.string.ai_fix_done, Toast.LENGTH_SHORT).show();
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    setAiRunning(false);
                    String msg = getString(R.string.ai_fix_failed, e.getLocalizedMessage());
                    showStatus(msg);
                    if (!auto) Toast.makeText(this, msg, Toast.LENGTH_LONG).show();
                });
            }
        });
    }

    /** Xử lý theo loại nội dung: từ vựng, ghi nhớ công việc, lịch nhắc, tóm tắt + mốc thời gian. */
    private void runSmartProcessing() {
        if (aiRunning || ocrRunning) return;
        String content = textOf(edtContent).trim();
        if (content.isEmpty()) {
            Toast.makeText(this, R.string.ai_no_content, Toast.LENGTH_SHORT).show();
            return;
        }
        String title = resolveTitle(textOf(edtTitle).trim(), content);
        // Chưa chọn loại thì để AI (hoặc bộ phân loại offline) tự nhận diện
        NoteType forcedType = typeLocked ? getSelectedType() : null;
        setAiRunning(true);
        executor.execute(() -> {
            GeminiHelper.SmartResult result = GeminiHelper.analyzeNote(this, title, content, forcedType);
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                setAiRunning(false);
                applySmartResult(result);
            });
        });
    }

    private void applySmartResult(GeminiHelper.SmartResult result) {
        selectTypeChip(result.type);
        typeLocked = true;
        applyTypeCategory(result.type);
        if (result.type == NoteType.VOCAB) {
            tasks.clear();
            vocab.clear();
            vocab.addAll(result.vocab);
        } else if (result.type == NoteType.GENERAL) {
            tasks.clear();
            vocab.clear();
        } else {
            vocab.clear();
            replaceTasks(result.tasks, result.type);
        }
        memoType = result.type;
        if (result.type == NoteType.WORK) note.setPinned(true);
        // Ảnh không có dòng tiêu đề: thay tiêu đề tạm (dòng đầu) bằng tiêu đề AI đặt
        if (!result.title.isEmpty() && !titleFixed && canAutoTitle()) {
            setAutoTitle(result.title, true);
        }
        note.setSummary(result.summary);
        if (!ensureNoteSaved()) return;

        List<PlannedReminder> planned = ReminderScheduler.scheduleNote(this, note);
        refreshMenuState();
        renderResults();
        updateMeta();

        String msg = buildResultMessage(result);
        String full = planned.isEmpty() ? msg
                : msg + "\n" + getString(R.string.reminder_scheduled, planned.size(),
                formatDateTime(planned.get(0).getTriggerAt()));
        showStatus(full);
        Toast.makeText(this, msg, Toast.LENGTH_LONG).show();
        if (!planned.isEmpty()) ensureReminderPermissions();
    }

    /** Thay danh sách mục bằng kết quả mới; việc đã tick xong trước đó vẫn giữ trạng thái xong. */
    private void replaceTasks(List<TaskItem> newTasks, NoteType type) {
        Set<String> doneKeys = new HashSet<>();
        if (memoType == NoteType.WORK) {
            for (TaskItem t : tasks) {
                if (t.isDone()) doneKeys.add(TextNormalizer.normalize(t.getText()));
            }
        }
        tasks.clear();
        for (TaskItem t : newTasks) {
            if (type == NoteType.WORK && doneKeys.contains(TextNormalizer.normalize(t.getText()))) t.setDone(true);
            tasks.add(t);
        }
    }

    private String buildResultMessage(GeminiHelper.SmartResult r) {
        String body;
        switch (r.type) {
            case VOCAB:
                if (!vocab.isEmpty()) {
                    body = getString(R.string.result_vocab, vocab.size());
                } else {
                    body = getString(r.usedAi ? R.string.result_vocab_none : R.string.result_vocab_offline_hint);
                }
                break;
            case WORK:
                body = getString(R.string.result_work, tasks.size());
                break;
            case ROUTINE:
                body = getString(R.string.result_routine, tasks.size());
                break;
            case STUDY:
                body = getString(R.string.result_study, tasks.size());
                break;
            default:
                body = getString(R.string.result_general);
        }
        return r.usedAi ? getString(R.string.result_ai_prefix, body)
                : getString(R.string.result_offline_prefix, r.fallbackReason, body);
    }

    // ---------------------------------------------------------------- Kết quả: tóm tắt, ghi nhớ, từ vựng

    private void renderResults() {
        String sum = note.getSummary() == null ? "" : note.getSummary().trim();
        if (sum.isEmpty()) {
            cardSummary.setVisibility(View.GONE);
        } else {
            cardSummary.setVisibility(View.VISIBLE);
            tvSummary.setText(sum);
        }
        renderTasks();
        renderVocab();
    }

    private void renderTasks() {
        layoutTasks.removeAllViews();
        if (tasks.isEmpty() || memoType == NoteType.VOCAB) {
            cardMemo.setVisibility(View.GONE);
            return;
        }
        cardMemo.setVisibility(View.VISIBLE);
        int fg = ContextCompat.getColor(this, memoFgRes(memoType));
        cardMemo.setCardBackgroundColor(ContextCompat.getColor(this, memoBgRes(memoType)));
        ivMemoIcon.setImageResource(typeIconRes(memoType));
        ivMemoIcon.setImageTintList(ColorStateList.valueOf(fg));
        tvMemoTitle.setText(memoTitleRes(memoType));
        tvMemoTitle.setTextColor(fg);
        tvMemoProgress.setTextColor(fg);
        long now = System.currentTimeMillis();
        LayoutInflater inflater = getLayoutInflater();
        for (TaskItem task : tasks) {
            View row = inflater.inflate(R.layout.item_memo_task, layoutTasks, false);
            MaterialCheckBox cb = row.findViewById(R.id.cbTask);
            TextView tvTime = row.findViewById(R.id.tvTaskTime);
            TextView tvText = row.findViewById(R.id.tvTaskText);
            TextView tvDue = row.findViewById(R.id.tvTaskDue);
            tvDue.setTextColor(fg);
            if (memoType == NoteType.WORK) {
                cb.setText(task.getText());
                cb.setChecked(task.isDone());
                cb.setButtonTintList(ColorStateList.valueOf(fg));
                styleTask(cb, task.isDone());
                cb.setOnCheckedChangeListener((button, checked) -> onTaskChecked(task, cb, checked));
                String due = describeDue(task, now);
                tvDue.setVisibility(due.isEmpty() ? View.GONE : View.VISIBLE);
                tvDue.setText(due);
            } else {
                // Lịch sinh hoạt và mốc thời gian: nhãn giờ / ngày ở bên trái, nội dung bên phải
                cb.setVisibility(View.GONE);
                tvText.setVisibility(View.VISIBLE);
                tvText.setText(task.getText());
                tvTime.setVisibility(View.VISIBLE);
                tvTime.setTextColor(fg);
                tvTime.setText(timeLabel(task));
                ((LinearLayout.LayoutParams) tvDue.getLayoutParams()).setMarginStart(0);
                String due = memoType == NoteType.STUDY ? describeDue(task, now) : "";
                tvDue.setVisibility(due.isEmpty() ? View.GONE : View.VISIBLE);
                tvDue.setText(due);
            }
            layoutTasks.addView(row);
        }
        updateMemoHeader();
    }

    private static String timeLabel(TaskItem task) {
        String due = task.getDue().trim();
        int minutes = ContentClassifier.parseClockMinutes(due);
        return minutes >= 0 ? ContentClassifier.formatMinutes(minutes) : due;
    }

    private void renderVocab() {
        layoutVocab.removeAllViews();
        if (vocab.isEmpty()) {
            cardVocab.setVisibility(View.GONE);
            return;
        }
        cardVocab.setVisibility(View.VISIBLE);
        tvVocabCount.setText(getString(R.string.vocab_count, vocab.size()));
        LayoutInflater inflater = getLayoutInflater();
        for (int i = 0; i < vocab.size(); i++) {
            VocabItem item = vocab.get(i);
            View row = inflater.inflate(R.layout.item_vocab, layoutVocab, false);
            row.findViewById(R.id.dividerVocab).setVisibility(i == 0 ? View.GONE : View.VISIBLE);
            ((TextView) row.findViewById(R.id.tvWord)).setText(item.getWord());
            setOptionalText(row.findViewById(R.id.tvPos), item.posText());
            setOptionalText(row.findViewById(R.id.tvIpa), item.ipaText());
            setOptionalText(row.findViewById(R.id.tvMeaning), item.getMeaning());
            String example = item.getExample().trim();
            setOptionalText(row.findViewById(R.id.tvExample), example.isEmpty() ? "" : "“" + example + "”");
            row.findViewById(R.id.btnSpeakWord).setOnClickListener(v -> speakWord(item.getWord()));
            layoutVocab.addView(row);
        }
    }

    private static void setOptionalText(TextView view, String text) {
        view.setVisibility(text == null || text.isEmpty() ? View.GONE : View.VISIBLE);
        view.setText(text);
    }

    private void onTaskChecked(TaskItem task, MaterialCheckBox cb, boolean checked) {
        task.setDone(checked);
        styleTask(cb, checked);
        note.setMemo(ContentClassifier.encodeTasks(tasks));
        if (!isNewNote()) {
            db.updateMemo(note.getId(), note.getMemo());
            // Việc đã xong thì hủy thông báo, bỏ tick thì đặt lại
            ReminderScheduler.scheduleNote(this, note);
        }
        updateMemoHeader();
    }

    private static void styleTask(MaterialCheckBox cb, boolean done) {
        int flags = cb.getPaintFlags();
        cb.setPaintFlags(done ? flags | Paint.STRIKE_THRU_TEXT_FLAG : flags & ~Paint.STRIKE_THRU_TEXT_FLAG);
        cb.setAlpha(done ? 0.6f : 1f);
    }

    private void updateMemoHeader() {
        if (memoType == NoteType.WORK) {
            int done = tasks.size() - ContentClassifier.countPending(tasks);
            tvMemoProgress.setText(getString(R.string.memo_progress, done, tasks.size()));
        } else if (memoType == NoteType.ROUTINE) {
            tvMemoProgress.setText(getString(R.string.memo_count_routine, tasks.size()));
        } else {
            tvMemoProgress.setText(getString(R.string.memo_count_study, tasks.size()));
        }
    }

    /** Dòng mô tả hạn/giờ nhắc của một mục, ví dụ "Hạn: 17:00 25/12 · nhắc lúc 17:00 24/12". */
    private String describeDue(TaskItem task, long now) {
        String due = task.getDue().trim();
        if (due.isEmpty()) return "";
        if (memoType == NoteType.STUDY) {
            int[] date = ContentClassifier.findDate(due);
            if (date == null) return "";
            return getString(R.string.memo_study_remind, String.format(Locale.ROOT, "%02d/%02d", date[0], date[1]));
        }
        if (task.isDone()) return getString(R.string.memo_due, due);
        List<PlannedReminder> next = ReminderPlanner.plan("", memoType, Collections.singletonList(task), now);
        return next.isEmpty() ? getString(R.string.memo_due, due)
                : getString(R.string.memo_due_remind, due, formatDateTime(next.get(0).getTriggerAt()));
    }

    private static String formatDateTime(long millis) {
        return new SimpleDateFormat("HH:mm dd/MM/yyyy", Locale.getDefault()).format(new Date(millis));
    }

    // ---------------------------------------------------------------- Thông báo

    /** Android 13+ phải xin quyền thông báo; Android 12+ cần quyền báo thức chính xác để nhắc đúng giờ. */
    private void ensureReminderPermissions() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                && ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS);
            return;
        }
        if (!ReminderScheduler.canPostNotifications(this)) {
            Toast.makeText(this, R.string.notification_permission_denied, Toast.LENGTH_LONG).show();
            return;
        }
        checkExactAlarmPermission();
    }

    private void checkExactAlarmPermission() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || ReminderScheduler.canScheduleExact(this)) return;
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.reminder_exact_title)
                .setMessage(R.string.reminder_exact_message)
                .setNegativeButton(R.string.btn_later, null)
                .setPositiveButton(R.string.btn_open_settings, (d, w) -> {
                    try {
                        startActivity(new Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                                Uri.parse("package:" + getPackageName())));
                    } catch (ActivityNotFoundException ignored) {
                    }
                })
                .show();
    }

    private void sendTestReminder() {
        if (!ReminderScheduler.canPostNotifications(this)) {
            ensureReminderPermissions();
            return;
        }
        boolean sent = ReminderScheduler.showPreview(this, note);
        Toast.makeText(this, sent ? R.string.test_reminder_sent : R.string.reminder_none, Toast.LENGTH_SHORT).show();
    }

    // ---------------------------------------------------------------- Đọc to (TTS)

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
                        if (!TTS_LAST_CHUNK.equals(utteranceId)) return;
                        runOnUiThread(() -> setSpeakingUi(false));
                    }

                    @Override
                    public void onError(String utteranceId) {
                        runOnUiThread(() -> setSpeakingUi(false));
                    }
                });
                ttsReady = true;
            }
        });
    }

    private void setSpeakingUi(boolean speaking) {
        ttsSpeaking = speaking;
        if (btnSpeak == null) return;
        btnSpeak.setIconResource(speaking ? R.drawable.ic_stop : R.drawable.ic_volume_up);
        btnSpeak.setContentDescription(getString(speaking ? R.string.btn_tts_stop : R.string.btn_tts_speak));
    }

    private void toggleSpeak() {
        if (ttsSpeaking) {
            stopSpeaking();
            return;
        }
        String title = textOf(edtTitle).trim();
        String body = textOf(edtContent).trim();
        String text = title.isEmpty() ? body : (body.isEmpty() ? title : title + ".\n" + body);
        if (text.isEmpty()) {
            Toast.makeText(this, R.string.ai_no_content, Toast.LENGTH_SHORT).show();
            return;
        }
        if (!ttsReady) {
            Toast.makeText(this, R.string.tts_not_ready, Toast.LENGTH_SHORT).show();
            return;
        }
        // Ghi chú tiếng Anh đọc bằng giọng tiếng Anh
        setTtsLanguage(getSelectedType() == NoteType.VOCAB ? Locale.US : new Locale("vi", "VN"));
        // TTS giới hạn độ dài mỗi lần đọc (~4000 ký tự) nên chia văn bản dài thành nhiều đoạn
        List<String> chunks = splitForSpeech(text, TextToSpeech.getMaxSpeechInputLength() - 100);
        setSpeakingUi(true);
        for (int i = 0; i < chunks.size(); i++) {
            String id = i == chunks.size() - 1 ? TTS_LAST_CHUNK : "note_tts_" + i;
            tts.speak(chunks.get(i), i == 0 ? TextToSpeech.QUEUE_FLUSH : TextToSpeech.QUEUE_ADD, null, id);
        }
    }

    /** Đọc phát âm một từ tiếng Anh trong danh sách từ vựng. */
    private void speakWord(String word) {
        if (!ttsReady) {
            Toast.makeText(this, R.string.tts_not_ready, Toast.LENGTH_SHORT).show();
            return;
        }
        stopSpeaking();
        setTtsLanguage(Locale.US);
        tts.speak(word, TextToSpeech.QUEUE_FLUSH, null, TTS_WORD);
    }

    private void setTtsLanguage(Locale locale) {
        int res = tts.setLanguage(locale);
        if (res == TextToSpeech.LANG_MISSING_DATA || res == TextToSpeech.LANG_NOT_SUPPORTED) {
            tts.setLanguage(Locale.getDefault());
        }
    }

    private static List<String> splitForSpeech(String text, int maxLength) {
        List<String> chunks = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        for (String sentence : text.split("(?<=[.!?\\n])")) {
            String piece = sentence;
            while (piece.length() > maxLength) {
                if (current.length() > 0) {
                    chunks.add(current.toString());
                    current.setLength(0);
                }
                chunks.add(piece.substring(0, maxLength));
                piece = piece.substring(maxLength);
            }
            if (current.length() + piece.length() > maxLength) {
                chunks.add(current.toString());
                current.setLength(0);
            }
            current.append(piece);
        }
        if (current.toString().trim().length() > 0) chunks.add(current.toString());
        return chunks;
    }

    private void stopSpeaking() {
        if (tts != null && ttsSpeaking) {
            tts.stop();
        }
        setSpeakingUi(false);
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
        NoteType selected = getSelectedType();
        // Đổi sang loại khác thì phần ghi nhớ cũ (của loại trước) không còn đúng nữa
        if (selected != memoType) {
            tasks.clear();
            vocab.clear();
            renderResults();
        }
        memoType = selected;
        note.setNoteType(selected.name());
        note.setMemo(encodeMemo());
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
        originalType = selected.name();
        ReminderScheduler.scheduleNote(this, note);
        return true;
    }

    private String encodeMemo() {
        return memoType == NoteType.VOCAB ? ContentClassifier.encodeVocab(vocab) : ContentClassifier.encodeTasks(tasks);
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
                    ReminderScheduler.cancelNote(this, note.getId());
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
                || !getSelectedType().name().equals(originalType)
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
        snapshot.setNoteType(memoType.name());
        snapshot.setMemo(encodeMemo());
        snapshot.setCreatedAt(note.getCreatedAt() > 0 ? note.getCreatedAt() : now);
        snapshot.setUpdatedAt(note.getUpdatedAt() > 0 ? note.getUpdatedAt() : now);
        return snapshot;
    }

    /** Tiêu đề trống thì lấy dòng đầu của nội dung, nếu vẫn trống thì dùng ngày giờ. */
    private String resolveTitle(String title, String content) {
        if (!title.isEmpty()) return title;
        String suggested = TitleSplitter.guessTitle(content);
        if (!suggested.isEmpty()) return suggested;
        return getString(R.string.default_title, DateTimeUtils.format(System.currentTimeMillis()));
    }

    private void updateStats() {
        String content = textOf(edtContent);
        String trimmed = content.trim();
        int words = trimmed.isEmpty() ? 0 : trimmed.split("\\s+").length;
        tvStats.setText(getString(R.string.stats_format, content.length(), words));
    }

    private static String textOf(EditText editText) {
        return editText.getText() == null ? "" : editText.getText().toString();
    }
}
