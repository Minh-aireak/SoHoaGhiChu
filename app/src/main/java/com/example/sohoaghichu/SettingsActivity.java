package com.example.sohoaghichu;

import android.os.Bundle;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.example.sohoaghichu.ai.AiPrefs;
import com.example.sohoaghichu.data.NoteDbHelper;
import com.google.android.material.appbar.AppBarLayout;
import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.textfield.TextInputEditText;

/**
 * Màn hình Cài đặt AI (nhập Gemini API Key, chọn model) và xem thống kê dữ liệu cục bộ.
 */
public class SettingsActivity extends AppCompatActivity {

    private TextView tvAiStatus, tvLocalStats;
    private TextInputEditText edtApiKey, edtModel;
    private NoteDbHelper db;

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

        toolbar.setNavigationOnClickListener(v -> finish());
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main), (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.ime());
            v.setPadding(bars.left, 0, bars.right, bars.bottom);
            appBar.setPadding(0, bars.top, 0, 0);
            return insets;
        });

        db = NoteDbHelper.getInstance(this);
        edtApiKey.setText(AiPrefs.getApiKey(this));
        edtModel.setText(AiPrefs.getModel(this));

        btnSave.setOnClickListener(v -> {
            String key = edtApiKey.getText() == null ? "" : edtApiKey.getText().toString().trim();
            String model = edtModel.getText() == null ? "" : edtModel.getText().toString().trim();
            AiPrefs.setApiKey(this, key);
            AiPrefs.setModel(this, model);
            refreshStatus();
            Toast.makeText(this, R.string.settings_saved, Toast.LENGTH_SHORT).show();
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

    private void refreshStatus() {
        tvAiStatus.setText(AiPrefs.hasApiKey(this)
                ? R.string.settings_status_online
                : R.string.settings_status_offline);
    }

    private void refreshStats() {
        int noteCount = db.countNotes();
        int categoryCount = db.getAllCategories().size();
        int totalCards = db.countAllFlashcards();
        int dueCards = db.countDueFlashcards(System.currentTimeMillis());
        tvLocalStats.setText(getString(R.string.settings_stats_format,
                noteCount, categoryCount, totalCards, dueCards));
    }
}
