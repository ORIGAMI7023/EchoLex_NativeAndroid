package com.example.studyproject

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.media.MediaPlayer
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.OpenableColumns
import android.provider.Settings
import android.view.LayoutInflater
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import java.io.File

class MainActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(R.layout.activity_main)
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main)) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom)
            insets
        }

        checkStoragePermission()
        loadAllAudioItems()
    }

    private fun checkStoragePermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            if (!Environment.isExternalStorageManager()) {
                val intent = Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION)
                intent.data = Uri.parse("package:$packageName")
                startActivity(intent)
            }
        } else {
            if (checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(arrayOf(Manifest.permission.WRITE_EXTERNAL_STORAGE), 100)
            }
        }
    }

    private fun loadAllAudioItems() {
        val audioDir = File("/storage/emulated/0/EchoLex/Audio/")
        if (!audioDir.exists() || !audioDir.isDirectory) {
            Toast.makeText(this, "未找到音频文件夹", Toast.LENGTH_SHORT).show()
            return
        }

        val audioFiles = audioDir.listFiles { file: File ->
            file.isFile && file.extension.equals("mp3", ignoreCase = true)
        } ?: return

        for (file in audioFiles) {
            createNewItem(file.absolutePath)
        }
    }

    fun createNewItem(filePath: String) {
        val container = findViewById<LinearLayout>(R.id.LinearLayout_FileLists)
        val inflater = LayoutInflater.from(this)
        val customView = inflater.inflate(R.layout.item_file, container, false)

        customView.tag = filePath
        container.addView(customView)

        val uniqueId = View.generateViewId()
        customView.id = uniqueId

        val file = File(filePath)
        val nameView = customView.findViewById<TextView>(R.id.fileName)
        val timeView = customView.findViewById<TextView>(R.id.timeSize)
        nameView.text = file.name

        val duration = getAudioDuration(filePath)
        timeView.text = formatDuration(duration)

        customView.setOnClickListener { view ->
            playCurrent(view)
        }
    }

    private fun getAudioDuration(filePath: String): Int {
        return try {
            val mediaPlayer = MediaPlayer()
            mediaPlayer.setDataSource(filePath)
            mediaPlayer.prepare()
            val duration = mediaPlayer.duration
            mediaPlayer.release()
            duration
        } catch (e: Exception) {
            e.printStackTrace()
            0
        }
    }

    private fun formatDuration(ms: Int): String {
        val totalSeconds = ms / 1000
        val minutes = totalSeconds / 60
        val seconds = totalSeconds % 60
        return String.format("%02d:%02d", minutes, seconds)
    }

    fun addNewItem(view: View) {
        openFilePicker()
    }

    fun playCurrent(view: View) {
        try {
            val rawTag = view.tag
            val filePath = rawTag as? String
            if (filePath == null || !File(filePath).exists()) {
                Toast.makeText(this, "音频路径无效或文件不存在", Toast.LENGTH_LONG).show()
                return
            }

            val intent = Intent(this, PlayerActivity::class.java)
            intent.putExtra("AUDIO_PATH", filePath)
            startActivity(intent)
        } catch (e: Exception) {
            e.printStackTrace()
            Toast.makeText(this, "跳转失败: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    private val filePickerLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            try {
                if (result.resultCode == RESULT_OK) {
                    val uri: Uri? = result.data?.data
                    if (uri != null) {
                        val copiedPath = copyAudioToEchoLexFolder(uri)
                        copiedPath?.let { createNewItem(it) }
                    }
                } else {
                    Toast.makeText(this, "未选择文件", Toast.LENGTH_SHORT).show()
                }
            } catch (e: Exception) {
                e.printStackTrace()
                Toast.makeText(this, "发生错误: ${e.message}", Toast.LENGTH_SHORT).show()
            }
        }

    private fun openFilePicker() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "audio/mpeg"
        }
        filePickerLauncher.launch(intent)
    }

    private fun copyAudioToEchoLexFolder(uri: Uri): String? {
        var fileName = "temp.mp3"
        val cursor = contentResolver.query(uri, null, null, null, null)
        cursor?.use {
            val nameIndex = it.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (it.moveToFirst() && nameIndex != -1) {
                fileName = it.getString(nameIndex)
            }
        }

        val audioDir = File("/storage/emulated/0/EchoLex/Audio/")
        if (!audioDir.exists()) audioDir.mkdirs()

        val file = File(audioDir, fileName)
        return try {
            contentResolver.openInputStream(uri)?.use { inputStream ->
                file.outputStream().use { outputStream ->
                    inputStream.copyTo(outputStream)
                }
            }

            val configFile = File("/storage/emulated/0/EchoLex/config.json")
            if (!configFile.exists()) {
                configFile.createNewFile()
                configFile.writeText("{}")
            }

            file.absolutePath
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }
}