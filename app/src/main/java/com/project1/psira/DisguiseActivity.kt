package com.project1.psira

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.view.View
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate

/**
 * High-Realism Tactical Disguise Engine.
 * 10 functional decoy modules masking the Spectre Enclave.
 */
open class DisguiseActivity : BaseActivity() {

    private var activeBrickBreakerView: BrickBreakerView? = null
    private var isBrickBreakerSelected: Boolean = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        
        if (!isTaskRoot) {
            finish()
            return
        }

        // Normal mode bypasses all EveryApp guises and launches directly into psiRa
        if (SecurityModeManager.getMode(this) == SecurityMode.STANDARD) {
            startActivity(Intent(this, SplashActivity::class.java))
            finish()
            return
        }
        
        ScreenSecurityHelper.apply(this)

        val sharedPref = getSharedPreferences("PsiRaPrefs", Context.MODE_PRIVATE)
        val isDark = sharedPref.getBoolean("IS_DARK_MODE", true)
        AppCompatDelegate.setDefaultNightMode(if (isDark) AppCompatDelegate.MODE_NIGHT_YES else AppCompatDelegate.MODE_NIGHT_NO)

        val cloakType = sharedPref.getString("CLOAK_TYPE", "CLOCK") ?: "CLOCK"
        
        when (cloakType) {
            "CALCULATOR" -> setupCalculator()
            "NOTEPAD"    -> setupNotepad()
            "RECORDER"   -> setupRecorder()
            "CALENDAR"   -> setupCalendar()
            "WEATHER"    -> setupCurrency()
            "CONVERTER"  -> setupConverter()
            "GAME"       -> setupGameCloak()
            else         -> setupClock()
        }
    }

    private fun handleInput(input: String, id: String) {
        val sharedPref = getSharedPreferences("PsiRaPrefs", Context.MODE_PRIVATE)
        val panicCode = sharedPref.getString("PANIC_PASSCODE", "") ?: ""

        // Normalize input for comparison (especially for calculator)
        val normalizedInput = input.replace("×", "*").replace("÷", "/")

        // ── 1. Panic code — executes silent deep wipe & exits immediately ────
        if (panicCode.isNotEmpty() && normalizedInput == panicCode) {
            VaultAuthHelper.wipeLocalVault(this)
            finishAffinity()
            return
        }

        val appSecret  = StealthManager.getPass(this, id).replace("×", "*").replace("÷", "/")
        val gateSecret = StealthManager.getGateway(this, id).replace("×", "*").replace("÷", "/")

        // ── 2 & 3. Rate-limit gate + secret evaluation via :shared StealthUnlockEvaluator ──
        val outcome = com.project1.psira.stealth.StealthUnlockEvaluator.evaluate(
            rawInput = normalizedInput,
            appSecret = appSecret,
            gateSecret = gateSecret,
            isLockedOut = RateLimiter.isLockedOut(this),
            remainingLockoutSeconds = RateLimiter.getRemainingLockoutSeconds(this),
            onResetAttempts = { RateLimiter.resetAttempts(this) },
            onRecordFailedAttempt = { RateLimiter.recordFailedAttempt(this) },
            getRemainingAfterLock = { RateLimiter.getRemainingLockoutSeconds(this) }
        )

        when (outcome) {
            is com.project1.psira.stealth.StealthUnlockEvaluator.UnlockOutcome.LockedOut -> {
                vibrate(80)
                Toast.makeText(this, "⏳ ${outcome.remainingSeconds}s", Toast.LENGTH_SHORT).show()
            }
            com.project1.psira.stealth.StealthUnlockEvaluator.UnlockOutcome.UnlockApp -> unlock(false)
            com.project1.psira.stealth.StealthUnlockEvaluator.UnlockOutcome.UnlockGateSettings -> unlock(true)
            is com.project1.psira.stealth.StealthUnlockEvaluator.UnlockOutcome.FailedAttempt -> {
                if (outcome.justLocked) {
                    vibrate(120)
                    Toast.makeText(this, "⏳ ${outcome.remainingSeconds}s", Toast.LENGTH_SHORT).show()
                }
            }
            com.project1.psira.stealth.StealthUnlockEvaluator.UnlockOutcome.Ignored -> Unit
        }
    }

    private fun setupClock() {
        setContentView(R.layout.activity_cloak_clock)
        val clockView = findViewById<AnalogClockView>(R.id.analogClock)
        clockView.onClockUnlockListener = { inputTime ->
            handleInput(inputTime, "CLOCK")
            clockView.resetToRealTime()
        }

        val tvFocusMotto = findViewById<TextView>(R.id.tvFocusMotto)
        val layoutMotto = findViewById<View>(R.id.layoutMotto)
        val prefs = getSharedPreferences("ClockCloakPrefs", Context.MODE_PRIVATE)
        val currentMotto = prefs.getString("FOCUS_MOTTO", "CONCENTRATE") ?: "CONCENTRATE"
        tvFocusMotto?.text = currentMotto

        layoutMotto?.setOnClickListener {
            val input = EditText(this).apply {
                setText(tvFocusMotto?.text?.toString() ?: "")
                setSelection(text.length)
                setTextColor(Color.WHITE)
                hint = "Enter focus phrase (e.g. CONCENTRATE)"
                setHintTextColor(Color.GRAY)
            }
            androidx.appcompat.app.AlertDialog.Builder(this)
                .setTitle("Personal Focus Motto")
                .setMessage("Display a customized mindset phrase on your clock:")
                .setView(input)
                .setPositiveButton("Save") { _, _ ->
                    val newMotto = input.text.toString().trim()
                    if (newMotto.isNotEmpty()) {
                        tvFocusMotto?.text = newMotto
                        prefs.edit().putString("FOCUS_MOTTO", newMotto).apply()
                        Toast.makeText(this, "Motto updated", Toast.LENGTH_SHORT).show()
                    }
                }
                .setNegativeButton("Cancel", null)
                .show()
        }
    }

    private fun setupCalculator() {
        setContentView(R.layout.activity_cloak_calculator)
        val display = findViewById<TextView>(R.id.tvCalcDisplay)
        val preview = findViewById<TextView>(R.id.tvCalcPreview)
        val cursor = findViewById<View>(R.id.vCalcCursor)
        val sciPanel = findViewById<View>(R.id.layoutSciPanel)
        val btnSciToggle = findViewById<TextView>(R.id.btnCalcSciToggle)
        val btnEqual = findViewById<Button>(R.id.btnEqual)
        val btnBackspace = findViewById<ImageButton>(R.id.btnBackspace)
        val btnHistory = findViewById<ImageButton>(R.id.btnCalcHistory)
        val btnConverter = findViewById<ImageButton>(R.id.btnCalcConverter)
        val btnRad = findViewById<Button>(R.id.btnSciRad)
        val btnSwap = findViewById<Button>(R.id.btnSciSwap)
        val btnSin = findViewById<Button>(R.id.btnSciSin)
        val btnCos = findViewById<Button>(R.id.btnSciCos)
        val btnTan = findViewById<Button>(R.id.btnSciTan)

        val sharedPref = getSharedPreferences("PsiRaPrefs", Context.MODE_PRIVATE)
        val historyPrefs = getSharedPreferences("CalcHistoryPrefs", Context.MODE_PRIVATE)
        var isPassSet = sharedPref.getBoolean("CALC_PASS_SET", false)

        var currentInput = ""
        var lastResult: String? = null
        var isScientific = false
        var isRadians = false
        var isSecondFn = false

        fun formatNumber(value: Double): String {
            if (value.isNaN() || value.isInfinite()) return "Error"
            val rounded = if (kotlin.math.abs(value - value.toLong()) < 1e-10) {
                value.toLong().toString()
            } else {
                "%.8f".format(java.util.Locale.US, value).trimEnd('0').trimEnd('.')
            }
            return rounded
        }

        fun updatePreview() {
            if (!isPassSet || currentInput.isEmpty()) {
                preview?.text = ""
                return
            }
            try {
                val res = evaluateScientificExpression(currentInput, isRadians)
                val formatted = formatNumber(res)
                preview?.text = if (formatted != currentInput && formatted != "Error") formatted else ""
            } catch (_: Exception) {
                preview?.text = ""
            }
        }

        fun updateDisplay() {
            if (currentInput.isEmpty()) {
                display.text = if (!isPassSet) "SET PASS" else "0"
                display.textSize = if (!isPassSet) 40f else 54f
            } else {
                display.text = currentInput
                display.textSize = when {
                    currentInput.length > 16 -> 34f
                    currentInput.length > 11 -> 42f
                    else -> 54f
                }
            }
            updatePreview()
        }

        updateDisplay()

        fun appendToken(token: String) {
            if (lastResult != null && token.firstOrNull()?.isDigit() == true) {
                currentInput = token
            } else {
                currentInput += token
            }
            lastResult = null
            updateDisplay()
        }

        btnSciToggle?.setOnClickListener {
            isScientific = !isScientific
            sciPanel?.visibility = if (isScientific) View.VISIBLE else View.GONE
            btnSciToggle.text = if (isScientific) "+-×÷" else "√π"
            val accentColor = Color.parseColor(if (isScientific) "#3B82F6" else "#16A34A")
            cursor?.setBackgroundColor(accentColor)
            btnEqual?.setBackgroundResource(
                if (isScientific) R.drawable.bg_calc_btn_equal_blue else R.drawable.bg_calc_btn_equal_green
            )
            listOf(R.id.btnDivide, R.id.btnMultiply, R.id.btnMinus, R.id.btnPlus).forEach { opId ->
                findViewById<Button>(opId)?.setTextColor(accentColor)
            }
        }

        btnRad?.setOnClickListener {
            isRadians = !isRadians
            btnRad.text = if (isRadians) "Deg" else "Rad"
            updatePreview()
        }

        btnSwap?.setOnClickListener {
            isSecondFn = !isSecondFn
            btnSin?.text = if (isSecondFn) "asin" else "sin"
            btnCos?.text = if (isSecondFn) "acos" else "cos"
            btnTan?.text = if (isSecondFn) "atan" else "tan"
        }

        btnBackspace?.setOnClickListener {
            if (currentInput.isNotEmpty()) {
                val fnSuffix = listOf("asin(", "acos(", "atan(", "sin(", "cos(", "tan(", "log(", "ln(", "abs(", "exp(", "√(")
                    .firstOrNull { currentInput.endsWith(it) }
                currentInput = if (fnSuffix != null) {
                    currentInput.dropLast(fnSuffix.length)
                } else {
                    currentInput.dropLast(1)
                }
                lastResult = null
                updateDisplay()
            }
        }

        btnHistory?.setOnClickListener {
            val raw = historyPrefs.getString("items", "[]") ?: "[]"
            val arr = try { org.json.JSONArray(raw) } catch (_: Exception) { org.json.JSONArray() }
            val sheet = com.google.android.material.bottomsheet.BottomSheetDialog(this)
            val container = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setBackgroundColor(Color.parseColor("#F7F7F7"))
                val pad = (20 * resources.displayMetrics.density).toInt()
                setPadding(pad, pad, pad, pad)
            }
            val title = TextView(this).apply {
                text = "Calculation History"
                textSize = 18f
                setTextColor(Color.parseColor("#1C1C1E"))
                setTypeface(null, android.graphics.Typeface.BOLD)
            }
            container.addView(title)

            if (arr.length() == 0) {
                container.addView(TextView(this).apply {
                    text = "No calculations yet."
                    setTextColor(Color.parseColor("#6B7280"))
                    setPadding(0, 24, 0, 12)
                })
            } else {
                for (i in 0 until minOf(arr.length(), 15)) {
                    val item = arr.optString(i)
                    val row = TextView(this).apply {
                        text = item
                        textSize = 15f
                        setTextColor(Color.parseColor("#1C1C1E"))
                        setPadding(0, 20, 0, 20)
                        setOnClickListener {
                            val expr = item.substringBefore(" =").trim()
                            currentInput = expr
                            lastResult = null
                            updateDisplay()
                            sheet.dismiss()
                        }
                    }
                    container.addView(row)
                }
                val clearBtn = Button(this).apply {
                    text = "Clear History"
                    setTextColor(Color.parseColor("#E5534B"))
                    setBackgroundColor(Color.TRANSPARENT)
                    setOnClickListener {
                        historyPrefs.edit().putString("items", "[]").apply()
                        sheet.dismiss()
                    }
                }
                container.addView(clearBtn)
            }
            sheet.setContentView(container)
            sheet.show()
        }

        btnConverter?.setOnClickListener {
            val sheet = com.google.android.material.bottomsheet.BottomSheetDialog(this)
            val pad = (20 * resources.displayMetrics.density).toInt()
            val container = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setBackgroundColor(Color.parseColor("#F7F7F7"))
                setPadding(pad, pad, pad, pad)
            }
            val title = TextView(this).apply {
                text = "Unit Converter"
                textSize = 18f
                setTextColor(Color.parseColor("#1C1C1E"))
                setTypeface(null, android.graphics.Typeface.BOLD)
            }
            val spinner = Spinner(this).apply {
                adapter = ArrayAdapter(
                    this@DisguiseActivity,
                    android.R.layout.simple_spinner_dropdown_item,
                    listOf("Meters → Feet", "Kilometers → Miles", "Kilograms → Pounds", "Celsius → Fahrenheit")
                )
            }
            val etVal = EditText(this).apply {
                hint = "Enter value"
                inputType = android.text.InputType.TYPE_CLASS_NUMBER or android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL or android.text.InputType.TYPE_NUMBER_FLAG_SIGNED
                setTextColor(Color.parseColor("#1C1C1E"))
                setHintTextColor(Color.parseColor("#9CA3AF"))
            }
            val tvRes = TextView(this).apply {
                text = "0.00"
                textSize = 24f
                setTextColor(Color.parseColor("#16A34A"))
                setTypeface(null, android.graphics.Typeface.BOLD)
                setPadding(0, 16, 0, 8)
            }
            fun recompute() {
                val v = etVal.text.toString().toDoubleOrNull() ?: 0.0
                val out = when (spinner.selectedItemPosition) {
                    0 -> "%.4f ft".format(v * 3.28084)
                    1 -> "%.4f mi".format(v * 0.621371)
                    2 -> "%.4f lb".format(v * 2.20462)
                    else -> "%.2f °F".format(v * 9.0 / 5.0 + 32.0)
                }
                tvRes.text = out
            }
            etVal.addTextChangedListener(object : android.text.TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) { recompute() }
                override fun afterTextChanged(s: android.text.Editable?) {}
            })
            spinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) { recompute() }
                override fun onNothingSelected(p: AdapterView<*>?) {}
            }
            container.addView(title)
            container.addView(spinner)
            container.addView(etVal)
            container.addView(tvRes)
            sheet.setContentView(container)
            sheet.show()
        }

        val listener = View.OnClickListener { v ->
            val b = v as Button
            val text = b.text.toString()
            UiSoundManager.play(this, UiSoundManager.UiSound.KEY_CLICK)

            when (text) {
                "AC", "C" -> {
                    currentInput = ""
                    lastResult = null
                    updateDisplay()
                }
                "( )" -> {
                    val openCount = currentInput.count { it == '(' }
                    val closeCount = currentInput.count { it == ')' }
                    val lastChar = currentInput.lastOrNull()
                    if (openCount > closeCount && lastChar != null && (lastChar.isDigit() || lastChar == ')' || lastChar == 'π' || lastChar == 'e')) {
                        appendToken(")")
                    } else {
                        appendToken("(")
                    }
                }
                "=" -> {
                    if (currentInput.isEmpty()) return@OnClickListener

                    if (!isPassSet) {
                        sharedPref.edit()
                            .putString("VAULT_PASS", currentInput)
                            .putString("PASS_CALCULATOR", currentInput)
                            .putBoolean("CALC_PASS_SET", true)
                            .apply()
                        isPassSet = true
                        vibrate(200)
                        UiSoundManager.play(this, UiSoundManager.UiSound.VAULT_LOCK)
                        Toast.makeText(this, "Secret Equation Locked", Toast.LENGTH_LONG).show()
                        currentInput = ""
                        updateDisplay()
                        return@OnClickListener
                    }

                    handleInput(currentInput, "CALCULATOR")
                    try {
                        val result = evaluateScientificExpression(currentInput, isRadians)
                        val resStr = formatNumber(result)
                        if (resStr != "Error") {
                            val raw = historyPrefs.getString("items", "[]") ?: "[]"
                            val arr = try { org.json.JSONArray(raw) } catch (_: Exception) { org.json.JSONArray() }
                            val updated = org.json.JSONArray()
                            updated.put("$currentInput = $resStr")
                            for (i in 0 until minOf(arr.length(), 19)) {
                                updated.put(arr.optString(i))
                            }
                            historyPrefs.edit().putString("items", updated.toString()).apply()
                        }
                        currentInput = if (resStr == "Error") "" else resStr
                        display.text = resStr
                        preview?.text = ""
                        lastResult = if (resStr == "Error") null else resStr
                    } catch (_: Exception) {
                        display.text = "Error"
                        preview?.text = ""
                        currentInput = ""
                        lastResult = null
                    }
                }
                "+", "-", "×", "÷" -> {
                    if (currentInput.isEmpty()) {
                        if (text == "-") appendToken("-")
                    } else {
                        val lastChar = currentInput.last()
                        if (lastChar in "+-×÷") {
                            currentInput = currentInput.dropLast(1) + text
                            updateDisplay()
                        } else {
                            appendToken(text)
                        }
                    }
                }
                "." -> {
                    val lastNumber = currentInput.split(Regex("[+÷×^()-]")).lastOrNull() ?: ""
                    if (!lastNumber.contains(".")) {
                        val prefix = if (currentInput.isEmpty() || currentInput.last() in "+-×÷^(") "0." else "."
                        appendToken(prefix)
                    }
                }
                "+/-" -> {
                    if (currentInput.isNotEmpty()) {
                        val tokens = currentInput.split(Regex("(?<=[-+÷×^(])|(?=[-+÷×^()])")).filter { it.isNotEmpty() }.toMutableList()
                        val lastToken = tokens.lastOrNull() ?: ""
                        if (lastToken.isNotEmpty() && (lastToken.first().isDigit() || lastToken.contains("."))) {
                            tokens[tokens.size - 1] = if (lastToken.startsWith("-")) lastToken.substring(1) else "-$lastToken"
                            currentInput = tokens.joinToString("")
                        } else if (lastToken == "-") {
                            tokens.removeAt(tokens.size - 1)
                            currentInput = tokens.joinToString("")
                        } else {
                            currentInput += "-"
                        }
                        lastResult = null
                        updateDisplay()
                    } else {
                        appendToken("-")
                    }
                }
                "%" -> appendToken("%")
                "√" -> appendToken("√(")
                "|x|" -> appendToken("abs(")
                "sin", "cos", "tan", "asin", "acos", "atan", "ln", "log" -> appendToken("$text(")
                "1/x" -> appendToken("1÷")
                "eˣ" -> appendToken("exp(")
                "x²" -> appendToken("^2")
                "xʸ" -> appendToken("^")
                "π" -> appendToken("π")
                "e" -> appendToken("e")
                else -> appendToken(text)
            }
        }

        val buttonIds = listOf(
            R.id.btn0, R.id.btn1, R.id.btn2, R.id.btn3, R.id.btn4,
            R.id.btn5, R.id.btn6, R.id.btn7, R.id.btn8, R.id.btn9,
            R.id.btnEqual, R.id.btnC, R.id.btnParens, R.id.btnPlus, R.id.btnMinus,
            R.id.btnMultiply, R.id.btnDivide, R.id.btnDot, R.id.btnPlusMinus, R.id.btnPercent,
            R.id.btnSciSqrt, R.id.btnSciAbs, R.id.btnSciSin, R.id.btnSciCos, R.id.btnSciTan,
            R.id.btnSciPi, R.id.btnSciLn, R.id.btnSciLog, R.id.btnSciInv, R.id.btnSciE,
            R.id.btnSciExp, R.id.btnSciSq, R.id.btnSciPow, R.id.btnSciPlusMinus
        )
        buttonIds.forEach { id -> findViewById<Button>(id)?.setOnClickListener(listener) }
    }

    private fun evaluateScientificExpression(rawExpr: String, useRadians: Boolean): Double {
        val expr = rawExpr
            .replace("×", "*")
            .replace("÷", "/")
            .replace("√", "sqrt")
            .replace("π", Math.PI.toString())
            .replace(Regex("(?<![a-zA-Z])e(?![a-zA-Z])"), Math.E.toString())
            .replace(" ", "")

        var pos = 0
        fun peek(): Char = if (pos < expr.length) expr[pos] else '\u0000'
        fun eat(ch: Char): Boolean {
            if (peek() == ch) { pos++; return true }
            return false
        }

        lateinit var parseExpr: () -> Double
        lateinit var parseTerm: () -> Double
        lateinit var parsePower: () -> Double
        lateinit var parseFactor: () -> Double

        parseExpr = {
            var x = parseTerm()
            while (true) {
                when {
                    eat('+') -> x += parseTerm()
                    eat('-') -> x -= parseTerm()
                    else -> break
                }
            }
            x
        }

        parseTerm = {
            var x = parsePower()
            while (true) {
                when {
                    eat('*') -> x *= parsePower()
                    eat('/') -> x /= parsePower()
                    else -> break
                }
            }
            x
        }

        parsePower = {
            var x = parseFactor()
            if (eat('^')) {
                x = Math.pow(x, parsePower())
            }
            x
        }

        parseFactor = {
            if (eat('+')) {
                parseFactor()
            } else if (eat('-')) {
                -parseFactor()
            } else {
                var x: Double
                val startPos = pos
                if (eat('(')) {
                    x = parseExpr()
                    eat(')')
                } else if (peek().isDigit() || peek() == '.') {
                    while (peek().isDigit() || peek() == '.') pos++
                    x = expr.substring(startPos, pos).toDouble()
                } else if (peek().isLetter()) {
                    while (peek().isLetter()) pos++
                    val func = expr.substring(startPos, pos)
                    if (eat('(')) {
                        val arg = parseExpr()
                        eat(')')
                        val angle = if (useRadians) arg else Math.toRadians(arg)
                        x = when (func) {
                            "sqrt" -> kotlin.math.sqrt(arg)
                            "abs" -> kotlin.math.abs(arg)
                            "sin" -> kotlin.math.sin(angle)
                            "cos" -> kotlin.math.cos(angle)
                            "tan" -> kotlin.math.tan(angle)
                            "asin" -> if (useRadians) kotlin.math.asin(arg) else Math.toDegrees(kotlin.math.asin(arg))
                            "acos" -> if (useRadians) kotlin.math.acos(arg) else Math.toDegrees(kotlin.math.acos(arg))
                            "atan" -> if (useRadians) kotlin.math.atan(arg) else Math.toDegrees(kotlin.math.atan(arg))
                            "ln" -> kotlin.math.ln(arg)
                            "log" -> kotlin.math.log10(arg)
                            "exp" -> kotlin.math.exp(arg)
                            else -> throw IllegalArgumentException("Unknown function: $func")
                        }
                    } else {
                        throw IllegalArgumentException("Missing '(' after $func")
                    }
                } else {
                    throw IllegalArgumentException("Unexpected char: ${peek()}")
                }
                while (eat('%')) {
                    x /= 100.0
                }
                x
            }
        }

        val result = parseExpr()
        if (pos < expr.length) throw IllegalArgumentException("Unexpected trailing input")
        return result
    }

    // ─── DIARY ────────────────────────────────────────────────────────────────
    private fun setupNotepad() {
        setContentView(R.layout.activity_cloak_notepad)

        val prefs        = getSharedPreferences("DiaryPrefs", android.content.Context.MODE_PRIVATE)
        val listView     = findViewById<android.widget.ListView>(R.id.listDiaryEntries)
        val btnNew       = findViewById<android.widget.ImageView>(R.id.btnNewEntry)
        val etSearch     = findViewById<EditText>(R.id.etSearch)
        val emptyLayout  = findViewById<android.view.View>(R.id.layoutEmptyDiary)

        // Entry = "MOOD|TITLE|BODY|TIMESTAMP" stored as JSON array in SharedPrefs
        data class DiaryEntry(val mood: String, val title: String, val body: String, val timestamp: Long)

        fun loadEntries(): MutableList<DiaryEntry> {
            val json = prefs.getString("entries", "[]") ?: "[]"
            val list = mutableListOf<DiaryEntry>()
            try {
                val arr = org.json.JSONArray(json)
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    list.add(DiaryEntry(o.getString("mood"), o.getString("title"),
                        o.getString("body"), o.getLong("ts")))
                }
            } catch (_: Exception) {}
            return list
        }

        fun saveEntries(list: List<DiaryEntry>) {
            val arr = org.json.JSONArray()
            list.forEach { e ->
                val o = org.json.JSONObject()
                o.put("mood", e.mood); o.put("title", e.title)
                o.put("body", e.body); o.put("ts", e.timestamp)
                arr.put(o)
            }
            prefs.edit().putString("entries", arr.toString()).apply()
        }

        fun formatDate(ts: Long): String {
            val sdf = java.text.SimpleDateFormat("d MMM yyyy", java.util.Locale.getDefault())
            return sdf.format(java.util.Date(ts))
        }

        var allEntries = loadEntries()
        var filteredEntries = allEntries.toMutableList()
        var selectedMood = "📔"

        // ── Adapter ──
        fun buildAdapter(entries: List<DiaryEntry>): android.widget.BaseAdapter {
            return object : android.widget.BaseAdapter() {
                override fun getCount() = entries.size
                override fun getItem(pos: Int) = entries[pos]
                override fun getItemId(pos: Int) = pos.toLong()
                override fun getView(pos: Int, convert: android.view.View?, parent: android.view.ViewGroup?): android.view.View {
                    val v = convert ?: android.view.LayoutInflater.from(this@DisguiseActivity)
                        .inflate(R.layout.item_diary_entry, parent, false)
                    val e = entries[pos]
                    v.findViewById<TextView>(R.id.tvEntryMood).text    = e.mood
                    v.findViewById<TextView>(R.id.tvEntryTitle).text   = e.title.ifEmpty { "Untitled" }
                    v.findViewById<TextView>(R.id.tvEntryPreview).text = e.body.take(120)
                    v.findViewById<TextView>(R.id.tvEntryDate).text    = formatDate(e.timestamp)
                    return v
                }
            }
        }

        fun refreshList(query: String = "") {
            filteredEntries = if (query.isBlank()) allEntries.toMutableList()
            else allEntries.filter {
                it.title.contains(query, true) || it.body.contains(query, true)
            }.toMutableList()
            listView.adapter = buildAdapter(filteredEntries)
            emptyLayout.visibility = if (filteredEntries.isEmpty()) android.view.View.VISIBLE else android.view.View.GONE
            listView.visibility    = if (filteredEntries.isEmpty()) android.view.View.GONE else android.view.View.VISIBLE
        }

        refreshList()

        // ── Open editor ──
        fun openEditor(existing: DiaryEntry? = null) {
            val editorView = android.view.LayoutInflater.from(this)
                .inflate(R.layout.layout_diary_editor, null)

            val etTitle    = editorView.findViewById<EditText>(R.id.etEntryTitle)
            val etBody     = editorView.findViewById<EditText>(R.id.etEntryBody)
            val tvDate     = editorView.findViewById<TextView>(R.id.tvEditorDate)
            val tvWordCnt  = editorView.findViewById<TextView>(R.id.tvWordCount)
            val tvMoodDisp = editorView.findViewById<TextView>(R.id.tvSelectedMood)
            val btnBack    = editorView.findViewById<android.widget.ImageView>(R.id.btnBack)
            val btnSave    = editorView.findViewById<TextView>(R.id.btnSaveEntry)

            val moodIds = listOf(R.id.moodHappy, R.id.moodNeutral, R.id.moodSad, R.id.moodAngry, R.id.moodExcited)
            val moods   = listOf("😊", "😐", "😔", "😠", "🤩")

            selectedMood = existing?.mood ?: "📔"
            tvDate.text  = if (existing != null) formatDate(existing.timestamp)
                           else java.text.SimpleDateFormat("EEEE, d MMM yyyy", java.util.Locale.getDefault()).format(java.util.Date())
            etTitle.setText(existing?.title ?: "")
            etBody.setText(existing?.body   ?: "")
            tvMoodDisp.text = selectedMood

            moodIds.forEachIndexed { i, id ->
                editorView.findViewById<TextView>(id).setOnClickListener {
                    selectedMood = moods[i]
                    tvMoodDisp.text = selectedMood
                }
            }

            etBody.addTextChangedListener(object : android.text.TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {
                    val words = s?.trim()?.split(Regex("\\s+"))?.filter { it.isNotEmpty() }?.size ?: 0
                    tvWordCnt.text = "$words word${if (words == 1) "" else "s"}"
                }
                override fun afterTextChanged(s: android.text.Editable?) {}
            })

            // Replace main content view
            setContentView(editorView)

            btnBack.setOnClickListener {
                setContentView(R.layout.activity_cloak_notepad)
                // re-bind after re-inflate
                val lv2    = findViewById<android.widget.ListView>(R.id.listDiaryEntries)
                val new2   = findViewById<android.widget.ImageView>(R.id.btnNewEntry)
                val es2    = findViewById<EditText>(R.id.etSearch)
                val emp2   = findViewById<android.view.View>(R.id.layoutEmptyDiary)
                allEntries = loadEntries()
                fun refreshList2(q: String = "") {
                    val fil = if (q.isBlank()) allEntries.toMutableList()
                    else allEntries.filter { it.title.contains(q, true) || it.body.contains(q, true) }.toMutableList()
                    lv2.adapter = buildAdapter(fil)
                    emp2.visibility = if (fil.isEmpty()) android.view.View.VISIBLE else android.view.View.GONE
                    lv2.visibility  = if (fil.isEmpty()) android.view.View.GONE else android.view.View.VISIBLE
                }
                refreshList2()
                new2.setOnClickListener { openEditor() }
                lv2.setOnItemClickListener  { _, _, pos, _ -> openEditor(allEntries[pos]) }
                lv2.setOnItemLongClickListener { _, _, pos, _ ->
                    val entry = allEntries[pos]
                    // check unlock
                    handleInput(entry.body.trim(), "NOTEPAD")
                    // delete option
                    androidx.appcompat.app.AlertDialog.Builder(this)
                        .setTitle("Delete entry?")
                        .setMessage("\"${entry.title.ifEmpty { "Untitled" }}\" will be deleted.")
                        .setPositiveButton("Delete") { _, _ ->
                            allEntries.removeAt(pos)
                            saveEntries(allEntries)
                            refreshList2()
                        }
                        .setNegativeButton("Cancel", null).show()
                    true
                }
                es2.addTextChangedListener(object : android.text.TextWatcher {
                    override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                    override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) { refreshList2(s.toString()) }
                    override fun afterTextChanged(s: android.text.Editable?) {}
                })
            }

            btnSave.setOnClickListener {
                val title = etTitle.text.toString().trim()
                val body  = etBody.text.toString().trim()
                if (body.isEmpty() && title.isEmpty()) {
                    Toast.makeText(this, "Nothing to save.", Toast.LENGTH_SHORT).show()
                    return@setOnClickListener
                }
                // Check unlock secret BEFORE saving
                handleInput(body, "NOTEPAD")

                val ts    = existing?.timestamp ?: System.currentTimeMillis()
                val entry = DiaryEntry(selectedMood, title, body, ts)
                if (existing != null) {
                    val idx = allEntries.indexOfFirst { it.timestamp == existing.timestamp }
                    if (idx >= 0) allEntries[idx] = entry else allEntries.add(0, entry)
                } else {
                    allEntries.add(0, entry)
                }
                saveEntries(allEntries)
                Toast.makeText(this, "Entry saved.", Toast.LENGTH_SHORT).show()
                btnBack.performClick()
            }
        }

        // ── Main list interactions ──
        listView.setOnItemClickListener  { _, _, pos, _ -> openEditor(filteredEntries[pos]) }
        listView.setOnItemLongClickListener { _, _, pos, _ ->
            val entry = filteredEntries[pos]
            handleInput(entry.body.trim(), "NOTEPAD")
            androidx.appcompat.app.AlertDialog.Builder(this)
                .setTitle("Delete entry?")
                .setMessage("\"${entry.title.ifEmpty { "Untitled" }}\" will be deleted.")
                .setPositiveButton("Delete") { _, _ ->
                    allEntries.remove(entry)
                    saveEntries(allEntries)
                    refreshList(etSearch.text.toString())
                }
                .setNegativeButton("Cancel", null).show()
            true
        }
        btnNew.setOnClickListener { openEditor() }
        etSearch.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) { refreshList(s.toString()) }
            override fun afterTextChanged(s: android.text.Editable?) {}
        })
    }

    // ─── VOICE MEMOS ─────────────────────────────────────────────────────────
    private fun setupRecorder() {
        setContentView(R.layout.activity_cloak_recorder)

        val tvTimer      = findViewById<TextView>(R.id.tvTimer)
        val tvStatus     = findViewById<TextView>(R.id.tvRecordStatus)
        val tvCount      = findViewById<TextView>(R.id.tvRecordingCount)
        val btnRecord    = findViewById<android.widget.ImageButton>(R.id.btnRecord)
        val listView     = findViewById<android.widget.ListView>(R.id.listRecordings)
        val emptyLayout  = findViewById<android.view.View>(R.id.layoutEmptyRecorder)

        var mediaRecorder: android.media.MediaRecorder? = null
        var mediaPlayer:   android.media.MediaPlayer?   = null
        var isRecording = false
        var playingFile: String? = null
        var recordStart = 0L
        var longPressCount = 0
        val handler = android.os.Handler(android.os.Looper.getMainLooper())

        // Recordings stored in app's files dir
        val recDir = getExternalFilesDir(null) ?: filesDir

        data class Recording(val file: java.io.File, val name: String, val durationSec: Int, val date: Long)

        fun loadRecordings(): MutableList<Recording> {
            return recDir.listFiles { f -> f.extension == "m4a" }
                ?.sortedByDescending { it.lastModified() }
                ?.map { f ->
                    // Duration stored in filename: "VoiceMemo_<ts>_<dur>.m4a"
                    val parts = f.nameWithoutExtension.split("_")
                    val dur = parts.getOrNull(2)?.toIntOrNull() ?: 0
                    Recording(f, f.nameWithoutExtension.replace("_", " "), dur, f.lastModified())
                }?.toMutableList() ?: mutableListOf()
        }

        fun formatDur(sec: Int): String = "%d:%02d".format(sec / 60, sec % 60)
        fun formatDate(ts: Long): String {
            val today = java.util.Calendar.getInstance()
            val d = java.util.Calendar.getInstance().also { it.timeInMillis = ts }
            return if (today.get(java.util.Calendar.DATE) == d.get(java.util.Calendar.DATE)) "Today"
            else java.text.SimpleDateFormat("d MMM", java.util.Locale.getDefault()).format(java.util.Date(ts))
        }

        var allRecs = loadRecordings()

        fun stopPlayer() {
            mediaPlayer?.stop()
            mediaPlayer?.release()
            mediaPlayer = null
            playingFile = null
        }

        fun refreshList() {
            allRecs = loadRecordings()
            val count = allRecs.size
            tvCount.text = "$count memo${if (count == 1) "" else "s"}"
            emptyLayout.visibility = if (count == 0) android.view.View.VISIBLE else android.view.View.GONE
            listView.visibility    = if (count == 0) android.view.View.GONE else android.view.View.VISIBLE

            listView.adapter = object : android.widget.BaseAdapter() {
                override fun getCount() = allRecs.size
                override fun getItem(p: Int) = allRecs[p]
                override fun getItemId(p: Int) = p.toLong()
                override fun getView(pos: Int, convert: android.view.View?, parent: android.view.ViewGroup?): android.view.View {
                    val v = convert ?: android.view.LayoutInflater.from(this@DisguiseActivity)
                        .inflate(R.layout.item_recording, parent, false)
                    val rec = allRecs[pos]
                    v.findViewById<TextView>(R.id.tvRecordingName).text = "Voice Memo ${pos + 1}"
                    v.findViewById<TextView>(R.id.tvRecordingInfo).text =
                        "${formatDur(rec.durationSec)}  •  ${formatDate(rec.date)}"

                    val ivPlay = v.findViewById<android.widget.ImageView>(R.id.ivPlayPause)
                    val isPlaying = playingFile == rec.file.absolutePath
                    ivPlay.setImageResource(if (isPlaying) R.drawable.ic_vec_pause
                                            else R.drawable.ic_vec_play)

                    ivPlay.setOnClickListener {
                        if (isRecording) return@setOnClickListener
                        if (playingFile == rec.file.absolutePath) {
                            stopPlayer()
                        } else {
                            stopPlayer()
                            mediaPlayer = android.media.MediaPlayer().apply {
                                setDataSource(rec.file.absolutePath)
                                prepare()
                                start()
                                setOnCompletionListener { stopPlayer(); refreshList() }
                            }
                            playingFile = rec.file.absolutePath
                        }
                        refreshList()
                    }

                    v.findViewById<android.widget.ImageView>(R.id.ivDeleteRecording).setOnClickListener {
                        stopPlayer()
                        rec.file.delete()
                        refreshList()
                    }
                    return v
                }
            }
        }

        refreshList()

        // ── Timer runnable ──
        val timerRunnable = object : Runnable {
            override fun run() {
                val elapsed = ((System.currentTimeMillis() - recordStart) / 1000).toInt()
                tvTimer.text = "%02d:%02d".format(elapsed / 60, elapsed % 60)
                handler.postDelayed(this, 500)
            }
        }

        // ── Record button ──
        btnRecord.setOnClickListener {
            if (isRecording) {
                // Stop recording
                val elapsed = ((System.currentTimeMillis() - recordStart) / 1000).toInt()
                try { mediaRecorder?.stop() } catch (_: Exception) {}
                mediaRecorder?.release()
                mediaRecorder = null
                handler.removeCallbacks(timerRunnable)
                isRecording = false
                tvTimer.text = "00:00"
                tvStatus.text = "Tap to record"
                btnRecord.setBackgroundTintList(android.content.res.ColorStateList.valueOf(
                    android.graphics.Color.parseColor("#FF3B30")))
                refreshList()
            } else {
                // Start recording
                stopPlayer()
                longPressCount = 0  // reset on normal tap
                val ts   = System.currentTimeMillis()
                val file = java.io.File(recDir, "VoiceMemo_${ts}_0.m4a")
                try {
                    @Suppress("DEPRECATION")
                    mediaRecorder = if (android.os.Build.VERSION.SDK_INT >= 31)
                        android.media.MediaRecorder(this)
                    else android.media.MediaRecorder()
                    mediaRecorder!!.apply {
                        setAudioSource(android.media.MediaRecorder.AudioSource.MIC)
                        setOutputFormat(android.media.MediaRecorder.OutputFormat.MPEG_4)
                        setAudioEncoder(android.media.MediaRecorder.AudioEncoder.AAC)
                        setAudioSamplingRate(44100)
                        setAudioEncodingBitRate(128000)
                        setOutputFile(file.absolutePath)
                        prepare()
                        start()
                    }
                    recordStart = System.currentTimeMillis()
                    isRecording = true
                    tvStatus.text = "● Recording…"
                    btnRecord.setBackgroundTintList(android.content.res.ColorStateList.valueOf(
                        android.graphics.Color.parseColor("#636366")))
                    handler.post(timerRunnable)
                } catch (e: Exception) {
                    Toast.makeText(this, "Microphone unavailable.", Toast.LENGTH_SHORT).show()
                }
            }
        }

        // ── Long-press record = unlock check ──
        btnRecord.setOnLongClickListener {
            longPressCount++
            vibrate(40)
            handleInput(longPressCount.toString(), "RECORDER")
            true
        }
    }


    private fun setupCalendar() {
        setContentView(R.layout.activity_cloak_calendar)
        val calendar = findViewById<CalendarView>(R.id.calendarView)
        calendar?.setOnDateChangeListener { _, year, month, dayOfMonth ->
            val dateStr = String.format("%02d-%02d", dayOfMonth, month + 1)
            handleInput(dateStr, "CALENDAR")
        }
    }

    private fun setupCurrency() {
        setContentView(R.layout.activity_cloak_weather)
        val tvCity    = findViewById<TextView>(R.id.tvCity)
        val tvTemp    = findViewById<TextView>(R.id.tvTemp)
        val tvDesc    = findViewById<android.widget.TextView>(R.id.tvCurrencyDesc)
        val ivRefresh = findViewById<ImageView>(R.id.ivWeatherRefresh)
        var tapCount  = 0

        tvCity.text = "Exchange Rates"
        tvTemp.text = "--"
        tvDesc?.text = "Tap refresh to load rates"

        fun fetchRates() {
            tvTemp.text = "…"
            Thread {
                try {
                    val url  = java.net.URL("https://open.er-api.com/v6/latest/USD")
                    val conn = url.openConnection() as java.net.HttpURLConnection
                    conn.connectTimeout = 8_000
                    conn.readTimeout    = 8_000
                    val json = conn.inputStream.bufferedReader().readText()
                    conn.disconnect()

                    // Parse a few key pairs from the JSON manually (no extra lib needed)
                    fun parseRate(key: String): String {
                        val pattern = Regex("\"$key\"\\s*:\\s*([0-9.]+)")
                        return pattern.find(json)?.groupValues?.get(1)
                            ?.toDoubleOrNull()?.let { "%.4f".format(it) } ?: "N/A"
                    }

                    val eur = parseRate("EUR")
                    val gbp = parseRate("GBP")
                    val inr = parseRate("INR")
                    val jpy = parseRate("JPY")
                    val aed = parseRate("AED")

                    runOnUiThread {
                        tvTemp.text = "1 USD"
                        tvDesc?.text =
                            "EUR  $eur\n" +
                            "GBP  $gbp\n" +
                            "INR  $inr\n" +
                            "JPY  $jpy\n" +
                            "AED  $aed"
                    }
                } catch (e: Exception) {
                    runOnUiThread {
                        tvTemp.text  = "--"
                        tvDesc?.text = "No connection"
                    }
                }
            }.start()
        }

        fetchRates()

        ivRefresh?.setOnClickListener {
            tapCount++
            handleInput(tapCount.toString(), "WEATHER")
            vibrate(20)
            it.animate().rotationBy(360f).setDuration(500).start()
            fetchRates()
        }
    }

    private fun setupConverter() {
        setContentView(R.layout.activity_cloak_converter)
        val etValue = findViewById<EditText>(R.id.etInput)
        val ivConvert = findViewById<ImageView>(R.id.ivConvert)
        val tvOutput = findViewById<TextView>(R.id.tvOutput)

        ivConvert?.setOnClickListener {
            val input = etValue?.text?.toString()?.trim() ?: ""
            val meters = input.toDoubleOrNull()
            if (meters != null) {
                tvOutput?.text = "%.2f ft".format(meters * 3.28084)
            }
            handleInput(input, "CONVERTER")
            Toast.makeText(this, "Units Converted", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onResume() {
        super.onResume()
        if (isBrickBreakerSelected) {
            activeBrickBreakerView?.start()
        }
    }

    override fun onPause() {
        activeBrickBreakerView?.pause()
        super.onPause()
    }

    private fun setupGameCloak() {
        setContentView(R.layout.activity_cloak_game)

        val layoutArcadeTitle = findViewById<View>(R.id.layoutArcadeTitle)
        val tvGameScore = findViewById<TextView>(R.id.tvGameScore)
        val tvGameHighScore = findViewById<TextView>(R.id.tvGameHighScore)
        val btnResetGame = findViewById<View>(R.id.btnResetGame)

        val btnTabBlockBlast = findViewById<TextView>(R.id.btnTabBlockBlast)
        val btnTabBrickBreaker = findViewById<TextView>(R.id.btnTabBrickBreaker)

        val blockBlastView = findViewById<BlockBlastView>(R.id.blockBlastView)
        val brickBreakerView = findViewById<BrickBreakerView>(R.id.brickBreakerView)
        activeBrickBreakerView = brickBreakerView

        val gamePrefs = getSharedPreferences("ArcadeGamePrefs", Context.MODE_PRIVATE)
        var bestBlockBlast = gamePrefs.getInt("HIGH_SCORE_BLOCK_BLAST", 0)
        var bestBrickBreaker = gamePrefs.getInt("HIGH_SCORE_BRICK_BREAKER", 0)
        var activeTab = 0

        fun refreshScoreHeader(currentScore: Int) {
            tvGameScore?.text = currentScore.toString()
            if (activeTab == 0) {
                if (currentScore > bestBlockBlast) {
                    bestBlockBlast = currentScore
                    gamePrefs.edit().putInt("HIGH_SCORE_BLOCK_BLAST", bestBlockBlast).apply()
                }
                tvGameHighScore?.text = bestBlockBlast.toString()
            } else {
                if (currentScore > bestBrickBreaker) {
                    bestBrickBreaker = currentScore
                    gamePrefs.edit().putInt("HIGH_SCORE_BRICK_BREAKER", bestBrickBreaker).apply()
                }
                tvGameHighScore?.text = bestBrickBreaker.toString()
            }
        }

        // Covert 4-Tap Bypass Key on Header Title
        var tapCount = 0
        var lastTapTime = 0L
        layoutArcadeTitle?.setOnClickListener {
            val now = System.currentTimeMillis()
            tapCount = if (now - lastTapTime < 1000L) tapCount + 1 else 1
            lastTapTime = now

            if (tapCount >= 4) {
                tapCount = 0
                vibrate(40)
                val padH = (20 * resources.displayMetrics.density).toInt()
                val padV = (12 * resources.displayMetrics.density).toInt()
                val container = FrameLayout(this).apply {
                    setPadding(padH, padV, padH, 0)
                }
                val input = EditText(this).apply {
                    hint = "Passcode"
                    setTextColor(Color.WHITE)
                    setHintTextColor(Color.parseColor("#64748B"))
                    setBackgroundResource(R.drawable.bg_game_stat_pill)
                    val innerPad = (12 * resources.displayMetrics.density).toInt()
                    setPadding(innerPad, innerPad, innerPad, innerPad)
                    setSingleLine(true)
                    inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
                }
                container.addView(input)
                com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
                    .setTitle("Studio Verification")
                    .setMessage("Enter access passcode to continue:")
                    .setView(container)
                    .setPositiveButton("Unlock") { _, _ ->
                        handleInput(input.text.toString().trim(), "GAME")
                    }
                    .setNegativeButton("Cancel", null)
                    .show()
            }
        }

        fun selectTab(selected: Int) {
            activeTab = selected
            isBrickBreakerSelected = (selected == 1)

            blockBlastView?.visibility = if (selected == 0) View.VISIBLE else View.GONE
            brickBreakerView?.visibility = if (selected == 1) View.VISIBLE else View.GONE

            if (selected == 0) {
                btnTabBlockBlast?.setBackgroundResource(R.drawable.bg_game_tab_active)
                btnTabBlockBlast?.setTextColor(Color.WHITE)
                btnTabBrickBreaker?.setBackgroundColor(Color.TRANSPARENT)
                btnTabBrickBreaker?.setTextColor(Color.parseColor("#94A3B8"))
                brickBreakerView?.pause()
                refreshScoreHeader(blockBlastView?.getCurrentScore() ?: 0)
            } else {
                btnTabBrickBreaker?.setBackgroundResource(R.drawable.bg_game_tab_active)
                btnTabBrickBreaker?.setTextColor(Color.WHITE)
                btnTabBlockBlast?.setBackgroundColor(Color.TRANSPARENT)
                btnTabBlockBlast?.setTextColor(Color.parseColor("#94A3B8"))
                brickBreakerView?.start()
                refreshScoreHeader(brickBreakerView?.getCurrentScore() ?: 0)
            }
        }

        btnTabBlockBlast?.setOnClickListener { selectTab(0) }
        btnTabBrickBreaker?.setOnClickListener { selectTab(1) }

        blockBlastView?.onScoreChanged = { score ->
            if (activeTab == 0) refreshScoreHeader(score)
        }
        brickBreakerView?.onScoreChanged = { score ->
            if (activeTab == 1) refreshScoreHeader(score)
        }

        btnResetGame?.setOnClickListener {
            vibrate(15)
            UiSoundManager.play(this, UiSoundManager.UiSound.TAP)
            if (activeTab == 0) {
                blockBlastView?.resetGame()
            } else {
                brickBreakerView?.resetGame()
            }
        }

        selectTab(0)
    }


    private fun unlock(goToSettings: Boolean = false) {
        val sharedPref = getSharedPreferences("PsiRaPrefs", Context.MODE_PRIVATE)
        vibrate(150)
        UiSoundManager.play(this, UiSoundManager.UiSound.VAULT_UNLOCK)
        val autoCount = sharedPref.getInt("AUTO_LOGIN_COUNT", 0)
        
        if (autoCount >= 10 && !goToSettings) {
            Toast.makeText(this, "⚠ LOGIC LOCK: Manual Verification Required", Toast.LENGTH_LONG).show()
            val intent = Intent(this, LoginActivity::class.java)
            intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
            startActivity(intent)
        } else {
            val destination = if (goToSettings) SettingsActivity::class.java else getSmartDestination(this)
            val intent = Intent(this, destination)
            intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
            startActivity(intent)
        }
        finish()
    }
}
