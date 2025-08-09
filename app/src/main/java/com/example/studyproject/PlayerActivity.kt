package com.example.studyproject

import android.media.MediaPlayer
import android.os.Bundle
import android.view.MotionEvent
import android.view.inputmethod.InputMethodManager
import android.graphics.Rect
import android.view.View
import android.widget.*
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.setPadding
import com.google.android.flexbox.FlexboxLayout
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.activity.enableEdgeToEdge
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileWriter

class PlayerActivity : AppCompatActivity() {

    private var mediaPlayer: MediaPlayer? = null
    private lateinit var seekBar: SeekBar
    private lateinit var playButton: ImageButton
    private lateinit var tagButtonContainer: FlexboxLayout
    private lateinit var addTagButton: Button
    private lateinit var currentTimeText: TextView
    private lateinit var durationText: TextView
    private lateinit var markButton: Button
    private lateinit var deleteSelectedButton: Button

    private var audioPath: String? = null

    data class Tag(val time: Int, var label: String = "")
    private val tagList = mutableListOf<Tag>()
    private var isInManageMode = false
    private val selectedTags = mutableSetOf<Int>()

    private var loopStart: Int? = null
    private var loopEnd: Int? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(R.layout.activity_player)

        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.playerLayout)) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom)
            insets
        }

        seekBar = findViewById(R.id.seekBar)
        playButton = findViewById(R.id.playButton)
        tagButtonContainer = findViewById(R.id.tagButtonContainer)
        addTagButton = findViewById(R.id.loopButton)
        currentTimeText = findViewById(R.id.currentTime)
        durationText = findViewById(R.id.totalTime)
        markButton = findViewById(R.id.markButton)
        deleteSelectedButton = findViewById(R.id.deleteSelectedButton)
        audioPath = intent.getStringExtra("AUDIO_PATH")

        audioPath?.let { path ->
            loadTagsFromJson()
            refreshTagButtons()

            try {
                val file = File(path)
                if (!file.exists()) {
                    Toast.makeText(this, "音频文件不存在", Toast.LENGTH_LONG).show()
                    finish()
                    return@let
                }

                mediaPlayer = MediaPlayer().apply {
                    setDataSource(path)
                    prepare()
                    setOnCompletionListener {
                        playButton.setImageResource(android.R.drawable.ic_media_play)
                        seekBar.progress = 0
                        currentTimeText.text = formatTime(0)
                    }
                }
            } catch (e: Exception) {
                e.printStackTrace()
                Toast.makeText(this, "无法播放音频: ${e.message}", Toast.LENGTH_LONG).show()
                finish()
                return@let
            }

            seekBar.max = mediaPlayer!!.duration
            durationText.text = formatTime(mediaPlayer!!.duration / 1000)

            playButton.setOnClickListener {
                mediaPlayer?.let {
                    if (it.isPlaying) {
                        it.pause()
                        playButton.setImageResource(android.R.drawable.ic_media_play)
                    } else {
                        it.start()
                        playButton.setImageResource(android.R.drawable.ic_media_pause)
                    }
                }
            }

            seekBar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    if (fromUser) {
                        mediaPlayer?.seekTo(progress)
                        currentTimeText.text = formatTime(progress / 1000)
                    }
                }

                override fun onStartTrackingTouch(seekBar: SeekBar?) {}
                override fun onStopTrackingTouch(seekBar: SeekBar?) {}
            })

            Thread {
                while (mediaPlayer != null) {
                    try {
                        runOnUiThread {
                            val current = mediaPlayer!!.currentPosition
                            if (loopStart != null && loopEnd != null && current >= loopEnd!!) {
                                mediaPlayer?.seekTo(loopStart!!)
                            }
                            seekBar.progress = current
                            currentTimeText.text = formatTime(current / 1000)
                        }
                        Thread.sleep(500)
                    } catch (_: Exception) {}
                }
            }.start()
        } ?: run {
            Toast.makeText(this, "音频路径为空", Toast.LENGTH_SHORT).show()
        }

        markButton.setOnClickListener {
            isInManageMode = !isInManageMode
            selectedTags.clear()
            loopStart = null
            loopEnd = null
            deleteSelectedButton.visibility = if (isInManageMode) View.VISIBLE else View.GONE
            addTagButton.isEnabled = !isInManageMode
            markButton.text = if (isInManageMode) "退出管理" else "管理标签"
            refreshTagButtons()
        }

        deleteSelectedButton.setOnClickListener {
            if (selectedTags.isEmpty()) {
                Toast.makeText(this, "未选择任何标签", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            AlertDialog.Builder(this)
                .setTitle("批量删除标签")
                .setMessage("确定删除 ${selectedTags.size} 个标签吗？")
                .setPositiveButton("删除") { _, _ ->
                    tagList.removeAll { selectedTags.contains(it.time) }
                    selectedTags.clear()
                    refreshTagButtons()
                    saveTagsToJson()
                    Toast.makeText(this, "标签已删除", Toast.LENGTH_SHORT).show()
                }
                .setNegativeButton("取消", null)
                .show()
        }

        addTagButton.setOnClickListener {
            val currentTime = mediaPlayer?.currentPosition ?: return@setOnClickListener
            val exists = tagList.any { Math.abs(it.time - currentTime) <= 500 }
            if (exists) return@setOnClickListener

            val input = EditText(this)
            input.hint = "请输入标签备注"

            AlertDialog.Builder(this)
                .setTitle("添加标签")
                .setView(input)
                .setPositiveButton("确定") { _, _ ->
                    val label = input.text.toString()
                    tagList.add(Tag(currentTime, label))
                    tagList.sortBy { it.time }
                    refreshTagButtons()
                    saveTagsToJson()
                }
                .setNegativeButton("取消", null)
                .show()
        }
    }

    /**
     * 刷新标签按钮
     */
    private fun refreshTagButtons() {
        tagButtonContainer.removeAllViews()
        for (tag in tagList) {
            val seconds = tag.time / 1000
            val button = Button(this).apply {
                text = if (tag.label.isNotBlank())
                    formatTime(seconds) + " [${tag.label}]"
                else
                    formatTime(seconds)
                textSize = 12f
                setPadding(20)

                if (isInManageMode) {
                    setOnClickListener {
                        if (selectedTags.contains(tag.time)) {
                            selectedTags.remove(tag.time)
                            setBackgroundColor(0xFFDDDDDD.toInt())
                        } else {
                            selectedTags.add(tag.time)
                            setBackgroundColor(0xFF99CCFF.toInt())
                        }
                    }
                } else {
                    setOnClickListener {
                        mediaPlayer?.seekTo(tag.time)
                        mediaPlayer?.start()
                        playButton.setImageResource(android.R.drawable.ic_media_pause)

                        when {
                            loopStart == null -> {
                                loopStart = tag.time
                                Toast.makeText(this@PlayerActivity, "已选择起点 ${formatTime(seconds)}", Toast.LENGTH_SHORT).show()
                            }
                            loopEnd == null -> {
                                if (tag.time == loopStart) {
                                    loopStart = null
                                    Toast.makeText(this@PlayerActivity, "起点已取消", Toast.LENGTH_SHORT).show()
                                } else {
                                    loopEnd = tag.time
                                    if (loopEnd!! < loopStart!!) {
                                        val temp = loopStart
                                        loopStart = loopEnd
                                        loopEnd = temp
                                    }
                                    Toast.makeText(
                                        this@PlayerActivity,
                                        "区间播放 ${formatTime(loopStart!! / 1000)} - ${formatTime(loopEnd!! / 1000)}",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                }
                            }
                            else -> {
                                loopStart = null
                                loopEnd = null
                                Toast.makeText(this@PlayerActivity, "已清除区间播放", Toast.LENGTH_SHORT).show()
                            }
                        }
                        refreshTagButtons()
                    }

                    setOnLongClickListener {
                        val input = EditText(this@PlayerActivity)
                        input.setText(tag.label)
                        input.hint = "修改标签备注"

                        AlertDialog.Builder(this@PlayerActivity)
                            .setTitle("修改标签")
                            .setView(input)
                            .setPositiveButton("保存") { _, _ ->
                                tag.label = input.text.toString()
                                refreshTagButtons()
                                saveTagsToJson()
                            }
                            .setNeutralButton("删除标签") { _, _ ->
                                tagList.remove(tag)
                                refreshTagButtons()
                                saveTagsToJson()
                            }
                            .setNegativeButton("取消", null)
                            .show()
                        true
                    }
                }

                if (tag.time == loopStart) {
                    setBackgroundColor(0xFF66CC66.toInt()) // 起点绿色
                } else if (tag.time == loopEnd) {
                    setBackgroundColor(0xFFFF6666.toInt()) // 终点红色
                } else if (isInManageMode && selectedTags.contains(tag.time)) {
                    setBackgroundColor(0xFF99CCFF.toInt())
                } else {
                    setBackgroundColor(0xFFDDDDDD.toInt())
                }
            }

            tagButtonContainer.addView(button)
        }
    }

    private fun saveTagsToJson() {
        val configFile = File("/storage/emulated/0/EchoLex/config.json")
        val fileName = File(audioPath ?: return).name

        try {
            val allTags = if (configFile.exists()) JSONObject(configFile.readText()) else JSONObject()
            val tagArray = JSONArray()
            for (tag in tagList) {
                val obj = JSONObject()
                obj.put("time", tag.time)
                obj.put("label", tag.label)
                tagArray.put(obj)
            }
            allTags.put(fileName, tagArray)

            FileWriter(configFile).use {
                it.write(allTags.toString())
                it.flush()
            }

            Toast.makeText(this, "标签已保存", Toast.LENGTH_SHORT).show()
        } catch (e: Exception) {
            e.printStackTrace()
            Toast.makeText(this, "保存标签失败: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }

    private fun loadTagsFromJson() {
        try {
            val configFile = File("/storage/emulated/0/EchoLex/config.json")
            if (!configFile.exists()) return

            val allTags = JSONObject(configFile.readText())
            val fileName = File(audioPath ?: return).name

            if (allTags.has(fileName)) {
                val jsonArray = allTags.getJSONArray(fileName)
                tagList.clear()
                for (i in 0 until jsonArray.length()) {
                    val obj = jsonArray.getJSONObject(i)
                    val time = obj.getInt("time")
                    val label = obj.optString("label", "")
                    tagList.add(Tag(time, label))
                }
                tagList.sortBy { it.time }
            }
        } catch (e: Exception) {
            e.printStackTrace()
            Toast.makeText(this, "读取标签失败: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }

    private fun formatTime(seconds: Int): String {
        val min = seconds / 60
        val sec = seconds % 60
        return String.format("%02d:%02d", min, sec)
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (ev.action == MotionEvent.ACTION_DOWN) {
            val v = currentFocus
            if (v is EditText) {
                val outRect = Rect()
                v.getGlobalVisibleRect(outRect)
                if (!outRect.contains(ev.rawX.toInt(), ev.rawY.toInt())) {
                    v.clearFocus()
                    val imm = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
                    imm.hideSoftInputFromWindow(v.windowToken, 0)
                }
            }
        }
        return super.dispatchTouchEvent(ev)
    }

    override fun onDestroy() {
        super.onDestroy()
        mediaPlayer?.release()
        mediaPlayer = null
    }
}
