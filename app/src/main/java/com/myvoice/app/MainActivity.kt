package com.myvoice.app

import android.content.ContentValues
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import android.view.Gravity
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.Locale

class MainActivity : AppCompatActivity(), TextToSpeech.OnInitListener {

    private var tts: TextToSpeech? = null
    private var ttsReady = false

    private lateinit var statusText: TextView
    private lateinit var textInput: TextInputEditText
    private lateinit var languageSpinner: Spinner
    private lateinit var voiceSpinner: Spinner
    private lateinit var rateLabel: TextView
    private lateinit var pitchLabel: TextView
    private lateinit var rateSeekBar: SeekBar
    private lateinit var pitchSeekBar: SeekBar

    private var allVoices: List<Voice> = emptyList()
    private var languageCodes: List<String> = emptyList()
    private var filteredVoices: List<Voice> = emptyList()
    private var selectedVoice: Voice? = null

    private var speechRate = 1.0f
    private var speechPitch = 1.0f
    private var pendingSaveFile: File? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.decorView.layoutDirection = View.LAYOUT_DIRECTION_RTL

        val scrollView = ScrollView(this).apply {
            setBackgroundColor(Color.parseColor("#F4F6FA"))
            isFillViewport = true
        }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(20), dp(16), dp(24))
        }

        val titleText = TextView(this).apply {
            text = "تحويل النص إلى كلام"
            textSize = 24f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor("#1A1C1E"))
        }
        root.addView(titleText)

        statusText = TextView(this).apply {
            text = "جاري تجهيز محرك الأصوات..."
            textSize = 14f
            setTextColor(Color.parseColor("#5C6470"))
            setPadding(0, dp(4), 0, dp(14))
        }
        root.addView(statusText)

        // Text input card
        val inputCard = makeCard()
        val inputLayout = TextInputLayout(this).apply {
            hint = "اكتب أو الصق النص هنا..."
        }
        textInput = TextInputEditText(this).apply {
            minLines = 5
            maxLines = 10
            gravity = Gravity.TOP or Gravity.START
            setText("مرحباً بك في تطبيقك الخاص لتحويل النص إلى كلام. يمكنك اختيار الصوت الذي يناسبك وتعديل السرعة والنبرة.")
        }
        inputLayout.addView(textInput)
        inputCard.addView(wrapCardContent(inputLayout))
        root.addView(inputCard, cardParams())

        // Voice selection card
        val voiceCard = makeCard()
        val voiceBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(14), dp(14), dp(14))
        }

        voiceBox.addView(sectionLabel("اختر اللغة"))
        languageSpinner = Spinner(this)
        voiceBox.addView(languageSpinner)

        val voiceTitle = sectionLabel("اختر الصوت").apply {
            setPadding(0, dp(12), 0, dp(4))
        }
        voiceBox.addView(voiceTitle)
        voiceSpinner = Spinner(this)
        voiceBox.addView(voiceSpinner)

        val settingsBtn = MaterialButton(
            this,
            null,
            com.google.android.material.R.attr.materialButtonOutlinedStyle
        ).apply {
            text = "تحميل أصوات إضافية من إعدادات الجهاز"
            setOnClickListener { openTtsSettings() }
        }
        val btnMargin = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(12) }
        voiceBox.addView(settingsBtn, btnMargin)

        voiceCard.addView(voiceBox)
        root.addView(voiceCard, cardParams())

        // Speed & Pitch card
        val controlsCard = makeCard()
        val controlsBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(14), dp(14), dp(14))
        }

        rateLabel = sectionLabel("السرعة: 1.0x")
        controlsBox.addView(rateLabel)
        rateSeekBar = SeekBar(this).apply {
            max = 15
            progress = 5
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, progress: Int, fromUser: Boolean) {
                    speechRate = 0.5f + (progress * 0.1f)
                    rateLabel.text = String.format(Locale.US, "السرعة: %.1fx", speechRate)
                }
                override fun onStartTrackingTouch(sb: SeekBar?) {}
                override fun onStopTrackingTouch(sb: SeekBar?) {}
            })
        }
        controlsBox.addView(rateSeekBar)

        pitchLabel = sectionLabel("نبرة الصوت: 1.0x").apply {
            setPadding(0, dp(12), 0, 0)
        }
        controlsBox.addView(pitchLabel)
        pitchSeekBar = SeekBar(this).apply {
            max = 15
            progress = 5
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, progress: Int, fromUser: Boolean) {
                    speechPitch = 0.5f + (progress * 0.1f)
                    pitchLabel.text = String.format(Locale.US, "نبرة الصوت: %.1fx", speechPitch)
                }
                override fun onStartTrackingTouch(sb: SeekBar?) {}
                override fun onStopTrackingTouch(sb: SeekBar?) {}
            })
        }
        controlsBox.addView(pitchSeekBar)

        controlsCard.addView(controlsBox)
        root.addView(controlsCard, cardParams())

        // Action buttons
        val actionsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }

        val playBtn = MaterialButton(this).apply {
            text = "تشغيل الصوت"
            setOnClickListener { speakText() }
        }
        val playParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
            marginEnd = dp(6)
        }
        actionsRow.addView(playBtn, playParams)

        val stopBtn = MaterialButton(
            this,
            null,
            com.google.android.material.R.attr.materialButtonOutlinedStyle
        ).apply {
            text = "إيقاف"
            setOnClickListener {
                tts?.stop()
                statusText.text = "تم الإيقاف"
            }
        }
        val stopParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 0.7f).apply {
            marginStart = dp(6)
        }
        actionsRow.addView(stopBtn, stopParams)

        root.addView(actionsRow, cardParams())

        val saveBtn = MaterialButton(
            this,
            null,
            com.google.android.material.R.attr.materialButtonTonalStyle
        ).apply {
            text = "حفظ كملف صوتي (WAV)"
            setOnClickListener { saveAudioFile() }
        }
        root.addView(saveBtn, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ))

        scrollView.addView(root)
        setContentView(scrollView)

        tts = TextToSpeech(this, this)
    }

    override fun onResume() {
        super.onResume()
        if (ttsReady) {
            loadVoices()
        }
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            ttsReady = true
            tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) {
                    runOnUiThread {
                        statusText.text = if (utteranceId == "save_id") "جاري حفظ الملف الصوتي..." else "جاري القراءة..."
                    }
                }

                override fun onDone(utteranceId: String?) {
                    runOnUiThread {
                        if (utteranceId == "save_id") {
                            finalizeSavedAudio()
                        } else {
                            statusText.text = "جاهز (${allVoices.size} صوت متاح)"
                        }
                    }
                }

                @Deprecated("Deprecated in Java")
                override fun onError(utteranceId: String?) {
                    runOnUiThread { statusText.text = "حدث خطأ أثناء التشغيل" }
                }

                override fun onError(utteranceId: String?, errorCode: Int) {
                    runOnUiThread { statusText.text = "حدث خطأ أثناء التشغيل (رمز $errorCode)" }
                }
            })
            loadVoices()
        } else {
            statusText.text = "تعذر تشغيل محرك الأصوات. جرّب فتح إعدادات الأصوات."
        }
    }

    private fun loadVoices() {
        val rawVoices = tts?.voices?.toList().orEmpty()
        allVoices = rawVoices.sortedWith(
            compareBy<Voice>(
                { if (it.locale.language == "ar") 0 else if (it.locale.language == "en") 1 else 2 },
                { it.locale.displayName },
                { it.name }
            )
        )

        statusText.text = "جاهز — تم العثور على ${allVoices.size} صوت"

        val distinctLangs = allVoices.map { it.locale.language }.distinct()
        languageCodes = listOf("ALL") + distinctLangs
        val langLabels = languageCodes.map { code ->
            if (code == "ALL") "جميع اللغات (${allVoices.size})"
            else "${Locale(code).getDisplayLanguage(Locale("ar"))} ($code)"
        }

        languageSpinner.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, langLabels)
        val arIndex = languageCodes.indexOf("ar")
        if (arIndex >= 0) {
            languageSpinner.setSelection(arIndex)
        }

        languageSpinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                val selectedCode = languageCodes[position]
                updateVoiceSpinner(selectedCode)
            }
            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }
    }

    private fun updateVoiceSpinner(langCode: String) {
        filteredVoices = if (langCode == "ALL") {
            allVoices
        } else {
            allVoices.filter { it.locale.language == langCode }
        }

        val voiceLabels = if (filteredVoices.isEmpty()) {
            listOf("الصوت الافتراضي للنظام")
        } else {
            filteredVoices.mapIndexed { index, v ->
                val net = if (v.isNetworkConnectionRequired) "أونلاين" else "بدون نت"
                val country = v.locale.displayCountry.ifEmpty { v.locale.displayLanguage }
                "${index + 1}. $country ($net) - ${v.name.takeLast(8)}"
            }
        }

        voiceSpinner.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, voiceLabels)
        voiceSpinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                selectedVoice = filteredVoices.getOrNull(position)
            }
            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }
    }

    private fun prepareTtsSettings(): Boolean {
        if (!ttsReady) {
            Toast.makeText(this, "محرك الأصوات غير جاهز بعد", Toast.LENGTH_SHORT).show()
            return false
        }
        val text = textInput.text?.toString()?.trim().orEmpty()
        if (text.isEmpty()) {
            Toast.makeText(this, "يرجى كتابة نص أولاً", Toast.LENGTH_SHORT).show()
            return false
        }
        selectedVoice?.let { tts?.voice = it }
        tts?.setSpeechRate(speechRate)
        tts?.setPitch(speechPitch)
        return true
    }

    private fun speakText() {
        if (!prepareTtsSettings()) return
        val text = textInput.text?.toString()?.trim().orEmpty()
        tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "speak_id")
    }

    private fun saveAudioFile() {
        if (!prepareTtsSettings()) return
        val text = textInput.text?.toString()?.trim().orEmpty()
        val tempFile = File(cacheDir, "voice_${System.currentTimeMillis()}.wav")
        pendingSaveFile = tempFile
        val result = tts?.synthesizeToFile(text, Bundle(), tempFile, "save_id")
        if (result != TextToSpeech.SUCCESS) {
            Toast.makeText(this, "تعذر بدء حفظ الملف الصوتي", Toast.LENGTH_SHORT).show()
        }
    }

    private fun finalizeSavedAudio() {
        val tempFile = pendingSaveFile ?: return
        pendingSaveFile = null
        if (!tempFile.exists()) {
            Toast.makeText(this, "فشل إنشاء الملف الصوتي", Toast.LENGTH_SHORT).show()
            return
        }

        val fileName = "voice_${System.currentTimeMillis()}.wav"
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                    put(MediaStore.Downloads.MIME_TYPE, "audio/wav")
                    put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/MyVoiceApp")
                }
                val uri = contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                if (uri != null) {
                    contentResolver.openOutputStream(uri)?.use { out ->
                        FileInputStream(tempFile).use { input -> input.copyTo(out) }
                    }
                    tempFile.delete()
                    statusText.text = "تم الحفظ في التنزيلات: Downloads/MyVoiceApp/$fileName"
                    Toast.makeText(this, "تم حفظ الصوت في مجلد التنزيلات!", Toast.LENGTH_LONG).show()
                    return
                }
            }
            val destDir = getExternalFilesDir(Environment.DIRECTORY_MUSIC) ?: filesDir
            val destFile = File(destDir, fileName)
            FileInputStream(tempFile).use { input ->
                FileOutputStream(destFile).use { out -> input.copyTo(out) }
            }
            tempFile.delete()
            statusText.text = "تم الحفظ: ${destFile.absolutePath}"
            Toast.makeText(this, "تم حفظ الملف الصوتي!", Toast.LENGTH_LONG).show()
        } catch (e: Exception) {
            statusText.text = "خطأ أثناء الحفظ: ${e.message}"
        }
    }

    private fun openTtsSettings() {
        try {
            startActivity(Intent("com.android.settings.TTS_SETTINGS"))
        } catch (_: Exception) {
            Toast.makeText(this, "افتح إعدادات الهاتف > إمكانية الوصول > تحويل النص إلى كلام", Toast.LENGTH_LONG).show()
        }
    }

    private fun makeCard(): MaterialCardView = MaterialCardView(this).apply {
        radius = dp(12).toFloat()
        cardElevation = dp(2).toFloat()
        setCardBackgroundColor(Color.WHITE)
    }

    private fun wrapCardContent(view: View): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(12), dp(12), dp(12), dp(12))
        addView(view)
    }

    private fun sectionLabel(label: String): TextView = TextView(this).apply {
        text = label
        textSize = 14f
        setTypeface(null, Typeface.BOLD)
        setTextColor(Color.parseColor("#2B2F36"))
    }

    private fun cardParams(): LinearLayout.LayoutParams = LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT,
        LinearLayout.LayoutParams.WRAP_CONTENT
    ).apply { bottomMargin = dp(12) }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    override fun onDestroy() {
        tts?.stop()
        tts?.shutdown()
        super.onDestroy()
    }
}
