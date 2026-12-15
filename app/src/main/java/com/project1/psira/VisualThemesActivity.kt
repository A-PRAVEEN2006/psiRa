package com.project1.psira

import android.app.Activity
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.Button
import android.widget.EditText
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import com.project1.psira.DynamicThemeEngine.AccentPreset
import com.project1.psira.DynamicThemeEngine.BaseMode
import com.project1.psira.DynamicThemeEngine.BubbleStyle
import com.project1.psira.DynamicThemeEngine.ThemePalette

class VisualThemesActivity : BaseActivity() {

    private lateinit var rootLayout: View
    private lateinit var btnBack: ImageButton
    private lateinit var tvScreenTitle: TextView
    private lateinit var tvScreenSubtitle: TextView

    // Live Preview Card
    private lateinit var cardLivePreview: LinearLayout
    private lateinit var viewPreviewOnlineDot: View
    private lateinit var tvPreviewHeader: TextView
    private lateinit var tvPreviewModeBadge: TextView
    private lateinit var layoutPreviewReceivedBubble: LinearLayout
    private lateinit var tvPreviewReceivedText: TextView
    private lateinit var tvPreviewReceivedTime: TextView
    private lateinit var layoutPreviewSentBubble: LinearLayout
    private lateinit var tvPreviewSentText: TextView
    private lateinit var tvPreviewSentTime: TextView
    private lateinit var btnPreviewCta: Button

    // Section Headers
    private lateinit var tvSectionBaseMode: TextView
    private lateinit var tvSectionAccent: TextView
    private lateinit var tvSectionBubble: TextView

    // Base Mode Cards
    private lateinit var cardModeLight: LinearLayout
    private lateinit var tvModeLightTitle: TextView
    private lateinit var tvModeLightSub: TextView
    private lateinit var cardModeDark: LinearLayout
    private lateinit var tvModeDarkTitle: TextView
    private lateinit var tvModeDarkSub: TextView
    private lateinit var cardModeAmoled: LinearLayout
    private lateinit var tvModeAmoledTitle: TextView
    private lateinit var tvModeAmoledSub: TextView

    // Accent Preset Cards
    private lateinit var accentCards: Map<AccentPreset, Triple<LinearLayout, View, TextView>>
    private lateinit var cardAccentCustom: LinearLayout
    private lateinit var dotAccentCustom: View
    private lateinit var tvAccentCustomTitle: TextView
    private lateinit var etCustomHex: EditText
    private lateinit var btnApplyCustomHex: TextView
    private lateinit var btnColorWheel: TextView

    // Bubble Style Cards
    private lateinit var cardBubbleRounded: LinearLayout
    private lateinit var viewBubblePreviewRounded: View
    private lateinit var tvBubbleRoundedTitle: TextView
    private lateinit var tvBubbleRoundedSub: TextView

    private lateinit var cardBubbleTactical: LinearLayout
    private lateinit var viewBubblePreviewTactical: View
    private lateinit var tvBubbleTacticalTitle: TextView
    private lateinit var tvBubbleTacticalSub: TextView

    private lateinit var cardBubbleMinimal: LinearLayout
    private lateinit var viewBubblePreviewMinimal: View
    private lateinit var tvBubbleMinimalTitle: TextView
    private lateinit var tvBubbleMinimalSub: TextView

    // Footer
    private lateinit var footerApplyBar: LinearLayout
    private lateinit var btnApplyTheme: Button

    private var selectedBaseMode = BaseMode.DARK
    private var selectedAccent = AccentPreset.MIDNIGHT
    private var customHex = "#00E5FF"
    private var selectedBubbleStyle = BubbleStyle.ROUNDED
    private var isUpdatingHexField = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ScreenSecurityHelper.apply(this)
        setContentView(R.layout.activity_visual_themes)

        loadState()
        bindViews()
        setupListeners()
        renderPreviewAndControls()
    }

    private fun loadState() {
        selectedBaseMode = DynamicThemeEngine.getBaseMode(this)
        selectedAccent = DynamicThemeEngine.getAccentPreset(this)
        customHex = DynamicThemeEngine.getCustomHex(this)
        selectedBubbleStyle = DynamicThemeEngine.getBubbleStyle(this)
    }

    private fun bindViews() {
        rootLayout = findViewById(R.id.rootAppearanceLayout)
        btnBack = findViewById(R.id.btnBack)
        tvScreenTitle = findViewById(R.id.tvScreenTitle)
        tvScreenSubtitle = findViewById(R.id.tvScreenSubtitle)

        cardLivePreview = findViewById(R.id.cardLivePreview)
        viewPreviewOnlineDot = findViewById(R.id.viewPreviewOnlineDot)
        tvPreviewHeader = findViewById(R.id.tvPreviewHeader)
        tvPreviewModeBadge = findViewById(R.id.tvPreviewModeBadge)
        layoutPreviewReceivedBubble = findViewById(R.id.layoutPreviewReceivedBubble)
        tvPreviewReceivedText = findViewById(R.id.tvPreviewReceivedText)
        tvPreviewReceivedTime = findViewById(R.id.tvPreviewReceivedTime)
        layoutPreviewSentBubble = findViewById(R.id.layoutPreviewSentBubble)
        tvPreviewSentText = findViewById(R.id.tvPreviewSentText)
        tvPreviewSentTime = findViewById(R.id.tvPreviewSentTime)
        btnPreviewCta = findViewById(R.id.btnPreviewCta)

        tvSectionBaseMode = findViewById(R.id.tvSectionBaseMode)
        tvSectionAccent = findViewById(R.id.tvSectionAccent)
        tvSectionBubble = findViewById(R.id.tvSectionBubble)

        cardModeLight = findViewById(R.id.cardModeLight)
        tvModeLightTitle = findViewById(R.id.tvModeLightTitle)
        tvModeLightSub = findViewById(R.id.tvModeLightSub)
        cardModeDark = findViewById(R.id.cardModeDark)
        tvModeDarkTitle = findViewById(R.id.tvModeDarkTitle)
        tvModeDarkSub = findViewById(R.id.tvModeDarkSub)
        cardModeAmoled = findViewById(R.id.cardModeAmoled)
        tvModeAmoledTitle = findViewById(R.id.tvModeAmoledTitle)
        tvModeAmoledSub = findViewById(R.id.tvModeAmoledSub)

        accentCards = mapOf(
            AccentPreset.MIDNIGHT to Triple(findViewById(R.id.cardAccentMidnight), findViewById(R.id.dotAccentMidnight), findViewById(R.id.tvAccentMidnight)),
            AccentPreset.EMERALD to Triple(findViewById(R.id.cardAccentEmerald), findViewById(R.id.dotAccentEmerald), findViewById(R.id.tvAccentEmerald)),
            AccentPreset.RUBY to Triple(findViewById(R.id.cardAccentRuby), findViewById(R.id.dotAccentRuby), findViewById(R.id.tvAccentRuby)),
            AccentPreset.COBALT to Triple(findViewById(R.id.cardAccentCobalt), findViewById(R.id.dotAccentCobalt), findViewById(R.id.tvAccentCobalt)),
            AccentPreset.AMBER to Triple(findViewById(R.id.cardAccentAmber), findViewById(R.id.dotAccentAmber), findViewById(R.id.tvAccentAmber)),
            AccentPreset.CRIMSON to Triple(findViewById(R.id.cardAccentCrimson), findViewById(R.id.dotAccentCrimson), findViewById(R.id.tvAccentCrimson))
        )

        cardAccentCustom = findViewById(R.id.cardAccentCustom)
        dotAccentCustom = findViewById(R.id.dotAccentCustom)
        tvAccentCustomTitle = findViewById(R.id.tvAccentCustomTitle)
        etCustomHex = findViewById(R.id.etCustomHex)
        btnApplyCustomHex = findViewById(R.id.btnApplyCustomHex)
        btnColorWheel = findViewById(R.id.btnColorWheel)

        cardBubbleRounded = findViewById(R.id.cardBubbleRounded)
        viewBubblePreviewRounded = findViewById(R.id.viewBubblePreviewRounded)
        tvBubbleRoundedTitle = findViewById(R.id.tvBubbleRoundedTitle)
        tvBubbleRoundedSub = findViewById(R.id.tvBubbleRoundedSub)

        cardBubbleTactical = findViewById(R.id.cardBubbleTactical)
        viewBubblePreviewTactical = findViewById(R.id.viewBubblePreviewTactical)
        tvBubbleTacticalTitle = findViewById(R.id.tvBubbleTacticalTitle)
        tvBubbleTacticalSub = findViewById(R.id.tvBubbleTacticalSub)

        cardBubbleMinimal = findViewById(R.id.cardBubbleMinimal)
        viewBubblePreviewMinimal = findViewById(R.id.viewBubblePreviewMinimal)
        tvBubbleMinimalTitle = findViewById(R.id.tvBubbleMinimalTitle)
        tvBubbleMinimalSub = findViewById(R.id.tvBubbleMinimalSub)

        footerApplyBar = findViewById(R.id.footerApplyBar)
        btnApplyTheme = findViewById(R.id.btnApplyTheme)

        isUpdatingHexField = true
        etCustomHex.setText(customHex)
        isUpdatingHexField = false
    }

    private fun setupListeners() {
        btnBack.setOnClickListener {
            setResult(Activity.RESULT_OK)
            finish()
        }

        // Base Modes
        cardModeLight.setOnClickListener { selectBaseMode(BaseMode.LIGHT) }
        cardModeDark.setOnClickListener { selectBaseMode(BaseMode.DARK) }
        cardModeAmoled.setOnClickListener { selectBaseMode(BaseMode.AMOLED) }

        // Accent Presets
        for ((preset, triple) in accentCards) {
            triple.first.setOnClickListener {
                selectAccent(preset)
            }
        }

        // Custom Hex Input
        etCustomHex.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                if (isUpdatingHexField) return
                val raw = s?.toString()?.trim().orEmpty()
                if (DynamicThemeEngine.isValidHex(raw)) {
                    customHex = DynamicThemeEngine.normalizeHex(raw)
                    selectedAccent = AccentPreset.CUSTOM
                    persistAndRender()
                }
            }
        })

        etCustomHex.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                applyCustomHexInput()
                true
            } else {
                false
            }
        }

        btnApplyCustomHex.setOnClickListener {
            applyCustomHexInput()
        }

        btnColorWheel.setOnClickListener {
            ThemeStudioHelper.showColorWheelStudio(this, onThemeChanged = {
                loadState()
                isUpdatingHexField = true
                etCustomHex.setText(customHex)
                isUpdatingHexField = false
                renderPreviewAndControls()
            })
        }

        // Bubble Styles
        cardBubbleRounded.setOnClickListener { selectBubbleStyle(BubbleStyle.ROUNDED) }
        cardBubbleTactical.setOnClickListener { selectBubbleStyle(BubbleStyle.TACTICAL) }
        cardBubbleMinimal.setOnClickListener { selectBubbleStyle(BubbleStyle.MINIMAL) }

        // Preview CTA interactive feedback
        btnPreviewCta.setOnClickListener {
            Toast.makeText(
                this,
                "${selectedBaseMode.label} • ${selectedAccent.label} • ${selectedBubbleStyle.label}",
                Toast.LENGTH_SHORT
            ).show()
        }

        // Apply Theme CTA
        btnApplyTheme.setOnClickListener {
            DynamicThemeEngine.saveTheme(
                this,
                selectedBaseMode,
                selectedAccent,
                customHex,
                selectedBubbleStyle
            )
            Toast.makeText(
                this,
                "Theme applied: ${selectedBaseMode.label} • ${selectedAccent.label}",
                Toast.LENGTH_SHORT
            ).show()
            setResult(Activity.RESULT_OK)
            finish()
        }
    }

    private fun applyCustomHexInput() {
        val raw = etCustomHex.text?.toString()?.trim().orEmpty()
        if (!DynamicThemeEngine.isValidHex(raw)) {
            Toast.makeText(this, "Enter a valid hex color like #00E5FF", Toast.LENGTH_SHORT).show()
            return
        }
        customHex = DynamicThemeEngine.normalizeHex(raw)
        isUpdatingHexField = true
        etCustomHex.setText(customHex)
        etCustomHex.setSelection(customHex.length)
        isUpdatingHexField = false
        selectedAccent = AccentPreset.CUSTOM
        persistAndRender()
    }

    private fun selectBaseMode(mode: BaseMode) {
        selectedBaseMode = mode
        persistAndRender()
    }

    private fun selectAccent(preset: AccentPreset) {
        selectedAccent = preset
        persistAndRender()
    }

    private fun selectBubbleStyle(style: BubbleStyle) {
        selectedBubbleStyle = style
        persistAndRender()
    }

    private fun persistAndRender() {
        DynamicThemeEngine.saveTheme(
            this,
            selectedBaseMode,
            selectedAccent,
            customHex,
            selectedBubbleStyle
        )
        renderPreviewAndControls()
    }

    private fun renderPreviewAndControls() {
        val palette = DynamicThemeEngine.buildPreviewPalette(
            baseMode = selectedBaseMode,
            accentPreset = selectedAccent,
            customHex = customHex,
            bubbleStyle = selectedBubbleStyle
        )

        // 1. System bars & root background
        DynamicThemeEngine.applyWindowSystemBars(this, palette)
        rootLayout.setBackgroundColor(palette.backgroundColor)
        footerApplyBar.setBackgroundColor(palette.backgroundColor)

        btnBack.imageTintList = ColorStateList.valueOf(palette.onSurfaceColor)
        tvScreenTitle.setTextColor(palette.onSurfaceColor)
        tvScreenSubtitle.setTextColor(palette.secondaryTextColor)

        tvSectionBaseMode.setTextColor(palette.sectionHeaderColor)
        tvSectionAccent.setTextColor(palette.sectionHeaderColor)
        tvSectionBubble.setTextColor(palette.sectionHeaderColor)

        // 2. Live Preview Card
        cardLivePreview.background = roundedBox(
            fillColor = palette.surfaceColor,
            strokeColor = palette.strokeColor,
            strokeWidthPx = dp(1.2f),
            radiusPx = dp(18f)
        )

        viewPreviewOnlineDot.background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(palette.accentColor)
        }
        tvPreviewHeader.setTextColor(palette.onSurfaceColor)

        val badgeText = "${selectedBaseMode.label.uppercase()} • ${selectedAccent.label.uppercase()}"
        tvPreviewModeBadge.text = badgeText
        tvPreviewModeBadge.setTextColor(palette.accentColor)
        tvPreviewModeBadge.background = roundedBox(
            fillColor = Color.argb(30, Color.red(palette.accentColor), Color.green(palette.accentColor), Color.blue(palette.accentColor)),
            strokeColor = Color.argb(90, Color.red(palette.accentColor), Color.green(palette.accentColor), Color.blue(palette.accentColor)),
            strokeWidthPx = dp(1f),
            radiusPx = dp(999f)
        )

        renderPreviewBubbles(palette)

        btnPreviewCta.background = roundedBox(
            fillColor = palette.accentColor,
            strokeColor = Color.TRANSPARENT,
            strokeWidthPx = 0,
            radiusPx = dp(12f)
        )
        btnPreviewCta.backgroundTintList = null
        btnPreviewCta.setTextColor(palette.onAccentColor)

        // 3. Base Mode Selector
        styleModeCard(cardModeLight, tvModeLightTitle, tvModeLightSub, selectedBaseMode == BaseMode.LIGHT, palette)
        styleModeCard(cardModeDark, tvModeDarkTitle, tvModeDarkSub, selectedBaseMode == BaseMode.DARK, palette)
        styleModeCard(cardModeAmoled, tvModeAmoledTitle, tvModeAmoledSub, selectedBaseMode == BaseMode.AMOLED, palette)

        // 4. Accent Presets
        for ((preset, triple) in accentCards) {
            val (card, dot, label) = triple
            val isSelected = selectedAccent == preset
            val swatchColor = Color.parseColor(preset.hex)
            dot.background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(swatchColor)
                if (isSelected) setStroke(dp(2f), palette.onSurfaceColor)
            }
            card.background = roundedBox(
                fillColor = if (isSelected) palette.elevatedSurfaceColor else palette.surfaceColor,
                strokeColor = if (isSelected) swatchColor else palette.strokeColor,
                strokeWidthPx = if (isSelected) dp(2f) else dp(1f),
                radiusPx = dp(14f)
            )
            label.setTextColor(if (isSelected) palette.onSurfaceColor else palette.secondaryTextColor)
        }

        // Custom Hex Card
        val customSelected = selectedAccent == AccentPreset.CUSTOM
        val parsedCustom = DynamicThemeEngine.resolveAccentColor("CUSTOM", customHex)
        dotAccentCustom.background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(parsedCustom)
            if (customSelected) setStroke(dp(2f), palette.onSurfaceColor)
        }
        cardAccentCustom.background = roundedBox(
            fillColor = if (customSelected) palette.elevatedSurfaceColor else palette.surfaceColor,
            strokeColor = if (customSelected) parsedCustom else palette.strokeColor,
            strokeWidthPx = if (customSelected) dp(2f) else dp(1f),
            radiusPx = dp(14f)
        )
        tvAccentCustomTitle.setTextColor(palette.onSurfaceColor)
        etCustomHex.setTextColor(palette.onSurfaceColor)
        etCustomHex.setHintTextColor(palette.secondaryTextColor)

        styleSmallActionPill(btnApplyCustomHex, palette, filled = true)
        styleSmallActionPill(btnColorWheel, palette, filled = false)

        // 5. Bubble Style Selector
        styleBubbleCard(
            cardBubbleRounded, viewBubblePreviewRounded, tvBubbleRoundedTitle, tvBubbleRoundedSub,
            BubbleStyle.ROUNDED, selectedBubbleStyle == BubbleStyle.ROUNDED, palette
        )
        styleBubbleCard(
            cardBubbleTactical, viewBubblePreviewTactical, tvBubbleTacticalTitle, tvBubbleTacticalSub,
            BubbleStyle.TACTICAL, selectedBubbleStyle == BubbleStyle.TACTICAL, palette
        )
        styleBubbleCard(
            cardBubbleMinimal, viewBubblePreviewMinimal, tvBubbleMinimalTitle, tvBubbleMinimalSub,
            BubbleStyle.MINIMAL, selectedBubbleStyle == BubbleStyle.MINIMAL, palette
        )

        // 6. Sticky Apply Button
        btnApplyTheme.background = roundedBox(
            fillColor = palette.accentColor,
            strokeColor = Color.TRANSPARENT,
            strokeWidthPx = 0,
            radiusPx = dp(14f)
        )
        btnApplyTheme.backgroundTintList = null
        btnApplyTheme.setTextColor(palette.onAccentColor)
    }

    private fun renderPreviewBubbles(palette: ThemePalette) {
        val (receivedBg, sentBg) = when (palette.bubbleStyle) {
            BubbleStyle.ROUNDED -> {
                val r = dp(18f).toFloat()
                val tail = dp(6f).toFloat()
                val rec = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    setColor(palette.receivedBubbleColor)
                    cornerRadii = floatArrayOf(r, r, r, r, r, r, tail, tail)
                }
                val sent = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    setColor(palette.sentBubbleColor)
                    cornerRadii = floatArrayOf(r, r, r, r, tail, tail, r, r)
                }
                rec to sent
            }
            BubbleStyle.TACTICAL -> {
                val r = dp(4f).toFloat()
                val rec = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    setColor(palette.receivedBubbleColor)
                    cornerRadius = r
                    setStroke(dp(1f), palette.strokeColor)
                }
                val sent = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    setColor(palette.sentBubbleColor)
                    cornerRadius = r
                }
                rec to sent
            }
            BubbleStyle.MINIMAL -> {
                val r = dp(10f).toFloat()
                val rec = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    setColor(Color.TRANSPARENT)
                    cornerRadius = r
                    setStroke(dp(1.2f), palette.strokeColor)
                }
                val sent = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    setColor(Color.argb(38, Color.red(palette.accentColor), Color.green(palette.accentColor), Color.blue(palette.accentColor)))
                    cornerRadius = r
                    setStroke(dp(1.2f), palette.accentColor)
                }
                rec to sent
            }
        }

        layoutPreviewReceivedBubble.background = receivedBg
        tvPreviewReceivedText.setTextColor(palette.onSurfaceColor)
        tvPreviewReceivedTime.setTextColor(palette.secondaryTextColor)

        layoutPreviewSentBubble.background = sentBg
        if (palette.bubbleStyle == BubbleStyle.MINIMAL) {
            tvPreviewSentText.setTextColor(palette.onSurfaceColor)
            tvPreviewSentTime.setTextColor(palette.secondaryTextColor)
        } else {
            tvPreviewSentText.setTextColor(palette.onAccentColor)
            tvPreviewSentTime.setTextColor(Color.argb(210, Color.red(palette.onAccentColor), Color.green(palette.onAccentColor), Color.blue(palette.onAccentColor)))
        }
    }

    private fun styleModeCard(
        card: LinearLayout,
        title: TextView,
        sub: TextView,
        selected: Boolean,
        palette: ThemePalette
    ) {
        card.background = roundedBox(
            fillColor = if (selected) palette.elevatedSurfaceColor else palette.surfaceColor,
            strokeColor = if (selected) palette.accentColor else palette.strokeColor,
            strokeWidthPx = if (selected) dp(2f) else dp(1f),
            radiusPx = dp(14f)
        )
        title.setTextColor(if (selected) palette.accentColor else palette.onSurfaceColor)
        sub.setTextColor(palette.secondaryTextColor)
    }

    private fun styleBubbleCard(
        card: LinearLayout,
        preview: View,
        title: TextView,
        sub: TextView,
        style: BubbleStyle,
        selected: Boolean,
        palette: ThemePalette
    ) {
        card.background = roundedBox(
            fillColor = if (selected) palette.elevatedSurfaceColor else palette.surfaceColor,
            strokeColor = if (selected) palette.accentColor else palette.strokeColor,
            strokeWidthPx = if (selected) dp(2f) else dp(1f),
            radiusPx = dp(14f)
        )
        preview.background = when (style) {
            BubbleStyle.ROUNDED -> roundedBox(palette.accentColor, Color.TRANSPARENT, 0, dp(9f))
            BubbleStyle.TACTICAL -> roundedBox(palette.accentColor, Color.TRANSPARENT, 0, dp(3f))
            BubbleStyle.MINIMAL -> roundedBox(Color.TRANSPARENT, palette.accentColor, dp(1.5f), dp(6f))
        }
        title.setTextColor(if (selected) palette.accentColor else palette.onSurfaceColor)
        sub.setTextColor(palette.secondaryTextColor)
    }

    private fun styleSmallActionPill(view: TextView, palette: ThemePalette, filled: Boolean) {
        if (filled) {
            view.background = roundedBox(palette.accentColor, Color.TRANSPARENT, 0, dp(10f))
            view.setTextColor(palette.onAccentColor)
        } else {
            view.background = roundedBox(palette.elevatedSurfaceColor, palette.strokeColor, dp(1f), dp(10f))
            view.setTextColor(palette.onSurfaceColor)
        }
    }

    private fun roundedBox(fillColor: Int, strokeColor: Int, strokeWidthPx: Int, radiusPx: Int): GradientDrawable {
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = radiusPx.toFloat()
            setColor(fillColor)
            if (strokeWidthPx > 0) {
                setStroke(strokeWidthPx, strokeColor)
            }
        }
    }

    private fun roundedBox(fillColor: Int, strokeColor: Int, strokeWidthPx: Int, radiusPx: Float): GradientDrawable {
        return roundedBox(fillColor, strokeColor, strokeWidthPx, radiusPx.toInt())
    }

    private fun dp(value: Float): Int {
        return (value * resources.displayMetrics.density).toInt()
    }
}
