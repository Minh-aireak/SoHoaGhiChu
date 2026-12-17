package com.example.sohoaghichu

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.MenuItem
import android.view.View
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.SearchView
import androidx.core.content.FileProvider
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.example.sohoaghichu.adapter.NoteAdapter
import com.example.sohoaghichu.data.Category
import com.example.sohoaghichu.data.Note
import com.example.sohoaghichu.data.NoteDbHelper
import com.example.sohoaghichu.reminder.ReminderScheduler
import com.example.sohoaghichu.util.DateTimeUtils
import com.example.sohoaghichu.util.ExportUtils
import com.example.sohoaghichu.util.ImageUtils
import com.example.sohoaghichu.util.TextNormalizer
import com.google.android.material.appbar.AppBarLayout
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.floatingactionbutton.ExtendedFloatingActionButton
import com.google.android.material.progressindicator.LinearProgressIndicator
import java.io.File
import java.io.IOException
import java.util.concurrent.Executors

/**
 * Màn hình chính (Kotlin): danh sách ghi chú, lọc theo danh mục, tìm kiếm không dấu,
 * chụp/chọn ảnh mới, cài đặt AI và xuất tất cả ghi chú.
 */
class MainActivity : AppCompatActivity() {

    private lateinit var toolbar: MaterialToolbar
    private lateinit var appBar: AppBarLayout
    private lateinit var chipGroupCategories: ChipGroup
    private lateinit var progressImport: LinearProgressIndicator
    private lateinit var rvNotes: RecyclerView
    private lateinit var layoutEmpty: LinearLayout
    private lateinit var tvEmpty: TextView
    private lateinit var fabCamera: ExtendedFloatingActionButton
    private lateinit var fabPick: ExtendedFloatingActionButton

    private lateinit var db: NoteDbHelper
    private lateinit var adapter: NoteAdapter
    private val allNotes = ArrayList<Note>()
    private val categories = ArrayList<Category>()
    private var selectedCategoryId: Long? = null
    private var currentQuery = ""
    /** File tạm mà app Camera sẽ ghi ảnh vào. */
    private var cameraFile: File? = null
    private val executor = Executors.newSingleThreadExecutor()
    private val importViewModel: ImageImportViewModel by viewModels()

    private val takePictureLauncher =
        registerForActivityResult(ActivityResultContracts.TakePicture()) { success -> onPictureTaken(success) }

    private val pickImageLauncher =
        registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
            if (uri != null) importImage(uri, null)
        }

    private val exportAllLauncher =
        registerForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
            if (uri != null) exportAll(uri)
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(R.layout.activity_main)

        toolbar = findViewById(R.id.toolbar)
        appBar = findViewById(R.id.appBar)
        chipGroupCategories = findViewById(R.id.chipGroupCategories)
        progressImport = findViewById(R.id.progressImport)
        rvNotes = findViewById(R.id.rvNotes)
        layoutEmpty = findViewById(R.id.layoutEmpty)
        tvEmpty = findViewById(R.id.tvEmpty)
        fabCamera = findViewById(R.id.fabCamera)
        fabPick = findViewById(R.id.fabPick)

        savedInstanceState?.getString(STATE_CAMERA_FILE)?.let { cameraFile = File(it) }

        db = NoteDbHelper.getInstance(this)
        adapter = NoteAdapter(onNoteClick = this::openNote, onNoteLongClick = this::showNoteActions)
        rvNotes.layoutManager = LinearLayoutManager(this)
        rvNotes.adapter = adapter

        setupToolbar()
        observeImport()
        fabCamera.setOnClickListener { takePhoto() }
        fabPick.setOnClickListener {
            pickImageLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        }

        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main)) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.ime())
            v.setPadding(bars.left, 0, bars.right, bars.bottom)
            appBar.setPadding(0, bars.top, 0, 0)
            insets
        }

        if (savedInstanceState == null && intent.getStringExtra(EXTRA_QUICK_ACTION) == ACTION_SCAN) {
            showScanChooser()
        }
    }

    private fun showScanChooser() {
        val options = arrayOf(getString(R.string.btn_take_photo), getString(R.string.btn_pick_image))
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.scan_choose_title)
            .setItems(options) { _, which ->
                if (which == 0) takePhoto()
                else pickImageLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            }
            .setNegativeButton(R.string.btn_cancel, null)
            .show()
    }

    override fun onResume() {
        super.onResume()
        loadCategoriesAndNotes()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        cameraFile?.let { outState.putString(STATE_CAMERA_FILE, it.absolutePath) }
    }

    override fun onDestroy() {
        super.onDestroy()
        executor.shutdown()
    }

    private fun setupToolbar() {
        toolbar.setNavigationOnClickListener { finish() }
        toolbar.inflateMenu(R.menu.menu_main)
        toolbar.setOnMenuItemClickListener { item ->
            when (item.itemId) {
                R.id.action_settings -> {
                    startActivity(Intent(this, SettingsActivity::class.java))
                    true
                }
                R.id.action_export_all -> {
                    startExportAll()
                    true
                }
                else -> false
            }
        }

        val searchItem = toolbar.menu.findItem(R.id.action_search)
        val searchView = searchItem.actionView as SearchView
        searchView.queryHint = getString(R.string.search_hint)
        searchView.maxWidth = Int.MAX_VALUE
        searchView.setOnQueryTextListener(object : SearchView.OnQueryTextListener {
            override fun onQueryTextSubmit(query: String?): Boolean {
                searchView.clearFocus()
                return true
            }

            override fun onQueryTextChange(newText: String?): Boolean {
                currentQuery = newText.orEmpty()
                applyFilter()
                return true
            }
        })

        // Nút Back đóng ô tìm kiếm trước khi thoát app
        val collapseSearch = object : OnBackPressedCallback(false) {
            override fun handleOnBackPressed() {
                searchItem.collapseActionView()
            }
        }
        onBackPressedDispatcher.addCallback(this, collapseSearch)
        searchItem.setOnActionExpandListener(object : MenuItem.OnActionExpandListener {
            override fun onMenuItemActionExpand(item: MenuItem): Boolean {
                collapseSearch.isEnabled = true
                return true
            }

            override fun onMenuItemActionCollapse(item: MenuItem): Boolean {
                collapseSearch.isEnabled = false
                return true
            }
        })
    }

    // ---------------------------------------------------------------- Danh mục & tìm kiếm

    private fun loadCategoriesAndNotes() {
        categories.clear()
        categories.addAll(db.getAllCategories())
        if (selectedCategoryId != null && categories.none { it.id == selectedCategoryId }) {
            selectedCategoryId = null
        }
        renderCategoryChips()
        loadNotes()
    }

    private fun renderCategoryChips() {
        chipGroupCategories.removeAllViews()

        val allChip = createFilterChip(getString(R.string.chip_all_categories), selectedCategoryId == null) {
            selectedCategoryId = null
            applyFilter()
        }
        chipGroupCategories.addView(allChip)

        for (cat in categories) {
            val chip = createFilterChip(cat.name, selectedCategoryId == cat.id) {
                selectedCategoryId = cat.id
                applyFilter()
            }
            chipGroupCategories.addView(chip)
        }

        val addChip = Chip(this).apply {
            text = getString(R.string.chip_add_category)
            isCheckable = false
            setOnClickListener { showAddCategoryDialog() }
        }
        chipGroupCategories.addView(addChip)
    }

    private fun createFilterChip(label: String, selected: Boolean, onClick: () -> Unit): Chip =
        Chip(this).apply {
            text = label
            isCheckable = true
            isChecked = selected
            setOnClickListener { onClick() }
        }

    private fun showAddCategoryDialog() {
        val input = EditText(this).apply {
            hint = getString(R.string.hint_category_name)
            setSingleLine(true)
        }
        val container = FrameLayout(this).apply {
            val pad = (20 * resources.displayMetrics.density).toInt()
            setPadding(pad, pad / 2, pad, 0)
            addView(input)
        }
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.dialog_add_category_title)
            .setView(container)
            .setNegativeButton(R.string.btn_cancel, null)
            .setPositiveButton(R.string.btn_add) { _, _ ->
                val name = input.text.toString().trim()
                val insertedId = db.insertCategory(name)
                if (insertedId != -1L) {
                    selectedCategoryId = insertedId
                    loadCategoriesAndNotes()
                    Toast.makeText(this, getString(R.string.category_added, name), Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(this, R.string.category_exists, Toast.LENGTH_SHORT).show()
                }
            }
            .show()
    }

    private fun loadNotes() {
        allNotes.clear()
        allNotes.addAll(db.getAllNotes())
        applyFilter()
    }

    /** Lọc theo danh mục + từ khóa không phân biệt dấu. */
    private fun applyFilter() {
        val keywords = TextNormalizer.normalize(currentQuery).split(Regex("\\s+")).filter { it.isNotEmpty() }
        val result = allNotes.filter { note ->
            val matchCategory = selectedCategoryId == null || note.categoryId == selectedCategoryId
            if (!matchCategory) return@filter false
            if (keywords.isEmpty()) return@filter true
            val haystack = TextNormalizer.normalize("${note.title} ${note.content} ${note.summary}")
            keywords.all { haystack.contains(it) }
        }

        val catMap = categories.associate { it.id to it.name }
        adapter.submit(result, catMap)

        val searching = keywords.isNotEmpty()
        layoutEmpty.visibility = if (result.isEmpty()) View.VISIBLE else View.GONE
        tvEmpty.text = if (searching) {
            getString(R.string.empty_search, currentQuery.trim())
        } else {
            getString(R.string.empty_notes)
        }

        toolbar.subtitle = if (searching) {
            getString(R.string.subtitle_search_result, result.size, allNotes.size)
        } else {
            getString(R.string.subtitle_count, result.size)
        }
    }

    private fun openNote(note: Note) {
        startActivity(
            Intent(this, NoteEditActivity::class.java)
                .putExtra(NoteEditActivity.EXTRA_NOTE_ID, note.id)
        )
    }

    private fun showNoteActions(note: Note) {
        val pinLabel = getString(if (note.isPinned) R.string.action_unpin else R.string.action_pin)
        val items = arrayOf(pinLabel, getString(R.string.action_delete))
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.dialog_note_actions_title)
            .setItems(items) { _, which ->
                if (which == 0) {
                    val newPinned = !note.isPinned
                    db.setPinned(note.id, newPinned)
                    loadNotes()
                    Toast.makeText(
                        this,
                        if (newPinned) R.string.note_pinned else R.string.note_unpinned,
                        Toast.LENGTH_SHORT
                    ).show()
                } else {
                    confirmDelete(note)
                }
            }
            .show()
    }

    private fun confirmDelete(note: Note) {
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.dialog_delete_title)
            .setMessage(getString(R.string.dialog_delete_message, note.title))
            .setNegativeButton(R.string.btn_cancel, null)
            .setPositiveButton(R.string.btn_delete) { _, _ ->
                ReminderScheduler.cancelNote(this, note.id)
                db.deleteNote(note.id)
                ImageUtils.deleteImage(note.imagePath)
                loadNotes()
                Toast.makeText(this, R.string.note_deleted, Toast.LENGTH_SHORT).show()
            }
            .show()
    }

    // ---------------------------------------------------------------- Chụp / chọn ảnh

    private fun takePhoto() {
        val file = try {
            ImageUtils.createCameraTempFile(this)
        } catch (e: IOException) {
            Toast.makeText(this, getString(R.string.error_import_image, e.message), Toast.LENGTH_SHORT).show()
            return
        }
        cameraFile = file
        try {
            takePictureLauncher.launch(FileProvider.getUriForFile(this, ImageUtils.getAuthority(this), file))
        } catch (e: ActivityNotFoundException) {
            file.delete()
            cameraFile = null
            Toast.makeText(this, R.string.error_no_camera, Toast.LENGTH_SHORT).show()
        } catch (e: SecurityException) {
            file.delete()
            cameraFile = null
            Toast.makeText(this, R.string.error_no_camera, Toast.LENGTH_SHORT).show()
        }
    }

    private fun onPictureTaken(success: Boolean) {
        val file = cameraFile
        cameraFile = null
        if (file == null) {
            Toast.makeText(this, R.string.camera_no_photo, Toast.LENGTH_SHORT).show()
            return
        }
        // Một số app Camera trả mã hủy dù đã ghi ảnh, nên kiểm tra trực tiếp tệp
        if (success || file.length() > 0) {
            importImage(Uri.fromFile(file), file)
        } else {
            file.delete()
            Toast.makeText(this, R.string.camera_no_photo, Toast.LENGTH_LONG).show()
        }
    }

    /** Chuẩn hóa ảnh ở background (trong ViewModel) rồi mở màn hình nhận dạng. */
    private fun importImage(source: Uri, tempFile: File?) = importViewModel.import(source, tempFile)

    private fun observeImport() {
        importViewModel.busy.observe(this) { setBusy(it) }
        importViewModel.imported.observe(this) { image ->
            if (image != null) {
                importViewModel.consumeImported()
                startActivity(
                    Intent(this, NoteEditActivity::class.java)
                        .putExtra(NoteEditActivity.EXTRA_IMAGE_PATH, image.absolutePath)
                )
            }
        }
        importViewModel.error.observe(this) { message ->
            if (message != null) {
                importViewModel.consumeError()
                Toast.makeText(this, getString(R.string.error_import_image, message), Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun setBusy(busy: Boolean) {
        progressImport.visibility = if (busy) View.VISIBLE else View.GONE
        fabCamera.isEnabled = !busy
        fabPick.isEnabled = !busy
    }

    // ---------------------------------------------------------------- Xuất tệp

    private fun startExportAll() {
        if (allNotes.isEmpty()) {
            Toast.makeText(this, R.string.export_nothing, Toast.LENGTH_SHORT).show()
            return
        }
        exportAllLauncher.launch("TatCaGhiChu_${DateTimeUtils.fileTimestamp()}.txt")
    }

    private fun exportAll(uri: Uri) {
        val snapshot = ArrayList(allNotes)
        // ExportTask là interface Java -> Kotlin truyền lambda nhờ SAM conversion
        ExportUtils.runAsync(this, executor) {
            ExportUtils.writeText(this, uri, ExportUtils.buildAllNotesText(this, snapshot))
        }
    }

    companion object {
        const val EXTRA_QUICK_ACTION = "extra_quick_action"
        const val ACTION_SCAN = "scan"
        private const val STATE_CAMERA_FILE = "state_camera_file"
    }
}
