<package com.microsoft.louncher.pro

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import java.util.*

class FitnessActivity : AppCompatActivity(), SensorEventListener {

    private var waterCount = 0
    private var totalSteps = 0
    private var caffeineCups = 0
    private var currentWeight = 70f
    private lateinit var sharedPrefs: android.content.SharedPreferences
    
    private var seconds = 0
    private var running = false
    private var workoutSets = 0
    private lateinit var tvStopwatch: TextView
    private lateinit var tvStepsDisplay: TextView
    private lateinit var pbSteps: ProgressBar

    private var sensorManager: SensorManager? = null
    private var magnitudePrevious = 0f

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        sharedPrefs = getSharedPreferences("FitnessPrefs", Context.MODE_PRIVATE)
        waterCount = sharedPrefs.getInt("water_count", 0)
        totalSteps = sharedPrefs.getInt("step_count", 0)
        caffeineCups = sharedPrefs.getInt("caffeine_count", 0)
        currentWeight = sharedPrefs.getFloat("user_weight", 70f)
        
        sensorManager = getSystemService(Context.SENSOR_SERVICE) as SensorManager

        val scrollView = ScrollView(this)
        val rootLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#F0F2F5"))
            setPadding(40, 60, 40, 100)
        }
        scrollView.addView(rootLayout)

        // --- 1. HEALTH TIP ---
        rootLayout.addView(createTitle("💡 Daily Health Tip", "#455A64"))
        val tips = arrayOf("Drink water before meals", "Take the stairs", "Sleep in complete darkness", "Limit salt intake")
        rootLayout.addView(createResultText(tips.random()).apply { setTypeface(null, Typeface.ITALIC) })

        // --- 2. STEP TRACKER & GOAL (Feature 1, 2, 7) ---
        rootLayout.addView(createTitle("🏃 Step Progress (Goal: 10k)", "#D32F2F"))
        tvStepsDisplay = createResultText("$totalSteps / 10,000 Steps").apply { textSize = 22f; setTypeface(null, Typeface.BOLD) }
        pbSteps = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 10000
            progress = totalSteps
            progressDrawable.setColorFilter(Color.RED, android.graphics.PorterDuff.Mode.SRC_IN)
        }
        val tvDist = createResultText("Distance: ${String.format("%.2f", totalSteps * 0.00076)} km | Burned: ${totalSteps / 20} kcal")
        rootLayout.addAll(tvStepsDisplay, pbSteps, tvDist)
        rootLayout.addView(createSmallButton("Reset Steps") { 
            totalSteps = 0; updateStepUI()
        })
        rootLayout.addView(createDivider())

        // --- 3. BMI & HEALTH RATIOS (Feature 3, 4, 9, 16) ---
        rootLayout.addView(createTitle("⚖️ Advanced Body Metrics", "#303F9F"))
        val etW = createEditText("Weight (kg)").apply { setText(currentWeight.toString()) }
        val etH = createEditText("Height (cm)")
        val tvBodyRes = createResultText("Enter details for BMI, BMR & Fat %")
        val btnCalcBody = createButton("Calculate All Metrics", "#3F51B5") {
            val w = etW.text.toString().toFloatOrNull() ?: 0f
            val h = etH.text.toString().toFloatOrNull() ?: 0f
            if (w > 0 && h > 0) {
                val bmi = w / ((h / 100) * (h / 100))
                val bmr = (10 * w) + (6.25 * h) - (5 * 20) + 5 // Simplified BMR
                val ibw = 50 + 0.91 * (h - 152.4) // Ideal Weight
                tvBodyRes.text = String.format("BMI: %.1f | BMR: %.0f kcal\nIdeal Weight: %.1f kg\nFat Est: %.1f%%", bmi, bmr, ibw, (1.20 * bmi) + (0.23 * 20) - 16.2)
                sharedPrefs.edit().putFloat("user_weight", w).apply()
            }
        }
        rootLayout.addAll(etW, etH, btnCalcBody, tvBodyRes, createDivider())

        // --- 4. HYDRATION & CAFFEINE (Feature 10, 6) ---
        rootLayout.addView(createTitle("💧 Hydration & ☕ Caffeine", "#0288D1"))
        val tvWater = createResultText("Water: $waterCount/8 | Caffeine: $caffeineCups/3 Cups")
        val waterBar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply { max = 8; progress = waterCount }
        val btnRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        btnRow.addAll(
            createSmallButton("+ Water") { waterCount++; tvWater.text = "Water: $waterCount/8 | Caffeine: $caffeineCups/3 Cups"; waterBar.progress = waterCount; saveIntake() },
            createSmallButton("+ Coffee") { caffeineCups++; tvWater.text = "Water: $waterCount/8 | Caffeine: $caffeineCups/3 Cups"; saveIntake() }
        )
        rootLayout.addAll(tvWater, waterBar, btnRow, createDivider())

        // --- 5. WORKOUT TIMER & SETS (Feature 11, 12) ---
        rootLayout.addView(createTitle("⏱️ Workout Pro Timer", "#388E3C"))
        tvStopwatch = createResultText("00:00:00").apply { textSize = 28f }
        val tvSets = createResultText("Current Sets Completed: $workoutSets")
        val timerRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        timerRow.addAll(
            createSmallButton("Start") { running = true },
            createSmallButton("Pause") { running = false },
            createSmallButton("+Set") { workoutSets++; tvSets.text = "Current Sets Completed: $workoutSets" }
        )
        rootLayout.addAll(tvStopwatch, tvSets, timerRow, createSmallButton("Clear Timer") { running = false; seconds = 0; workoutSets = 0; tvSets.text = "Sets: 0" })
        rootLayout.addView(createDivider())

        // --- 6. NUTRIENT & CALORIE LOG (Feature 8, 14, 15) ---
        rootLayout.addView(createTitle("🍎 Nutrition & Heart Range", "#5D4037"))
        val tvNutrient = createResultText("Protein Needed: ${(currentWeight * 1.2).toInt()}g/day\nCardio Target: 130-150 BPM")
        rootLayout.addAll(tvNutrient, createDivider())

        // --- 7. MENTAL HEALTH & LOGS (Feature 17, 18, 19, 20) ---
        rootLayout.addView(createTitle("🧠 Mind & Vital Signs", "#7B1FA2"))
        val tvMood = createResultText("How are you feeling today?")
        val moodSpinner = Spinner(this).apply {
            adapter = ArrayAdapter(this@FitnessActivity, android.R.layout.simple_spinner_dropdown_item, arrayOf("Energetic", "Tired", "Stressed", "Happy"))
        }
        val btnBreathe = createButton("2-Min Deep Breathing", "#9C27B0") { 
            Toast.makeText(this, "Inhale... Exhale... Focus on your breath", Toast.LENGTH_LONG).show()
        }
        val tvScore = createResultText("Overall Health Score: ${calculateHealthScore()}/100").apply { setTextColor(Color.BLUE) }
        rootLayout.addAll(tvMood, moodSpinner, btnBreathe, tvScore, createDivider())

        // --- 8. MEDICINE & VITAL LOGS (Feature 13) ---
        rootLayout.addView(createTitle("💊 Vital Logs", "#00796B"))
        val etVital = createEditText("Sugar/BP/Medicine Name")
        rootLayout.addView(createButton("Save Vital Entry", "#009688") {
            Toast.makeText(this, "Vital Data Logged in History", Toast.LENGTH_SHORT).show()
        })

        runTimer()
        setContentView(scrollView)
    }

    private fun updateStepUI() {
        tvStepsDisplay.text = "$totalSteps / 10,000 Steps"
        pbSteps.progress = totalSteps
        sharedPrefs.edit().putInt("step_count", totalSteps).apply()
    }

    private fun saveIntake() {
        sharedPrefs.edit().putInt("water_count", waterCount).putInt("caffeine_count", caffeineCups).apply()
    }

    private fun calculateHealthScore(): Int {
        var score = 20 // Base score
        if (totalSteps > 5000) score += 30
        if (waterCount >= 6) score += 25
        if (caffeineCups < 3) score += 15
        if (workoutSets > 0) score += 10
        return score
    }

    override fun onSensorChanged(event: SensorEvent?) {
        if (event?.sensor?.type == Sensor.TYPE_ACCELEROMETER) {
            val magnitude = Math.sqrt((event.values[0]*event.values[0] + event.values[1]*event.values[1] + event.values[2]*event.values[2]).toDouble()).toFloat()
            if (magnitude - magnitudePrevious > 6) {
                totalSteps++
                updateStepUI()
            }
            magnitudePrevious = magnitude
        }
    }

    private fun runTimer() {
        val handler = Handler(Looper.getMainLooper())
        handler.post(object : Runnable {
            override fun run() {
                val h = seconds / 3600; val m = (seconds % 3600) / 60; val s = seconds % 60
                tvStopwatch.text = String.format("%02d:%02d:%02d", h, m, s)
                if (running) seconds++; handler.postDelayed(this, 1000)
            }
        })
    }

    // --- HELPERS ---
    private fun LinearLayout.addAll(vararg views: View) = views.forEach { addView(it) }
    private fun createTitle(t: String, c: String) = TextView(this).apply { text = t; textSize = 18f; setTextColor(Color.parseColor(c)); gravity = Gravity.CENTER; setTypeface(null, Typeface.BOLD); setPadding(0, 40, 0, 15) }
    private fun createEditText(h: String) = EditText(this).apply { hint = h; inputType = 8194; gravity = Gravity.CENTER; background = null }
    private fun createButton(t: String, c: String, action: () -> Unit) = Button(this).apply { text = t; setBackgroundColor(Color.parseColor(c)); setTextColor(Color.WHITE); setOnClickListener { action() } }
    private fun createSmallButton(t: String, action: () -> Unit) = Button(this).apply { text = t; setOnClickListener { action() }; layoutParams = LinearLayout.LayoutParams(0, -2, 1f) }
    private fun createResultText(t: String) = TextView(this).apply { text = t; textSize = 16f; gravity = Gravity.CENTER; setPadding(0, 5, 0, 15); setTextColor(Color.BLACK) }
    private fun createDivider() = View(this).apply { layoutParams = LinearLayout.LayoutParams(-1, 3).apply { setMargins(0, 30, 0, 30) }; setBackgroundColor(Color.parseColor("#BDBDBD")) }

    override fun onResume() { super.onResume(); sensorManager?.registerListener(this, sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER), 3) }
    override fun onPause() { super.onPause(); sensorManager?.unregisterListener(this) }
    override fun onAccuracyChanged(s: Sensor?, a: Int) {}
}