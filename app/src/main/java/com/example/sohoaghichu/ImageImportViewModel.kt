package com.example.sohoaghichu

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import com.example.sohoaghichu.util.ImageUtils
import java.io.File
import java.util.concurrent.Executors

/**
 * Chuẩn hóa ảnh trong ViewModel để kết quả không bị mất khi MainActivity bị tạo lại
 * (app Camera chạy màn hình ngang làm Activity xoay và khởi tạo lại sau khi chụp).
 */
class ImageImportViewModel(app: Application) : AndroidViewModel(app) {

    private val executor = Executors.newSingleThreadExecutor()

    private val _busy = MutableLiveData(false)
    val busy: LiveData<Boolean> = _busy

    /** Ảnh đã chuẩn hóa, chờ Activity mở màn hình nhận dạng rồi gọi consumeImported(). */
    private val _imported = MutableLiveData<File?>(null)
    val imported: LiveData<File?> = _imported

    private val _error = MutableLiveData<String?>(null)
    val error: LiveData<String?> = _error

    fun import(source: Uri, tempFile: File?) {
        _busy.value = true
        executor.execute {
            val result = runCatching { ImageUtils.importImage(getApplication(), source) }
            tempFile?.delete()
            _busy.postValue(false)
            result
                .onSuccess { _imported.postValue(it) }
                .onFailure { _error.postValue(it.message ?: it.javaClass.simpleName) }
        }
    }

    fun consumeImported() {
        _imported.value = null
    }

    fun consumeError() {
        _error.value = null
    }

    override fun onCleared() {
        executor.shutdown()
    }
}
