package com.microsoft.louncher.pro

import android.app.AlertDialog
import android.content.Context
import android.content.SharedPreferences
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.media.MediaPlayer
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.*
import java.util.*

object FeaturesManager {
    private const val REMINDER_PREFS = "ReminderPrefs"
    private var reminderHandler = Handler(Looper.getMainLooper())
    private var activeReminders = mutableMapOf<String, Runnable>()
    private var mediaPlayer: MediaPlayer? = null

    fun init(context: Context) {
        startAllEnabledReminders(context)
    }

    fun runAdvancedCleanup(context: Context) {
        Toast.makeText(context, "Advanced Memory Optimization in progress...", Toast.LENGTH_SHORT).show()
    }

    // --- FIXED SOUND LOGIC ---
    private fun playReminderSound(context: Context) {
        try {
            stopReminderSound()

            mediaPlayer = MediaPlayer()
            val descriptor = context.assets.openFd("alert_warning.mp3")
            mediaPlayer?.setDataSource(descriptor.fileDescriptor, descriptor.startOffset, descriptor.length)
            descriptor.close()
            
            // Alarm stream use kiya hai taake silent mode par bhi baje (agar settings allow karein)
            mediaPlayer?.setAudioStreamType(AudioManager.STREAM_ALARM)
            
            mediaPlayer?.setOnPreparedListener { mp ->
                mp.isLooping = false
                mp.start()
            }
            
            mediaPlayer?.prepareAsync() 
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private fun stopReminderSound() {
        try {
            mediaPlayer?.let {
                if (it.isPlaying) {
                    it.stop()
                }
                it.release()
            }
            mediaPlayer = null
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    // --- REMINDER DIALOGS ---

    fun showSetReminderDialog(context: Context) {
        val layout = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(50, 40, 50, 40)
        }

        val input = EditText(context).apply { 
            hint = "Type your reminder here..."
            setPadding(20, 20, 20, 20)
        }

        val durationSpinner = Spinner(context)
        val durations = arrayOf(
            "Every 2 minutes", "Every 5 minutes", "Every 10 minutes", "Every 15 minutes", 
            "Every 20 minutes", "Every 25 minutes", "Every 30 minutes", "Every 35 minutes", 
            "Every 40 minutes", "Every 45 minutes", "Every 50 minutes", "Every 55 minutes", 
            "Every 1 hour", "Every 2 hours", "Every 10 hours", "Every 20 hours", 
            "Every 22 hours", "1 Day", "Every 2 days", "Every 3 days", "Every 5 days", 
            "Every 10 days", "Every 15 days", "Every 20 days", "Every 30 days"
        )

        durationSpinner.adapter = ArrayAdapter(context, android.R.layout.simple_spinner_dropdown_item, durations)

        layout.addView(TextView(context).apply { text = "What to remind?"; setTextColor(Color.BLACK); textSize = 16f })
        layout.addView(input)
        layout.addView(TextView(context).apply { text = "\nSelect Interval:"; setTextColor(Color.BLACK); textSize = 16f })
        layout.addView(durationSpinner)

        AlertDialog.Builder(context)
            .setTitle("Schedule Reminder")
            .setView(layout)
            .setPositiveButton("Set Reminder") { _, _ ->
                val text = input.text.toString()
                val selectedInterval = durations[durationSpinner.selectedItemPosition]
                if (text.isNotEmpty()) {
                    saveReminder(context, text, selectedInterval)
                } else {
                    Toast.makeText(context, "Please type something", Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    fun showReminderHistory(context: Context) {
        val prefs = context.getSharedPreferences(REMINDER_PREFS, Context.MODE_PRIVATE)
        val ids = prefs.getStringSet("all_ids", emptySet()) ?: emptySet()
        
        val layout = LinearLayout(context).apply { 
            orientation = LinearLayout.VERTICAL
            setPadding(40, 40, 40, 40)
        }

        if (ids.isEmpty()) {
            layout.addView(TextView(context).apply { 
                text = "No reminders set yet."
                gravity = Gravity.CENTER 
                setPadding(0, 50, 0, 50)
            })
        }

        ids.forEach { id ->
            val row = LinearLayout(context).apply { 
                orientation = LinearLayout.HORIZONTAL
                setPadding(0, 20, 0, 20)
                gravity = Gravity.CENTER_VERTICAL
            }
            val info = TextView(context).apply { 
                text = "${prefs.getString("text_$id", "")}\n[${prefs.getString("interval_$id", "")}]"
                setTextColor(Color.BLACK)
                layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
            }
            val sw = Switch(context).apply {
                isChecked = prefs.getBoolean("status_$id", false)
                setOnCheckedChangeListener { _, isChecked ->
                    prefs.edit().putBoolean("status_$id", isChecked).apply()
                    if (isChecked) {
                        val txt = prefs.getString("text_$id", "") ?: ""
                        val interval = prefs.getString("interval_$id", "") ?: ""
                        scheduleReminder(context, id, txt, intervalToMillis(interval))
                    } else {
                        activeReminders[id]?.let { reminderHandler.removeCallbacks(it) }
                    }
                }
            }
            row.addView(info); row.addView(sw)
            layout.addView(row)
        }

        val scroll = ScrollView(context).apply { addView(layout) }
        AlertDialog.Builder(context).setTitle("Reminder History").setView(scroll).setPositiveButton("Close", null).show()
    }

    private fun saveReminder(context: Context, text: String, intervalStr: String) {
        val prefs = context.getSharedPreferences(REMINDER_PREFS, Context.MODE_PRIVATE)
        val id = System.currentTimeMillis().toString()
        val allIds = prefs.getStringSet("all_ids", mutableSetOf())?.toMutableSet() ?: mutableSetOf()
        allIds.add(id)

        prefs.edit().apply {
            putString("text_$id", text)
            putString("interval_$id", intervalStr)
            putBoolean("status_$id", true)
            putStringSet("all_ids", allIds)
            apply()
        }
        scheduleReminder(context, id, text, intervalToMillis(intervalStr))
        Toast.makeText(context, "Reminder Set", Toast.LENGTH_SHORT).show()
    }

    private fun intervalToMillis(interval: String): Long {
        val value = interval.filter { it.isDigit() }.toLongOrNull() ?: 2
        return when {
            interval.contains("minute") -> value * 60 * 1000
            interval.contains("hour") -> value * 60 * 60 * 1000
            interval.contains("Day") || interval.contains("days") -> value * 24 * 60 * 60 * 1000
            else -> 2 * 60 * 1000
        }
    }

    private fun scheduleReminder(context: Context, id: String, text: String, delay: Long) {
        activeReminders[id]?.let { reminderHandler.removeCallbacks(it) } 

        val runnable = object : Runnable {
            override fun run() {
                val prefs = context.getSharedPreferences(REMINDER_PREFS, Context.MODE_PRIVATE)
                if (!prefs.getBoolean("status_$id", false)) return

                showSystemWidePopup(context, text)
                reminderHandler.postDelayed(this, delay)
            }
        }
        activeReminders[id] = runnable
        reminderHandler.postDelayed(runnable, delay)
    }

    private fun showSystemWidePopup(context: Context, message: String) {
        playReminderSound(context)

        val wm = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) 
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY else WindowManager.LayoutParams.TYPE_PHONE,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply { 
            gravity = Gravity.TOP
            y = 100
        }

        val mainContainer = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(40, 40, 40, 40)
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#E6000000"))
                cornerRadius = 30f
            }
        }

        val txt = TextView(context).apply {
            text = "🔔 $message"
            setTextColor(Color.WHITE)
            textSize = 16f
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        }

        val btn = Button(context).apply {
            text = "OK"
            setTextColor(Color.YELLOW)
            setBackgroundColor(Color.TRANSPARENT)
            setOnClickListener { 
                stopReminderSound()
                try { wm.removeView(mainContainer) } catch (e: Exception) {}
            }
        }

        mainContainer.addView(txt)
        mainContainer.addView(btn)
        
        try { 
            wm.addView(mainContainer, params) 
        } catch (e: Exception) {
            Toast.makeText(context, "Reminder: $message", Toast.LENGTH_LONG).show()
        }
    }

    private fun startAllEnabledReminders(context: Context) {
        val prefs = context.getSharedPreferences(REMINDER_PREFS, Context.MODE_PRIVATE)
        val ids = prefs.getStringSet("all_ids", emptySet()) ?: emptySet()
        ids.forEach { id ->
            if (prefs.getBoolean("status_$id", false)) {
                val text = prefs.getString("text_$id", "") ?: ""
                val interval = prefs.getString("interval_$id", "") ?: ""
                scheduleReminder(context, id, text, intervalToMillis(interval))
            }
        }
    }
}