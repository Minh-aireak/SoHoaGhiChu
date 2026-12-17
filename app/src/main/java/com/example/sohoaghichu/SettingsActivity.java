package com.example.sohoaghichu;

import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.example.sohoaghichu.ai.AiPrefs;
import com.example.sohoaghichu.ai.GeminiHelper;
import com.example.sohoaghichu.data.NoteDbHelper;
import com.example.sohoaghichu.data.NoteStats;
import com.google.android.material.appbar.AppBarLayout;
import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.textfield.TextInputEditText;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Màn hình Cài đặt AI (nhập Gemini API Key, chọn model) và xem thống kê dữ liệu cục bộ.
 */
public class SettingsActivity extends AppCompatActivity {

    private TextView tvAiStatus, tvLocalStats;
    private TextInputEditText edtApiKey, edtModel;
    private MaterialButton btnTest;
    private NoteDbHelper db;
    private final ExecutorService executor = Executors.newSingleThreadExecutor();

    private static final String API_KEY_URL = "https://aistudio.google.com/apikey";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_settings);

        MaterialToolbar toolbar = findViewById(R.id.toolbar);
        AppBarLayout appBar = findViewById(R.id.appBar);
        tvAiStatus = findViewById(R.id.tvAiStatus);
        tvLocalStats = findViewById(R.id.tvLocalStats);
        edtApiKey = findViewById(R.id.edtApiKey);
        edtModel = findViewById(R.id.edtModel);
        MaterialButton btnSave = findViewById(R.id.btnSaveSettings);
        MaterialButton btnClear = findViewById(R.id.btnClearKey);
        btnTest = findViewById(R.id.btnTestConnection);
        MaterialButton btnGetKey = findViewById(R.id.btnGetApiKey);

        toolbar.setNavigationOnClickListener(v -> finish());
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main), (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.ime());
            v.setPadding(bars.left, 0, bars.right, bars.bottom);
            appBar.setPadding(0, bars.top, 0, 0);
            return insets;
        });

        db = NoteDbHelper.getInstance(this);
        edtApiKey.setText(AiPrefs.getSavedApiKey(this));
        edtModel.setText(AiPrefs.getSavedModel(this));

        btnSave.setOnClickListener(v -> {
            AiPrefs.setApiKey(this, textOf(edtApiKey));
            AiPrefs.setModel(this, textOf(edtModel));
            edtModel.setText(AiPrefs.getSavedModel(this));
            refreshStatus();
            Toast.makeText(this, R.string.settings_saved, Toast.LENGTH_SHORT).show();
        });

        btnTest.setOnClickListener(v -> testConnection());

        btnGetKey.setOnClickListener(v -> {
            try {
                startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(API_KEY_URL)));
            } catch (ActivityNotFoundException e) {
                Toast.makeText(this, R.string.error_no_browser, Toast.LENGTH_SHORT).show();
            }
        });

        btnClear.setOnClickListener(v -> {
            edtApiKey.setText("");
            AiPrefs.setApiKey(this, "");
            refreshStatus();
            Toast.makeText(this, R.string.settings_key_cleared, Toast.LENGTH_SHORT).show();
        });

        refreshStatus();
        refreshStats();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        executor.shutdownNow();
    }

    private static String textOf(TextInputEditText edt) {
        return edt.getText() == null ? "" : edt.getText().toString().trim();
    }

    /** Thử gọi Gemini với khóa và model đang nhập (chưa cần bấm Lưu). */
    private void testConnection() {
        String typedKey = textOf(edtApiKey);
        String key = typedKey.isEmpty() ? AiPrefs.getApiKey(this) : typedKey;
        String model = AiPrefs.normalizeModel(textOf(edtModel));
        btnTest.setEnabled(false);
        tvAiStatus.setText(R.string.settings_testing);
        executor.execute(() -> {
            String message;
            try {
                GeminiHelper.testConnection(key, model);
                message = getString(R.string.settings_test_ok, model);
            } catch (Exception e) {
                String reason = e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName();
                message = getString(R.string.settings_test_failed, reason);
            }
            String result = message;
            runOnUiThread(() -> {
                if (isDestroyed()) return;
                btnTest.setEnabled(true);
                tvAiStatus.setText(result);
            });
        });
    }

    private void refreshStatus() {
        if (AiPrefs.isUsingBuiltInKey(this)) {
            tvAiStatus.setText(R.string.settings_status_builtin);
        } else {
            tvAiStatus.setText(AiPrefs.hasApiKey(this)
                    ? R.string.settings_status_online
                    : R.string.settings_status_offline);
        }
    }

    private void refreshStats() {
        NoteStats stats = NoteStats.compute(db.getAllNotes(), System.currentTimeMillis());
        int categoryCount = db.getAllCategories().size();
        tvLocalStats.setText(getString(R.string.settings_stats_format,
                stats.getNoteCount(), categoryCount, stats.getReminderCount(), stats.getPendingTasks()));
    }
}
