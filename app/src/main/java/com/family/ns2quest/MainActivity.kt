package com.family.ns2quest

import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.media.AudioManager
import android.media.ToneGenerator
import android.media.tv.TvContract
import android.media.tv.TvInputInfo
import android.media.tv.TvInputManager
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.speech.tts.TextToSpeech
import android.view.Gravity
import android.view.View
import android.view.animation.OvershootInterpolator
import android.widget.*
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import java.util.Locale

class MainActivity : AppCompatActivity(), TextToSpeech.OnInitListener {

    // ==========================================
    // 家長密碼（雲端參數可由 GitHub questions.json 動態覆蓋）
    // ==========================================
    private val PARENT_PIN = "924"
    // ==========================================

    private var minutesPerQuestion = 2
    private var maxQuestions = 20
    private var bufferMinutes = 3
    private var speechRate = 0.88f

    private lateinit var tts: TextToSpeech
    private var ttsReady = false
    private var pendingSpeechWord: String? = null
    private val handler = Handler(Looper.getMainLooper())
    private var toneGen: ToneGenerator? = null

    private var currentQuestion: QuizQuestion? = null
    private var correctCount = 0
    private var comboStreak = 0
    private var isCooldown = false

    // UI 元件
    private lateinit var rootLayout: LinearLayout
    private lateinit var titleText: TextView
    private lateinit var cloudStatusBadge: TextView
    private lateinit var comboText: TextView
    private lateinit var heroRankText: TextView
    private lateinit var scoreFormulaText: TextView
    private lateinit var energyFillView: View
    private lateinit var energyEmptyView: View
    private lateinit var quizContainer: LinearLayout
    private lateinit var categoryBadgeText: TextView
    private lateinit var revengeBadgeText: TextView
    private lateinit var meaningText: TextView
    private lateinit var hintBtn: Button
    private lateinit var feedbackBannerText: TextView
    private val optionButtons = mutableListOf<Button>()
    private lateinit var maxReachedText: TextView

    private lateinit var settleBtn: Button
    private lateinit var resetBtn: Button

    private val prefs by lazy { getSharedPreferences("ns2_quest_v2_prefs", Context.MODE_PRIVATE) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val initialCfg = QuestionBank.initFromCache(this)
        applyQuestConfig(initialCfg)

        tts = TextToSpeech(this, this)
        initToneGenerator()

        correctCount = prefs.getInt("saved_correct_count", 0)

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                Toast.makeText(this@MainActivity, "完成英語挑戰並按「結算」即可開啟 NS2！", Toast.LENGTH_SHORT).show()
            }
        })

        buildUI()
        cloudStatusBadge.text = initialCfg.sourceLabel
        loadNextQuestion()
        updateScoreDisplay()

        triggerCloudSync(silent = true)
    }

    private fun initToneGenerator() {
        try {
            toneGen = ToneGenerator(AudioManager.STREAM_MUSIC, 85)
        } catch (_: Exception) {
            toneGen = null
        }
    }

    private fun playGameSfx(type: String) {
        try {
            when (type) {
                "combo" -> toneGen?.startTone(ToneGenerator.TONE_CDMA_CONFIRM, 260)
                "correct" -> toneGen?.startTone(ToneGenerator.TONE_PROP_BEEP2, 180)
                "wrong" -> toneGen?.startTone(ToneGenerator.TONE_PROP_NACK, 240)
            }
        } catch (_: Exception) {}
    }

    private fun applyQuestConfig(cfg: QuestConfig) {
        minutesPerQuestion = cfg.minutesPerQuestion
        maxQuestions = cfg.maxQuestions
        bufferMinutes = cfg.bufferMinutes
        speechRate = cfg.speechRate
        if (ttsReady) {
            tts.setSpeechRate(speechRate)
        }
    }

    private fun triggerCloudSync(silent: Boolean) {
        cloudStatusBadge.text = "🔄 同步雲端題庫中..."
        Thread {
            val (success, cfg) = QuestionBank.syncFromCloud(this)
            runOnUiThread {
                applyQuestConfig(cfg)
                cloudStatusBadge.text = cfg.sourceLabel
                updateScoreDisplay()
                if (success) {
                    if (correctCount == 0 && !isCooldown) {
                        loadNextQuestion()
                    }
                    if (!silent) {
                        Toast.makeText(this, "✅ 雲端同步成功！共載入 ${cfg.totalCount} 題", Toast.LENGTH_LONG).show()
                    }
                } else if (!silent) {
                    Toast.makeText(this, "⚠️ 無法連線至 GitHub，維持使用 ${cfg.sourceLabel}", Toast.LENGTH_LONG).show()
                }
            }
        }.start()
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent?.getBooleanExtra("TIME_UP", false) == true) {
            correctCount = 0
            comboStreak = 0
            prefs.edit().putInt("saved_correct_count", 0).apply()
            loadNextQuestion()
            updateScoreDisplay()
        }
    }

    override fun onResume() {
        super.onResume()
        correctCount = prefs.getInt("saved_correct_count", 0)
        updateScoreDisplay()
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            tts.language = Locale.US
            tts.setSpeechRate(speechRate)
            ttsReady = true
            pendingSpeechWord?.let { word ->
                pendingSpeechWord = null
                tts.speak(word, TextToSpeech.QUEUE_FLUSH, null, "word_tts_retry")
            }
        }
    }

    private fun buildUI() {
        rootLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setBackgroundColor(Color.parseColor("#090E1A"))
            setPadding(48, 20, 48, 20)
        }

        // 1. 頂部勇者冒險標題列
        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }

        titleText = TextView(this).apply {
            text = "⚔️ NS2 勇者英語試煉"
            textSize = 22f
            setTextColor(Color.parseColor("#38BDF8"))
            typeface = Typeface.DEFAULT_BOLD
        }

        cloudStatusBadge = TextView(this).apply {
            textSize = 13f
            setTextColor(Color.parseColor("#7DD3FC"))
            background = createPillBg("#0F2942", "#0284C7", 14f)
            setPadding(16, 6, 16, 6)
        }

        val leftSpacer = View(this).apply {
            layoutParams = LinearLayout.LayoutParams(0, 1, 1f)
        }

        comboText = TextView(this).apply {
            textSize = 16f
            setTextColor(Color.WHITE)
            typeface = Typeface.DEFAULT_BOLD
            background = createPillBg("#C2410C", "#FB923C", 16f)
            setPadding(18, 6, 18, 6)
            visibility = View.GONE
        }

        val restartAppBtn = Button(this).apply {
            text = "🔄 重啟程式"
            textSize = 14f
            setTextColor(Color.parseColor("#E0F2FE"))
            background = createFocusableBg("#0F2942", "#0284C7", "#FACC15", 16f)
            setPadding(20, 8, 20, 8)
            isFocusable = true
            setOnClickListener { restartApp() }
        }

        val parentBtn = Button(this).apply {
            text = "⚙️ 家長選單"
            textSize = 14f
            setTextColor(Color.parseColor("#CBD5E1"))
            background = createFocusableBg("#1E293B", "#334155", "#FACC15", 16f)
            setPadding(20, 8, 20, 8)
            isFocusable = true
            setOnClickListener { showTvPinDialog("家長控制選單") { showParentMenu() } }
        }

        topBar.addView(titleText)
        topBar.addView(cloudStatusBadge, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { leftMargin = 14 })
        topBar.addView(leftSpacer)
        topBar.addView(comboText, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { rightMargin = 14 })
        topBar.addView(restartAppBtn, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { rightMargin = 12 })
        topBar.addView(parentBtn)
        rootLayout.addView(topBar)

        if (!Settings.canDrawOverlays(this)) {
            val permBtn = Button(this).apply {
                text = "⚠️ 首次設定：點此開啟「顯示在其他應用程式上層」權限（時間到自動切回必備）"
                textSize = 14f
                setTextColor(Color.BLACK)
                background = createFocusableBg("#FACC15", "#FEF08A", "#FFFFFF", 16f)
                setPadding(22, 8, 22, 8)
                setOnClickListener {
                    startActivity(
                        Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))
                    )
                }
            }
            rootLayout.addView(permBtn, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = 8 })
        }

        // 2. 勇者階級與能量蓄力槽 HUD
        val hudCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#13203B"))
                cornerRadius = 20f
                setStroke(2, Color.parseColor("#2563EB"))
            }
            setPadding(28, 12, 28, 14)
        }

        val hudTopRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }

        heroRankText = TextView(this).apply {
            textSize = 18f
            setTextColor(Color.parseColor("#38BDF8"))
            typeface = Typeface.DEFAULT_BOLD
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }

        scoreFormulaText = TextView(this).apply {
            textSize = 21f
            setTextColor(Color.parseColor("#FACC15"))
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.END
        }

        hudTopRow.addView(heroRankText)
        hudTopRow.addView(scoreFormulaText)
        hudCard.addView(hudTopRow)

        val barTrack = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#090E1A"))
                cornerRadius = 10f
                setStroke(2, Color.parseColor("#334155"))
            }
            setPadding(3, 3, 3, 3)
        }

        energyFillView = View(this).apply {
            background = GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT,
                intArrayOf(Color.parseColor("#06B6D4"), Color.parseColor("#3B82F6"), Color.parseColor("#FACC15"))
            ).apply {
                cornerRadius = 8f
            }
            layoutParams = LinearLayout.LayoutParams(0, 14, 0f)
        }

        energyEmptyView = View(this).apply {
            layoutParams = LinearLayout.LayoutParams(0, 14, 1f)
        }

        barTrack.addView(energyFillView)
        barTrack.addView(energyEmptyView)
        hudCard.addView(barTrack, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = 8 })

        rootLayout.addView(hudCard, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = 10; bottomMargin = 10 })

        // 3. 中央任務卷軸答題區
        quizContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#111A2E"))
                cornerRadius = 24f
                setStroke(2, Color.parseColor("#1E3A8A"))
            }
            setPadding(32, 14, 32, 18)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        }

        val badgeRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }

        categoryBadgeText = TextView(this).apply {
            textSize = 15f
            setTextColor(Color.parseColor("#A5B4FC"))
            typeface = Typeface.DEFAULT_BOLD
            background = createPillBg("#1E1B4B", "#6366F1", 16f)
            setPadding(20, 6, 20, 6)
        }

        revengeBadgeText = TextView(this).apply {
            text = "⚡ 錯題復仇戰"
            textSize = 15f
            setTextColor(Color.parseColor("#FECACA"))
            typeface = Typeface.DEFAULT_BOLD
            background = createPillBg("#7F1D1D", "#EF4444", 16f)
            setPadding(18, 6, 18, 6)
            visibility = View.GONE
        }

        badgeRow.addView(categoryBadgeText)
        badgeRow.addView(revengeBadgeText, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { leftMargin = 12 })
        quizContainer.addView(badgeRow)

        meaningText = TextView(this).apply {
            textSize = 30f
            setTextColor(Color.WHITE)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setLineSpacing(6f, 1.08f)
            setPadding(12, 10, 12, 10)
        }
        quizContainer.addView(meaningText)

        hintBtn = Button(this).apply {
            text = "🔊 聽單字發音提示"
            textSize = 16f
            setTextColor(Color.parseColor("#E0F2FE"))
            background = createFocusableBg("#0369A1", "#0284C7", "#FACC15", 18f)
            setPadding(30, 8, 30, 8)
            isFocusable = true
            setOnClickListener {
                currentQuestion?.let { q ->
                    val audioToSpeak = if (q.mode == "listening" || q.mode == "phonics") {
                        q.speechPrompt
                    } else {
                        q.correctWord
                    }
                    speakWord(audioToSpeak)
                }
            }
        }
        quizContainer.addView(hintBtn, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = 8 })

        feedbackBannerText = TextView(this).apply {
            text = "✨ 選擇正確英文選項，為 NS2 注入遊玩能量！"
            textSize = 16f
            setTextColor(Color.parseColor("#94A3B8"))
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setPadding(24, 6, 24, 6)
        }
        quizContainer.addView(feedbackBannerText, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = 12 })

        val optionsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }

        optionButtons.clear()
        for (i in 0 until 3) {
            val btn = Button(this).apply {
                textSize = 24f
                isAllCaps = false
                maxLines = 2
                setTextColor(Color.WHITE)
                typeface = Typeface.DEFAULT_BOLD
                background = createFocusableBg("#1E293B", "#1D4ED8", "#FACC15", 22f)
                setPadding(18, 24, 18, 24)
                isFocusable = true
                setOnClickListener { onOptionSelected(i) }
                setOnFocusChangeListener { v, hasFocus ->
                    v.animate()
                        .scaleX(if (hasFocus) 1.04f else 1.0f)
                        .scaleY(if (hasFocus) 1.04f else 1.0f)
                        .setDuration(140)
                        .start()
                }
            }
            val params = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f).apply {
                setMargins(12, 0, 12, 0)
            }
            optionsRow.addView(btn, params)
            optionButtons.add(btn)
        }
        quizContainer.addView(optionsRow)

        maxReachedText = TextView(this).apply {
            textSize = 26f
            setTextColor(Color.parseColor("#4ADE80"))
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#064E3B"))
                cornerRadius = 24f
                setStroke(3, Color.parseColor("#10B981"))
            }
            setPadding(32, 32, 32, 32)
            visibility = View.GONE
        }

        rootLayout.addView(quizContainer)
        rootLayout.addView(maxReachedText, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            0,
            1f
        ))

        // 4. 底部操作列
        val bottomBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = 12 }
        }

        settleBtn = Button(this).apply {
            textSize = 20f
            setTextColor(Color.WHITE)
            typeface = Typeface.DEFAULT_BOLD
            setPadding(36, 18, 36, 18)
            isFocusable = true
            setOnClickListener { handleSettleAndPlay() }
        }

        val spacer = View(this).apply {
            layoutParams = LinearLayout.LayoutParams(0, 1, 1f)
        }

        resetBtn = Button(this).apply {
            text = "🔄 重置下一輪"
            textSize = 16f
            setTextColor(Color.parseColor("#FCA5A5"))
            background = createFocusableBg("#3F1D24", "#7F1D1D", "#FACC15", 18f)
            setPadding(24, 18, 24, 18)
            isFocusable = true
            setOnClickListener {
                showTvPinDialog("輸入家長密碼以重置下一輪") {
                    resetRound()
                }
            }
        }

        bottomBar.addView(settleBtn)
        bottomBar.addView(spacer)
        bottomBar.addView(resetBtn)
        rootLayout.addView(bottomBar)

        setContentView(rootLayout)
    }

    private fun loadNextQuestion() {
        if (correctCount >= maxQuestions) return
        currentQuestion = QuestionBank.nextRandomQuestion(this)
        val q = currentQuestion!!
        // 👉 新增這 2 行：進入新題目時清除上一題的綠色提示與底框
        feedbackBannerText.text = ""
        feedbackBannerText.background = null
        
        revengeBadgeText.visibility = if (q.isRevenge) View.VISIBLE else View.GONE

        when (q.mode) {
            "listening" -> {
                categoryBadgeText.text = "🎧 ${q.category}"
                categoryBadgeText.setTextColor(Color.parseColor("#F9A8D4"))
                categoryBadgeText.background = createPillBg("#831843", "#EC4899", 16f)

                meaningText.text = q.meaning
                meaningText.textSize = 28f
                meaningText.setTextColor(Color.parseColor("#FBCFE8"))
                hintBtn.text = "🔊 再聽一次英文問題"

                handler.postDelayed({ speakWord(q.speechPrompt) }, 260L)
            }
            "phonics" -> {
                categoryBadgeText.text = "🔤 ${q.category}"
                categoryBadgeText.setTextColor(Color.parseColor("#67E8F9"))
                categoryBadgeText.background = createPillBg("#164E63", "#06B6D4", 16f)

                meaningText.text = q.meaning
                meaningText.textSize = 28f
                meaningText.setTextColor(Color.parseColor("#CFFAFE"))
                hintBtn.text = "🔊 再聽一次單字發音"

                handler.postDelayed({ speakWord(q.speechPrompt) }, 260L)
            }
            "cloze" -> {
                categoryBadgeText.text = "📝 ${q.category}"
                categoryBadgeText.setTextColor(Color.parseColor("#6EE7B7"))
                categoryBadgeText.background = createPillBg("#064E3B", "#10B981", 16f)

                meaningText.text = q.meaning
                meaningText.textSize = if (q.meaning.length > 42) 25f else 28f
                meaningText.setTextColor(Color.WHITE)
                hintBtn.text = "🔊 聽空格單字發音提示"
            }
            else -> {
                categoryBadgeText.text = "✨ ${q.category}"
                categoryBadgeText.setTextColor(Color.parseColor("#93C5FD"))
                categoryBadgeText.background = createPillBg("#1E3A8A", "#3B82F6", 16f)

                meaningText.text = "「 ${q.meaning} 」"
                meaningText.textSize = 34f
                meaningText.setTextColor(Color.WHITE)
                hintBtn.text = "🔊 聽單字發音提示"
            }
        }

        val maxOptLen = q.options.maxOfOrNull { it.length } ?: 6
        val dynamicBtnTextSize = when {
            maxOptLen >= 18 -> 19f
            maxOptLen >= 12 -> 22f
            else -> 26f
        }

        val labels = listOf("A", "B", "C")
        q.options.forEachIndexed { index, word ->
            optionButtons[index].text = "${labels[index]}. $word"
            optionButtons[index].textSize = dynamicBtnTextSize
            optionButtons[index].background = createFocusableBg("#1E293B", "#1D4ED8", "#FACC15", 22f)
            optionButtons[index].isEnabled = true
        }
        isCooldown = false
        optionButtons[0].requestFocus()
    }

    private fun showFeedbackBanner(msg: String, textColorHex: String, bgColorHex: String) {
        feedbackBannerText.text = msg
        feedbackBannerText.setTextColor(Color.parseColor(textColorHex))
        feedbackBannerText.background = createPillBg(bgColorHex, textColorHex, 16f)
        feedbackBannerText.scaleX = 0.85f
        feedbackBannerText.scaleY = 0.85f
        feedbackBannerText.animate()
            .scaleX(1.0f)
            .scaleY(1.0f)
            .setDuration(220)
            .setInterpolator(OvershootInterpolator())
            .start()
    }

    private fun onOptionSelected(selectedIndex: Int) {
        if (isCooldown || correctCount >= maxQuestions) return
        val q = currentQuestion ?: return

        if (selectedIndex == q.correctIndex) {
            val postAnswerSpeech = q.fullSentence.ifEmpty { q.correctWord }
            speakWord(postAnswerSpeech)
            QuestionBank.recordCorrectWord(this, q.correctWord)

            correctCount++
            comboStreak++
            prefs.edit().putInt("saved_correct_count", correctCount).apply()

            if (comboStreak >= 3) {
                playGameSfx("combo")
            } else {
                playGameSfx("correct")
            }

            isCooldown = true
            optionButtons[selectedIndex].background = createFocusableBg("#059669", "#10B981", "#FACC15", 22f)
            optionButtons.forEach { it.isEnabled = false }

            val bannerMsg = when {
                q.mode == "cloze" -> "🗣️ 整句朗讀：「${q.fullSentence}」（+$minutesPerQuestion 分鐘）"
                q.mode == "listening" -> "🎧 聽力答對！「${q.correctWord}」（+$minutesPerQuestion 分鐘）"
                q.isRevenge -> "🔥 復仇成功！「${q.correctWord}」已征服（+$minutesPerQuestion 分鐘）"
                comboStreak >= 3 -> "⚡ $comboStreak 連勝！「${q.correctWord}」答對（+$minutesPerQuestion 分鐘）"
                else -> "✅ 答對啦！「${q.correctWord}」（+$minutesPerQuestion 分鐘能量）"
            }
            showFeedbackBanner(bannerMsg, "#6EE7B7", "#064E3B")
            updateScoreDisplay()

            // 若答對後朗讀完整英文句子，預留 1.85 秒讓語音唸完再切下一題
            val nextDelay = if (q.mode == "cloze" && q.fullSentence.contains(" ")) 1850L else 620L
            handler.postDelayed({
                if (correctCount >= maxQuestions) {
                    isCooldown = false
                    settleBtn.requestFocus()
                } else {
                    loadNextQuestion()
                }
            }, nextDelay)
        } else {
            comboStreak = 0
            updateScoreDisplay()
            isCooldown = true
            playGameSfx("wrong")

            val replayAudio = if (q.mode == "listening" || q.mode == "phonics") {
                q.speechPrompt
            } else {
                q.correctWord
            }
            speakWord(replayAudio)

            QuestionBank.findVocabItemByWord(q.correctWord)?.let {
                QuestionBank.recordWrongWord(this, it)
            }

            showFeedbackBanner("💥 差一點點！仔細聽發音提示（1.5 秒後再試一次）", "#FCA5A5", "#7F1D1D")

            val wrongBtn = optionButtons[selectedIndex]
            wrongBtn.background = createFocusableBg("#7F1D1D", "#991B1B", "#EF4444", 22f)
            wrongBtn.animate()
                .translationX(14f)
                .setDuration(60)
                .withEndAction {
                    wrongBtn.animate().translationX(-14f).setDuration(60).withEndAction {
                        wrongBtn.animate().translationX(0f).setDuration(60).start()
                    }.start()
                }.start()

            optionButtons.forEach { it.isEnabled = false }

            handler.postDelayed({
                isCooldown = false
                optionButtons.forEachIndexed { idx, btn ->
                    btn.isEnabled = true
                    btn.background = createFocusableBg("#1E293B", "#1D4ED8", "#FACC15", 22f)
                    if (idx == selectedIndex) btn.requestFocus()
                }
            }, 1500L)
        }
    }

    private fun updateScoreDisplay() {
        val earnedMinutes = correctCount * minutesPerQuestion
        val maxMinutes = maxQuestions * minutesPerQuestion
        scoreFormulaText.text = "已破關 $correctCount / $maxQuestions 題  ×  $minutesPerQuestion 分鐘  ＝  ⚡ 累積 $earnedMinutes 分鐘"

        val ratio = if (maxQuestions > 0) correctCount.toFloat() / maxQuestions.toFloat() else 0f
        heroRankText.text = when {
            correctCount >= maxQuestions -> "🏆 傳說勇者・能量全滿！"
            ratio >= 0.75f -> "👑 鑽石大師・即將集滿"
            ratio >= 0.50f -> "🔥 黃金戰士・火力全開"
            ratio >= 0.25f -> "🛡️ 銀牌騎士・漸入佳境"
            correctCount > 0 -> "⚔️ 銅牌劍士・蓄力開戰"
            else -> "🌱 見習勇者・準備出發"
        }

        val fillWeight = ratio.coerceIn(0f, 1f)
        val emptyWeight = (1f - fillWeight).coerceAtLeast(0.001f)
        (energyFillView.layoutParams as LinearLayout.LayoutParams).weight = fillWeight
        (energyEmptyView.layoutParams as LinearLayout.LayoutParams).weight = emptyWeight
        energyFillView.requestLayout()
        energyEmptyView.requestLayout()

        if (comboStreak >= 2) {
            comboText.visibility = View.VISIBLE
            comboText.text = "🔥 x$comboStreak COMBO!"
        } else {
            comboText.visibility = View.GONE
        }

        if (correctCount >= maxQuestions) {
            quizContainer.visibility = View.GONE
            maxReachedText.visibility = View.VISIBLE
            maxReachedText.text = "🏆 太神啦！已達成單輪最高 $maxQuestions 題挑戰（累積 $maxMinutes 分鐘）！\n請按下方綠色「結算並前往 NS2」開始遊玩！"
        } else {
            quizContainer.visibility = View.VISIBLE
            maxReachedText.visibility = View.GONE
        }

        if (correctCount > 0) {
            settleBtn.text = "🎮 結算並前往 NS2（啟動 $earnedMinutes 分鐘）"
            settleBtn.background = createFocusableBg("#059669", "#10B981", "#FACC15", 20f)
        } else {
            settleBtn.text = "🎮 結算並前往 NS2（目前 0 分鐘）"
            settleBtn.background = createFocusableBg("#334155", "#475569", "#94A3B8", 20f)
        }
    }

    private fun handleSettleAndPlay() {
        if (correctCount <= 0) {
            Toast.makeText(this, "目前累積 0 分鐘，請先答對至少 1 題再結算喔！", Toast.LENGTH_SHORT).show()
            optionButtons[0].requestFocus()
            return
        }

        val displayMinutes = correctCount * minutesPerQuestion
        val actualMinutes = displayMinutes + bufferMinutes

        correctCount = 0
        comboStreak = 0
        prefs.edit().putInt("saved_correct_count", 0).apply()
        feedbackBannerText.text = "✨ 選擇正確英文選項，為 NS2 注入遊玩能量！"
        feedbackBannerText.setTextColor(Color.parseColor("#94A3B8"))
        feedbackBannerText.background = null
        loadNextQuestion()
        updateScoreDisplay()

        launchHdmi1WithTimer(displayMinutes, actualMinutes)
    }

    private fun launchHdmi1WithTimer(displayMinutes: Int, actualMinutes: Int) {
        speakWord("Mission complete! Unlocking Switch for $displayMinutes minutes.")
        Toast.makeText(this, "🚀 結算成功！開放 $displayMinutes 分鐘（含 $bufferMinutes 分鐘連線緩衝）", Toast.LENGTH_LONG).show()

        val serviceIntent = Intent(this, TimerService::class.java).apply {
            putExtra(TimerService.EXTRA_DISPLAY_MINUTES, displayMinutes)
            putExtra(TimerService.EXTRA_ACTUAL_MINUTES, actualMinutes)
        }
        startForegroundService(serviceIntent)

        switchToHdmi1()
    }

    private fun resetRound() {
        stopService(Intent(this, TimerService::class.java))
        correctCount = 0
        comboStreak = 0
        prefs.edit().putInt("saved_correct_count", 0).apply()
        feedbackBannerText.text = "✨ 選擇正確英文選項，為 NS2 注入遊玩能量！"
        feedbackBannerText.setTextColor(Color.parseColor("#94A3B8"))
        feedbackBannerText.background = null
        loadNextQuestion()
        updateScoreDisplay()
        Toast.makeText(this, "🔄 已重置！新一輪挑戰開始！", Toast.LENGTH_SHORT).show()
    }

    private fun restartApp() {
        Toast.makeText(this, "🔄 正在重新啟動程式與語音引擎...", Toast.LENGTH_SHORT).show()
        try {
            tts.stop()
            tts.shutdown()
        } catch (_: Exception) {}

        val launchIntent = packageManager.getLaunchIntentForPackage(packageName)?.apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        }
        if (launchIntent != null) {
            startActivity(launchIntent)
        }
        finishAffinity()
        android.os.Process.killProcess(android.os.Process.myPid())
    }

    private fun switchToHdmi1() {
        try {
            val tvInputManager = getSystemService(Context.TV_INPUT_SERVICE) as TvInputManager
            val inputs = tvInputManager.tvInputList

            val hdmi1 = inputs.firstOrNull { info ->
                info.type == TvInputInfo.TYPE_HDMI &&
                        (info.loadLabel(this).toString().contains("1") ||
                                info.id.contains("HDMI1", ignoreCase = true) ||
                                info.id.contains("HW2", ignoreCase = true))
            } ?: inputs.firstOrNull { it.type == TvInputInfo.TYPE_HDMI }

            if (hdmi1 != null) {
                val uri = TvContract.buildChannelUriForPassthroughInput(hdmi1.id)
                val hdmiIntent = Intent(Intent.ACTION_VIEW, uri).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                startActivity(hdmiIntent)
            } else {
                Toast.makeText(this, "找不到 HDMI 1 訊號源，請確認 NS2 已接上", Toast.LENGTH_LONG).show()
            }
        } catch (e: Exception) {
            Toast.makeText(this, "切換 HDMI 發生錯誤：${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    private fun speakWord(word: String) {
        if (!ttsReady) {
            pendingSpeechWord = word
            reinitTts()
            return
        }
        val result = tts.speak(word, TextToSpeech.QUEUE_FLUSH, null, "word_tts")
        if (result == TextToSpeech.ERROR) {
            ttsReady = false
            pendingSpeechWord = word
            reinitTts()
        }
    }

    private fun reinitTts() {
        try {
            tts.stop()
            tts.shutdown()
        } catch (_: Exception) {}
        tts = TextToSpeech(this, this)
    }

    private fun showTvPinDialog(title: String, onSuccess: () -> Unit) {
        var enteredPin = ""
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(36, 24, 36, 24)
            setBackgroundColor(Color.parseColor("#1E293B"))
        }

        val pinDisplay = TextView(this).apply {
            text = "請輸入家長密碼：_ _ _"
            textSize = 22f
            setTextColor(Color.parseColor("#FACC15"))
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, 20)
        }
        container.addView(pinDisplay)

        val dialog = AlertDialog.Builder(this)
            .setTitle(title)
            .setView(container)
            .setNegativeButton("取消", null)
            .create()

        val grid = GridLayout(this).apply {
            columnCount = 6
            rowCount = 2
        }

        val keys = listOf("1", "2", "3", "4", "5", "清除", "6", "7", "8", "9", "0", "確認")
        keys.forEach { key ->
            val btn = Button(this).apply {
                text = key
                textSize = 18f
                setTextColor(Color.WHITE)
                background = createFocusableBg("#334155", "#2563EB", "#FACC15", 16f)
                setOnClickListener {
                    when (key) {
                        "清除" -> {
                            enteredPin = ""
                            pinDisplay.text = "請輸入家長密碼：_ _ _"
                        }
                        "確認" -> {
                            if (enteredPin == PARENT_PIN) {
                                dialog.dismiss()
                                onSuccess()
                            } else {
                                Toast.makeText(this@MainActivity, "密碼錯誤！", Toast.LENGTH_SHORT).show()
                                enteredPin = ""
                                pinDisplay.text = "密碼錯誤，請重試"
                            }
                        }
                        else -> {
                            if (enteredPin.length < 4) {
                                enteredPin += key
                                pinDisplay.text = "已輸入：" + "*".repeat(enteredPin.length)
                                if (enteredPin == PARENT_PIN) {
                                    dialog.dismiss()
                                    onSuccess()
                                }
                            }
                        }
                    }
                }
            }
            val params = GridLayout.LayoutParams().apply {
                width = 110
                height = 80
                setMargins(6, 6, 6, 6)
            }
            grid.addView(btn, params)
        }

        container.addView(grid)
        dialog.show()
    }

    private fun showParentMenu() {
        val wrongCount = QuestionBank.getWrongWordCount(this)
        val actions = arrayOf(
            "🔄 立即同步雲端題庫（重新抓取 GitHub）",
            "⚡ 立即獎勵 15 分鐘（直接切 HDMI 1）",
            "🧪 測試切換至 HDMI 1（不計時）",
            "⏭️ 跳過目前這道題目",
            "🧹 清除錯題復仇紀錄（目前累積 $wrongCount 字）"
        )
        AlertDialog.Builder(this)
            .setTitle("家長控制選單")
            .setItems(actions) { _, which ->
                when (which) {
                    0 -> triggerCloudSync(silent = false)
                    1 -> launchHdmi1WithTimer(15, 15 + bufferMinutes)
                    2 -> switchToHdmi1()
                    3 -> loadNextQuestion()
                    4 -> {
                        QuestionBank.clearWrongWords(this)
                        Toast.makeText(this, "🧹 已清除所有錯題復仇紀錄！", Toast.LENGTH_SHORT).show()
                    }
                }
            }
            .show()
    }

    private fun createPillBg(bgHex: String, strokeHex: String, radius: Float): GradientDrawable {
        return GradientDrawable().apply {
            setColor(Color.parseColor(bgHex))
            cornerRadius = radius
            setStroke(2, Color.parseColor(strokeHex))
        }
    }

    private fun createFocusableBg(
        normalHex: String,
        focusedHex: String,
        strokeHex: String,
        radius: Float = 20f
    ): StateListDrawable {
        val focused = GradientDrawable().apply {
            setColor(Color.parseColor(focusedHex))
            cornerRadius = radius
            setStroke(6, Color.parseColor(strokeHex))
        }
        val normal = GradientDrawable().apply {
            setColor(Color.parseColor(normalHex))
            cornerRadius = radius
            setStroke(2, Color.parseColor("#475569"))
        }
        return StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_focused), focused)
            addState(intArrayOf(), normal)
        }
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        try {
            toneGen?.release()
        } catch (_: Exception) {}
        try {
            tts.stop()
            tts.shutdown()
        } catch (_: Exception) {}
        super.onDestroy()
    }
}
