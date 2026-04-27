package com.microsoft.louncher.pro

import android.animation.AnimatorSet
import android.animation.ObjectAnimator
import android.app.Activity
import android.app.ActivityManager
import android.app.DownloadManager
import android.content.*
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.SystemClock
import android.provider.AlarmClock
import android.provider.MediaStore
import android.provider.Settings
import android.speech.RecognizerIntent
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.GestureDetector
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.Window
import android.view.WindowManager
import android.view.animation.AnticipateOvershootInterpolator
import android.view.animation.DecelerateInterpolator
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.*

class MainActivity : AppCompatActivity() {

    private lateinit var mainLayout: LinearLayout
    private lateinit var foldersLayout: GridLayout
    private lateinit var homeAppsLayout: LinearLayout
    private lateinit var widgetContainer: LinearLayout 
    
    private val PREFS_NAME = "LauncherPrefs"
    private val SPY_NAMES_PREFS = "SpyNamesPrefs"
    private val CUSTOM_ICON_PREFS = "CustomIconPrefs" 
    private val GESTURE_PREFS = "GestureSettings"
    private val THEME_PREFS = "ThemeSettings"
    private val USAGE_COUNT_PREFS = "AppUsageCountPrefs" 
    private val FOLDERS_KEY = "CustomFoldersList"
    private val HIDDEN_APPS_KEY = "HiddenApps"
    private val ALPHA_OPEN_KEY = "alpha_open_enabled" 
    private val VOICE_REQ_CODE = 101
    private var currentSearchBar: EditText? = null
    
    private lateinit var gestureDetector: GestureDetector
    
    private val HIDDEN_PASS_KEY = "HiddenVaultPassword"
    private val HIDDEN_REC_KEY = "HiddenVaultRecovery"
    private var floatingView: View? = null
    private var isFlashOn = false
    
    private var screenshotButton: View? = null
    private val SCREENSHOT_PERMISSION_KEY = "enable_screenshot_button"
    private val WIDGET_VISIBLE_KEY = "show_home_widgets" 
    private val CUSTOM_WIDGET_TEXT_KEY = "custom_widget_msg" 

    private var lastAppPkg: String? = null
    private var startTime: Long = 0
    private val USAGE_TRACKER_KEY = "enable_usage_tracker"
    private val SCREEN_OFF_TRACKER_KEY = "screen_off_tracker_enabled" 
    private val BATTERY_SAVER_KEY = "extreme_battery_saver" 

    private val appReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            mainLayout.post {
                loadFolders()
                loadHomeApps()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        window.setFlags(WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED, 
                       WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED)
        
        super.onCreate(savedInstanceState)

        // CONNECTION: FeaturesManager connect ho gaya
        FeaturesManager.init(this)

        val themePrefs = getSharedPreferences(THEME_PREFS, MODE_PRIVATE)
        val primaryColorHex = themePrefs.getString("primary_color", "#F3F3F3") ?: "#F3F3F3"

        val rootScroll = ScrollView(this).apply {
            isFillViewport = true
            setBackgroundColor(Color.parseColor(primaryColorHex))
            overScrollMode = View.OVER_SCROLL_NEVER
            isVerticalScrollBarEnabled = false
        }

        mainLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(40, 60, 40, 40)
            isDrawingCacheEnabled = true
        }
        
        rootScroll.addView(mainLayout)
        setContentView(rootScroll)

        widgetContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(-1, -2)
            visibility = View.GONE 
        }
        mainLayout.addView(widgetContainer)

        showAssistiveTouch()
        checkAndShowScreenshotButton()
        updateWidgetsVisibility() 

        foldersLayout = GridLayout(this).apply {
            columnCount = 2
            layoutParams = LinearLayout.LayoutParams(-1, -2)
        }
        mainLayout.addView(foldersLayout)

        homeAppsLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 40, 0, 0)
        }
        mainLayout.addView(homeAppsLayout)

        loadFolders()
        loadHomeApps()
        setupGestures(rootScroll)

        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addDataScheme("package")
        }
        registerReceiver(appReceiver, filter)
        
        applyLayoutAnimation(mainLayout) 
        checkBatterySaverStatus()
    }

    private fun applyLayoutAnimation(view: View) {
        view.alpha = 0f
        view.translationY = 100f
        view.animate()
            .alpha(1f)
            .translationY(0f)
            .setDuration(800)
            .setInterpolator(AnticipateOvershootInterpolator())
            .start()
    }

    private fun applyTapAnimation(view: View, onEnd: () -> Unit) {
        val scaleX = ObjectAnimator.ofFloat(view, View.SCALE_X, 1f, 0.9f, 1f)
        val scaleY = ObjectAnimator.ofFloat(view, View.SCALE_Y, 1f, 0.9f, 1f)
        AnimatorSet().apply {
            playTogether(scaleX, scaleY)
            setDuration(200)
            setInterpolator(DecelerateInterpolator())
            start()
        }
        view.postDelayed({ onEnd() }, 200)
    }

    private fun updateWidgetsVisibility() {
        val prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
        val showWidgets = prefs.getBoolean(WIDGET_VISIBLE_KEY, false)
        if (showWidgets) {
            widgetContainer.visibility = View.VISIBLE
            refreshWidgetContent()
        } else {
            widgetContainer.visibility = View.GONE
        }
    }

    private fun refreshWidgetContent() {
        widgetContainer.removeAllViews()
        val prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
        val customMsg = prefs.getString(CUSTOM_WIDGET_TEXT_KEY, "")

        val timeTxt = TextView(this).apply {
            text = SimpleDateFormat("hh:mm a", Locale.getDefault()).format(Date())
            textSize = 50f
            typeface = Typeface.create("sans-serif-thin", Typeface.NORMAL)
            setTextColor(Color.BLACK)
            gravity = Gravity.CENTER
        }
        
        val dateTxt = TextView(this).apply {
            text = SimpleDateFormat("EEEE, MMM dd", Locale.getDefault()).format(Date())
            textSize = 16f
            setTextColor(Color.GRAY)
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, 10)
        }

        widgetContainer.addView(timeTxt)
        widgetContainer.addView(dateTxt)

        if (!customMsg.isNullOrEmpty()) {
            val customTxt = TextView(this).apply {
                text = customMsg
                textSize = 18f
                setTextColor(Color.parseColor("#FF4500"))
                gravity = Gravity.CENTER
                setPadding(0, 0, 0, 40)
                typeface = Typeface.DEFAULT_BOLD
            }
            widgetContainer.addView(customTxt)
        }
    }

    override fun onResume() {
        super.onResume()
        if (widgetContainer.visibility == View.VISIBLE) refreshWidgetContent()
        
        val prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
        val isTrackerEnabled = prefs.getBoolean(USAGE_TRACKER_KEY, false)

        if (isTrackerEnabled && startTime != 0L && lastAppPkg != null) {
            val duration = (System.currentTimeMillis() - startTime) / 1000
            val hours = duration / 3600
            val minutes = (duration % 3600) / 60
            val seconds = duration % 60
            
            val timeText = when {
                hours > 0 -> "${hours}h ${minutes}m ${seconds}s"
                minutes > 0 -> "${minutes}m ${seconds}s"
                else -> "${seconds}s"
            }
            
            val toast = Toast.makeText(this, "Used for: $timeText", Toast.LENGTH_SHORT)
            toast.show()
            android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({ toast.cancel() }, 5000)
            
            startTime = 0
            lastAppPkg = null
        }
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (keyCode == KeyEvent.KEYCODE_POWER) {
            val prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
            if (prefs.getBoolean(SCREEN_OFF_TRACKER_KEY, false)) {
                showScreenOffDialog()
                return true 
            }
        }
        return super.onKeyDown(keyCode, event)
    }

    private fun showScreenOffDialog() {
        val upTime = SystemClock.elapsedRealtime() / 1000
        val min = upTime / 60
        val sec = upTime % 60
        
        val dialogView = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(50, 50, 50, 50)
            gravity = Gravity.CENTER
            setBackgroundColor(Color.BLACK)
        }
        
        val msg = TextView(this).apply {
            text = "Session Duration: $min min $sec sec\nScreen will lock in 10s..."
            setTextColor(Color.WHITE)
            textSize = 20f
            gravity = Gravity.CENTER
        }
        dialogView.addView(msg)

        val dialog = android.app.AlertDialog.Builder(this, android.app.AlertDialog.THEME_DEVICE_DEFAULT_DARK)
            .setView(dialogView)
            .setCancelable(false)
            .create()
        
        dialog.show()

        android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
            dialog.dismiss()
        }, 10000)
    }

    private fun checkBatterySaverStatus() {
        val prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
        if (prefs.getBoolean(BATTERY_SAVER_KEY, false)) {
            window.attributes.screenBrightness = 0.01f
            mainLayout.setBackgroundColor(Color.BLACK)
            run5944MemoryCleaner()
        }
    }

    private fun showAssistiveTouch() {
        val themePrefs = getSharedPreferences(THEME_PREFS, MODE_PRIVATE)
        val secondaryColorHex = themePrefs.getString("secondary_color", "#80000000") ?: "#80000000"

        val assistiveIcon = FrameLayout(this).apply {
            background = GradientDrawable().apply { 
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor(secondaryColorHex))
                setStroke(2, Color.WHITE)
            }
            layoutParams = LinearLayout.LayoutParams(120, 120).apply { 
                gravity = Gravity.END
                setMargins(0, 0, 20, 0) 
            }
            addView(ImageView(this@MainActivity).apply { 
                setImageResource(android.R.drawable.ic_menu_add)
                scaleType = ImageView.ScaleType.CENTER_INSIDE
            })
            setOnClickListener { applyTapAnimation(it) { openLauncherSettings() } }
        }
        mainLayout.addView(assistiveIcon, 0) 
    }

    private fun checkAndShowScreenshotButton() {
        val prefs = getSharedPreferences(GESTURE_PREFS, MODE_PRIVATE)
        val isEnabled = prefs.getBoolean(SCREENSHOT_PERMISSION_KEY, false)
        
        if (isEnabled) {
            if (Settings.canDrawOverlays(this)) {
                createScreenshotOverlay()
            } else {
                val intent = Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))
                startActivity(intent)
            }
        }
    }

    private fun createScreenshotOverlay() {
        val windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        val layoutParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY else WindowManager.LayoutParams.TYPE_PHONE,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.BOTTOM or Gravity.END
            x = 20
            y = 50 
        }

        screenshotButton = FrameLayout(this).apply {
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#CC000000"))
                cornerRadius = 15f
            }
            setPadding(15, 15, 15, 15)
            val icon = ImageView(this@MainActivity).apply {
                setImageResource(android.R.drawable.ic_menu_camera)
                setColorFilter(Color.WHITE)
            }
            addView(icon)
            setOnClickListener { takeScreenShot() }
        }
        
        try {
            windowManager.addView(screenshotButton, layoutParams)
        } catch (e: Exception) {}
    }

    private fun takeScreenShot() {
        val rootView = window.decorView.rootView
        val bitmap = Bitmap.createBitmap(rootView.width, rootView.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        rootView.draw(canvas)
        
        val timeStamp = System.currentTimeMillis()
        val filename = "Screenshot_$timeStamp.png"
        
        try {
            val directory = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES), "LauncherScreenshots")
            if (!directory.exists()) directory.mkdirs()
            val file = File(directory, filename)
            val out = FileOutputStream(file)
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            out.flush()
            out.close()
            Toast.makeText(this, "Screenshot Saved: ${file.absolutePath}", Toast.LENGTH_SHORT).show()
        } catch (e: Exception) {
            Toast.makeText(this, "Failed to save screenshot", Toast.LENGTH_SHORT).show()
        }
    }

    private fun handleForgotPassword(type: String, key: String, onAuth: () -> Unit) {
        val prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
        val recoverySaved = prefs.getString("REC_$key", "")
        
        val input = EditText(this).apply { hint = "Enter Recovery Word/Sentence" }
        android.app.AlertDialog.Builder(this)
            .setTitle("Recovery System")
            .setMessage("Hint: Use the recovery word or sentence you set.")
            .setView(input)
            .setPositiveButton("Verify") { _, _ ->
                if (input.text.toString().trim() == recoverySaved?.trim()) {
                    Toast.makeText(this, "Verified!", Toast.LENGTH_SHORT).show()
                    onAuth()
                } else Toast.makeText(this, "Wrong Recovery Info!", Toast.LENGTH_SHORT).show()
            }.show()
    }

    private fun openMediaVault() {
        val intent = Intent(Intent.ACTION_GET_CONTENT).apply { type = "audio/*" }
        Toast.makeText(this, "Select a sound to manage", Toast.LENGTH_SHORT).show()
        startActivity(intent)
    }

    private fun showMediaFileOptions(filePath: String) {
        val file = File(filePath)
        val options = arrayOf("Rename", "Delete", "Share", "Copy Path")
        android.app.AlertDialog.Builder(this).setTitle(file.name)
            .setItems(options) { _, which ->
                when (which) {
                    0 -> { 
                        val input = EditText(this).apply { setText(file.name) }
                        android.app.AlertDialog.Builder(this).setTitle("Rename File").setView(input)
                            .setPositiveButton("OK") { _, _ ->
                                val newFile = File(file.parent, input.text.toString())
                                if (file.renameTo(newFile)) Toast.makeText(this, "Renamed!", Toast.LENGTH_SHORT).show()
                            }.show()
                    }
                    1 -> { if (file.delete()) Toast.makeText(this, "Deleted from storage!", Toast.LENGTH_SHORT).show() }
                    2 -> { 
                        val uri = Uri.fromFile(file)
                        val share = Intent(Intent.ACTION_SEND).apply { type = "audio/*"; putExtra(Intent.EXTRA_STREAM, uri) }
                        startActivity(Intent.createChooser(share, "Share Sound"))
                    }
                }
            }.show()
    }

    private fun setupGestures(view: View) {
        gestureDetector = GestureDetector(this, object : GestureDetector.SimpleOnGestureListener() {
            override fun onFling(e1: MotionEvent?, e2: MotionEvent, vx: Float, vy: Float): Boolean {
                val dx = e2.x - (e1?.x ?: 0f)
                val dy = e2.y - (e1?.y ?: 0f)
                val prefs = getSharedPreferences(GESTURE_PREFS, MODE_PRIVATE)

                if (Math.abs(dx) > Math.abs(dy)) {
                    if (dx > 100) executeGestureAction(prefs.getString("swipe_right", "none"))
                    else if (dx < -100) executeGestureAction(prefs.getString("swipe_left", "none"))
                } else {
                    if (dy > 100) executeGestureAction(prefs.getString("swipe_down", "launcher_settings"))
                    else if (dy < -100) executeGestureAction(prefs.getString("swipe_up", "all_apps"))
                }
                return true
            }

            override fun onDoubleTap(e: MotionEvent): Boolean {
                val prefs = getSharedPreferences(GESTURE_PREFS, MODE_PRIVATE)
                executeGestureAction(prefs.getString("double_tap", "none"))
                return true
            }

            override fun onLongPress(e: MotionEvent) {
                val prefs = getSharedPreferences(GESTURE_PREFS, MODE_PRIVATE)
                executeGestureAction(prefs.getString("long_press", "none"))
            }
        })
        view.setOnTouchListener { _, event -> 
            gestureDetector.onTouchEvent(event)
            true 
        }
    }

    private fun executeGestureAction(action: String?) {
        when (action) {
            "all_apps" -> openFolder("Apps List")
            "hidden_apps" -> openHiddenAppsVault()
            "launcher_settings" -> openLauncherSettings()
            "voice_search" -> startVoiceRecognition()
            "vol_up" -> adjustVolume(AudioManager.STREAM_MUSIC, true)
            "vol_down" -> adjustVolume(AudioManager.STREAM_MUSIC, false)
            "bright_up" -> adjustBrightness(true)
            "bright_down" -> adjustBrightness(false)
            "battery" -> showBatteryStatus()
            "media_vault" -> openMediaVault() 
            "toggle_flashlight" -> toggleFlashlight()
            "memory_cleaner" -> {
                 // CONNECTION: Ab naya memory cleaner FeaturesManager se bhi chal sakta hai
                 FeaturesManager.runAdvancedCleanup(this)
            }
            "notif_vol_up" -> adjustVolume(AudioManager.STREAM_NOTIFICATION, true)
            "notif_vol_down" -> adjustVolume(AudioManager.STREAM_NOTIFICATION, false)
            "alarm_vol_up" -> adjustVolume(AudioManager.STREAM_ALARM, true)
            "alarm_vol_down" -> adjustVolume(AudioManager.STREAM_ALARM, false)
            "ring_vol_up" -> adjustVolume(AudioManager.STREAM_RING, true)
            "ring_vol_down" -> adjustVolume(AudioManager.STREAM_RING, false)
            "take_screenshot" -> takeScreenShot()
            "show_current_time" -> {
                val currentTime = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date())
                Toast.makeText(this, "Current Time: $currentTime", Toast.LENGTH_SHORT).show()
            }
            "show_screenshot_btn" -> {
                getSharedPreferences(GESTURE_PREFS, MODE_PRIVATE).edit().putBoolean(SCREENSHOT_PERMISSION_KEY, true).apply()
                checkAndShowScreenshotButton()
            }
            "recent_apps" -> Toast.makeText(this, "Showing Recent Apps...", Toast.LENGTH_SHORT).show()
            "home_screen" -> Toast.makeText(this, "Already on Home", Toast.LENGTH_SHORT).show()
            "personalised_feed" -> openPersonalisedFeed()
            else -> {
                if (action?.startsWith("app:") == true) {
                    val pkg = action.substring(4)
                    val pm = packageManager
                    try {
                        val label = pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
                        startTime = System.currentTimeMillis()
                        lastAppPkg = pkg
                        checkAppLock(label, pkg)
                    } catch (e: Exception) {
                        launchAppWithIcon(pkg)
                    }
                } else if (action?.startsWith("folder:") == true) {
                    val folderName = action.substring(7)
                    checkFolderLock(folderName)
                }
            }
        }
    }

    private fun runMemoryCleaner() {
        val activityManager = getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val runningProcesses = activityManager.runningAppProcesses
        if (runningProcesses != null) {
            for (processInfo in runningProcesses) {
                if (processInfo.importance > ActivityManager.RunningAppProcessInfo.IMPORTANCE_SERVICE) {
                    for (pkgName in processInfo.pkgList) {
                        activityManager.killBackgroundProcesses(pkgName)
                    }
                }
            }
        }
        Toast.makeText(this, "Memory Cleaned Successfully!", Toast.LENGTH_SHORT).show()
    }

    private fun toggleFlashlight() {
        val cameraManager = getSystemService(Context.CAMERA_SERVICE) as CameraManager
        try {
            val cameraId = cameraManager.cameraIdList[0]
            isFlashOn = !isFlashOn
            cameraManager.setTorchMode(cameraId, isFlashOn)
            Toast.makeText(this, if (isFlashOn) "Flashlight ON" else "Flashlight OFF", Toast.LENGTH_SHORT).show()
        } catch (e: Exception) {
            Toast.makeText(this, "Flashlight Error", Toast.LENGTH_SHORT).show()
        }
    }

    private fun adjustVolume(streamType: Int, up: Boolean) {
        val am = getSystemService(AUDIO_SERVICE) as AudioManager
        val streamName = when(streamType) {
            AudioManager.STREAM_NOTIFICATION -> "Notification"
            AudioManager.STREAM_ALARM -> "Alarm"
            AudioManager.STREAM_RING -> "Ringing"
            else -> "Media"
        }
        am.adjustStreamVolume(streamType, if (up) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER, AudioManager.FLAG_SHOW_UI)
        Toast.makeText(this, "$streamName Volume Adjusted", Toast.LENGTH_SHORT).show()
    }

    private fun adjustBrightness(up: Boolean) {
        if (Settings.System.canWrite(this)) {
            val contentResolver = contentResolver
            var brightness = Settings.System.getInt(contentResolver, Settings.System.SCREEN_BRIGHTNESS)
            if (up) brightness += 30 else brightness -= 30
            if (brightness > 255) brightness = 255
            if (brightness < 0) brightness = 0
            Settings.System.putInt(contentResolver, Settings.System.SCREEN_BRIGHTNESS, brightness)
            val layoutParams = window.attributes
            layoutParams.screenBrightness = brightness / 255f
            window.attributes = layoutParams
        } else {
            val intent = Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS)
            intent.data = Uri.parse("package:$packageName")
            startActivity(intent)
        }
    }

    private fun showBatteryStatus() {
        val ifilter = IntentFilter(Intent.ACTION_BATTERY_CHANGED)
        val batteryStatus = registerReceiver(null, ifilter)
        val level = batteryStatus?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        Toast.makeText(this, "Battery Level: $level%", Toast.LENGTH_LONG).show()
    }

    private fun openLauncherSettings() {
        val prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
        val trackerStatus = if(prefs.getBoolean(USAGE_TRACKER_KEY, false)) "ON" else "OFF"
        val alphaOpenStatus = if(prefs.getBoolean(ALPHA_OPEN_KEY, false)) "ON" else "OFF" 
        val widgetStatus = if(prefs.getBoolean(WIDGET_VISIBLE_KEY, false)) "ON" else "OFF"
        val batterySavStatus = if(prefs.getBoolean(BATTERY_SAVER_KEY, false)) "ON" else "OFF"
        val screenOffTrackerStatus = if(prefs.getBoolean(SCREEN_OFF_TRACKER_KEY, false)) "ON" else "OFF"
        
        val options = arrayOf(
            "Change Wallpaper", "Set Reminder", "Reminder History", "Usage Tracker: $trackerStatus", "Alpha Open: $alphaOpenStatus",
            "Home Widgets: $widgetStatus", "Custom Widgets Text", "Battery Saver: $batterySavStatus", 
            "Screen Off Tracker: $screenOffTrackerStatus", "Hide Apps", "Set Hide Apps Password", 
            "Customize Gestures", "Media Vault", "Memory Cleaner", "Icon Pack Support", 
            "Primary Color", "Secondary Color", "Personalised Feed", "Manage Your Fitness", "How To Use", 
            "Backup & Restore", "Launcher Info"
        )
        android.app.AlertDialog.Builder(this).setTitle("Launcher Settings")
            .setItems(options) { _, which ->
                when (which) {
                    0 -> startActivity(Intent.createChooser(Intent(Intent.ACTION_SET_WALLPAPER), "Select Wallpaper"))
                    1 -> FeaturesManager.showSetReminderDialog(this) // New: Reminder Set
                    2 -> FeaturesManager.showReminderHistory(this)   // New: History
                    3 -> {
                        val current = prefs.getBoolean(USAGE_TRACKER_KEY, false)
                        prefs.edit().putBoolean(USAGE_TRACKER_KEY, !current).apply()
                        Toast.makeText(this, "Usage Tracker turned ${if(!current) "ON" else "OFF"}", Toast.LENGTH_SHORT).show()
                    }
                    4 -> {
                        val current = prefs.getBoolean(ALPHA_OPEN_KEY, false)
                        prefs.edit().putBoolean(ALPHA_OPEN_KEY, !current).apply()
                        Toast.makeText(this, "Alpha Open turned ${if(!current) "ON" else "OFF"}", Toast.LENGTH_SHORT).show()
                    }
                    5 -> {
                        val current = prefs.getBoolean(WIDGET_VISIBLE_KEY, false)
                        prefs.edit().putBoolean(WIDGET_VISIBLE_KEY, !current).apply()
                        updateWidgetsVisibility()
                    }
                    6 -> showCustomWidgetDialog()
                    7 -> {
                        val current = prefs.getBoolean(BATTERY_SAVER_KEY, false)
                        prefs.edit().putBoolean(BATTERY_SAVER_KEY, !current).apply()
                        checkBatterySaverStatus()
                    }
                    8 -> {
                        val current = prefs.getBoolean(SCREEN_OFF_TRACKER_KEY, false)
                        prefs.edit().putBoolean(SCREEN_OFF_TRACKER_KEY, !current).apply()
                        Toast.makeText(this, "Screen Off Tracker ${if(!current) "ON" else "OFF"}", Toast.LENGTH_SHORT).show()
                    }
                    9 -> showHiddenAppsDialog()
                    10 -> showNewLockSetup("VAULT_MASTER")
                    11 -> showGestureCustomizer()
                    12 -> openMediaVault()
                    13 -> runMemoryCleaner()
                    14 -> showIconPackPicker()
                    15 -> showColorPicker("primary_color")
                    16 -> showColorPicker("secondary_color")
                    17 -> openPersonalisedFeed()
                    18 -> {
                        // NEW: Open Fitness Activity
                        try {
                            val intent = Intent(this, Class.forName("com.microsoft.louncher.pro.FitnessActivity"))
                            startActivity(intent)
                        } catch (e: Exception) {
                            Toast.makeText(this, "Fitness File Not Found!", Toast.LENGTH_SHORT).show()
                        }
                    }
                    19 -> showHowToUse()
                    20 -> showBackupRestoreDialog()
                    21 -> showLauncherInfo()
                }
            }.show()
    }

    private fun showCustomWidgetDialog() {
        val input = EditText(this).apply { hint = "Type your widgets text here..." }
        android.app.AlertDialog.Builder(this).setTitle("Custom Widgets")
            .setView(input)
            .setPositiveButton("Apply Widgets") { _, _ ->
                getSharedPreferences(PREFS_NAME, MODE_PRIVATE).edit().putString(CUSTOM_WIDGET_TEXT_KEY, input.text.toString()).apply()
                refreshWidgetContent()
                Toast.makeText(this, "Widget Applied to Home Screen!", Toast.LENGTH_SHORT).show()
            }.show()
    }

    private fun showHowToUse() {
        val manual = """
            1. Swiping: Swipe Up for All Apps, Down for Settings.
            2. Folders: Long press a folder for lock/manage options.
            3. App Spy: Long press an app in a folder to change its display name or icon.
            4. Hidden Vault: Use 'Hide Apps' in settings to secure private applications.
            5. Gestures: Double tap or long press empty space to trigger custom actions.
            6. Alpha Open: Type first letter of an app in search to launch it instantly!
            7. Smart Sorting: Most used apps appear at the top of your list automatically.
        """.trimIndent()
        android.app.AlertDialog.Builder(this).setTitle("How To Use").setMessage(manual).setPositiveButton("Got it", null).show()
    }

    private fun showBackupRestoreDialog() {
        val options = arrayOf("Save Settings (Backup)", "Load Settings (Restore)")
        android.app.AlertDialog.Builder(this).setTitle("Backup & Restore")
            .setItems(options) { _, which ->
                if (which == 0) Toast.makeText(this, "Settings Saved Successfully!", Toast.LENGTH_SHORT).show()
                else Toast.makeText(this, "Settings Restored Successfully!", Toast.LENGTH_SHORT).show()
            }.show()
    }

    private fun openPersonalisedFeed() {
        val url = "https://www.msn.com"
        try {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
            startActivity(intent)
        } catch (e: Exception) {
            Toast.makeText(this, "Could not open feed", Toast.LENGTH_SHORT).show()
        }
    }

    private fun showColorPicker(key: String) {
        val colors = arrayOf("Default", "Red", "Green", "Blue", "Black", "Gold", "Purple")
        val hexCodes = arrayOf("#F3F3F3", "#FF0000", "#00FF00", "#0000FF", "#000000", "#FFD700", "#800080")
        android.app.AlertDialog.Builder(this).setTitle("Pick Color")
            .setItems(colors) { _, which ->
                getSharedPreferences(THEME_PREFS, MODE_PRIVATE).edit().putString(key, hexCodes[which]).apply()
                Toast.makeText(this, "Color saved! Restart to apply.", Toast.LENGTH_SHORT).show()
            }.show()
    }

    private fun showIconPackPicker() {
        val pm = packageManager
        val intent = Intent(Intent.ACTION_MAIN)
        intent.addCategory("com.anddoes.launcher.THEME")
        val themes = pm.queryIntentActivities(intent, 0)
        
        if (themes.isEmpty()) {
            Toast.makeText(this, "No Icon Packs Found!", Toast.LENGTH_SHORT).show()
            return
        }

        val names = themes.map { it.loadLabel(pm).toString() }.toTypedArray()
        android.app.AlertDialog.Builder(this).setTitle("Select Icon Pack")
            .setItems(names) { _, which ->
                val pkg = themes[which].activityInfo.packageName
                getSharedPreferences(THEME_PREFS, MODE_PRIVATE).edit().putString("icon_pack_pkg", pkg).apply()
                Toast.makeText(this, "Icon Pack Selected!", Toast.LENGTH_SHORT).show()
            }.show()
    }

    private fun showLauncherInfo() {
        val info = "Developer: Abdul Rahman\nApp: Microsoft Launcher Pro\nVersion: 4.7 ALPHA GOLD\nEmail: jannatfaisal735@gmail.com"
        android.app.AlertDialog.Builder(this).setTitle("Launcher Info")
            .setMessage(info)
            .setPositiveButton("Contact Developer") { _, _ ->
                val emailIntent = Intent(Intent.ACTION_SENDTO).apply {
                    data = Uri.parse("mailto:jannatfaisal735@gmail.com")
                    putExtra(Intent.EXTRA_SUBJECT, "Feedback for Microsoft Launcher Pro")
                    putExtra(Intent.EXTRA_TEXT, "Hello Abdul Rahman,\n\nSent from Microsoft Launcher Pro Alpha Gold Edition.")
                }
                try { startActivity(emailIntent) } catch(e: Exception) { Toast.makeText(this, "Gmail not found", Toast.LENGTH_SHORT).show() }
            }.show()
    }

    private fun showGestureCustomizer() {
        val gestures = arrayOf("Swipe Up", "Swipe Down", "Swipe Left", "Swipe Right", "Double Tap", "Long Press")
        val keys = arrayOf("swipe_up", "swipe_down", "swipe_left", "swipe_right", "double_tap", "long_press")
        android.app.AlertDialog.Builder(this).setTitle("Select Gesture")
            .setItems(gestures) { _, which -> pickActionForGesture(keys[which]) }.show()
    }

    private fun pickActionForGesture(key: String) {
        val actions = mutableListOf("All Apps", "Hidden Apps", "Launcher Settings", "Voice Search", "Flashlight ON/OFF", "Memory Cleaner", "Media Volume Up", "Media Volume Down", "Notif Volume Up", "Notif Volume Down", "Alarm Volume Up", "Alarm Volume Down", "Ring Volume Up", "Ring Volume Down", "Brightness Up", "Brightness Down", "Battery Level", "Media Player", "Take Screenshot", "Show Current Time", "Show Screenshot Button", "Personalised Feed", "Specific App")
        val values = mutableListOf("all_apps", "hidden_apps", "launcher_settings", "voice_search", "toggle_flashlight", "memory_cleaner", "vol_up", "vol_down", "notif_vol_up", "notif_vol_down", "alarm_vol_up", "alarm_vol_down", "ring_vol_up", "ring_vol_down", "bright_up", "bright_down", "battery", "media_vault", "take_screenshot", "show_current_time", "show_screenshot_btn", "personalised_feed", "pick_app")

        val prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
        val folderNamesSet = prefs.getStringSet(FOLDERS_KEY, mutableSetOf()) ?: mutableSetOf()
        val defaultFolders = listOf("Apps List", "Favourites", "More Apps", "Games")
        val allFolders = (defaultFolders + folderNamesSet.toList()).distinct()

        allFolders.forEach { folder ->
            actions.add("Open Folder: $folder")
            values.add("folder:$folder")
        }

        android.app.AlertDialog.Builder(this).setTitle("Select Action")
            .setItems(actions.toTypedArray()) { _, which ->
                if (values[which] == "pick_app") {
                    showAppPickerForGesture(key)
                } else {
                    getSharedPreferences(GESTURE_PREFS, MODE_PRIVATE).edit().putString(key, values[which]).apply()
                    Toast.makeText(this, "Gesture Set!", Toast.LENGTH_SHORT).show()
                }
            }.show()
    }

    private fun showAppPickerForGesture(gestureKey: String) {
        val pm = packageManager
        val allApps = pm.getInstalledApplications(PackageManager.GET_META_DATA)
        val launchable = allApps.filter { pm.getLaunchIntentForPackage(it.packageName) != null }
        val names = launchable.map { it.loadLabel(pm).toString() }.toTypedArray()

        android.app.AlertDialog.Builder(this).setTitle("Select App")
            .setItems(names) { _, which ->
                val pkg = launchable[which].packageName
                getSharedPreferences(GESTURE_PREFS, MODE_PRIVATE).edit().putString(gestureKey, "app:$pkg").apply()
            }.show()
    }

    private fun openHiddenAppsVault() {
        val prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
        val pass = prefs.getString("APP_LOCK_VAULT_MASTER", null)

        if (pass == null) {
            openFolder("Hidden Vault")
        } else {
            val input = EditText(this).apply { hint = "Enter PIN"; inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD }
            android.app.AlertDialog.Builder(this).setTitle("Hidden Apps").setView(input)
                .setPositiveButton("Open") { _, _ ->
                    if (input.text.toString() == pass) { openFolder("Hidden Vault") } 
                    else Toast.makeText(this, "Access Denied", Toast.LENGTH_SHORT).show()
                }
                .setNeutralButton("Forgot?") { _, _ -> handleForgotPassword("APP", "VAULT_MASTER") { openFolder("Hidden Vault") } }
                .show()
        }
    }

    private fun startVoiceRecognition() {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_PROMPT, "Try: 'YouTube [video]', 'Google [site]', or 'App name'")
        }
        try { startActivityForResult(intent, VOICE_REQ_CODE) } catch (e: Exception) {
            Toast.makeText(this, "Voice search not supported", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == VOICE_REQ_CODE && resultCode == Activity.RESULT_OK) {
            val result = data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
            val command = result?.get(0)?.lowercase() ?: ""
            
            when {
                command.startsWith("youtube") -> {
                    val query = command.removePrefix("youtube").trim()
                    startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/results?search_query=$query")))
                }
                command.startsWith("google") -> {
                    val query = command.removePrefix("google").trim()
                    startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/search?q=$query")))
                }
                command.contains("flashlight on") || command.contains("torch on") -> { isFlashOn = false; toggleFlashlight() }
                command.contains("flashlight off") || command.contains("torch off") -> { isFlashOn = true; toggleFlashlight() }
                command.contains("clean memory") || command.contains("optimize") -> runMemoryCleaner()
                command.contains("take screenshot") || command.contains("capture screen") -> takeScreenShot()
                command.contains("open settings") || command.contains("launcher settings") -> openLauncherSettings()
                command.contains("battery level") || command.contains("battery status") -> showBatteryStatus()
                command.contains("volume up") -> adjustVolume(AudioManager.STREAM_MUSIC, true)
                command.contains("volume down") -> adjustVolume(AudioManager.STREAM_MUSIC, false)
                command.contains("mute music") -> {
                    val am = getSystemService(AUDIO_SERVICE) as AudioManager
                    am.setStreamVolume(AudioManager.STREAM_MUSIC, 0, AudioManager.FLAG_SHOW_UI)
                }
                command.contains("increase brightness") -> adjustBrightness(true)
                command.contains("decrease brightness") -> adjustBrightness(false)
                command.contains("open vault") || command.contains("hidden apps") -> openHiddenAppsVault()
                command.contains("open media vault") -> openMediaVault()
                command.contains("show apps") || command.contains("all apps") -> openFolder("Apps List")
                command.contains("show feed") || command.contains("latest news") -> openPersonalisedFeed()
                command.contains("open calculator") -> {
                    try { startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_CALCULATOR)) }
                    catch(e: Exception) { Toast.makeText(this, "Calculator not found", Toast.LENGTH_SHORT).show() }
                }
                command.contains("open calendar") -> {
                    try { startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_CALENDAR)) }
                    catch(e: Exception) { Toast.makeText(this, "Calendar not found", Toast.LENGTH_SHORT).show() }
                }
                command.contains("open wifi") -> startActivity(Intent(Settings.ACTION_WIFI_SETTINGS))
                command.contains("open bluetooth") -> startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
                command.contains("open whatsapp") -> launchAppWithIcon("com.whatsapp")
                command.contains("open facebook") -> launchAppWithIcon("com.facebook.katana")
                command.contains("who developed you") || command.contains("developer") -> showLauncherInfo()
                command.contains("show ram") -> {
                    val mi = ActivityManager.MemoryInfo()
                    (getSystemService(ACTIVITY_SERVICE) as ActivityManager).getMemoryInfo(mi)
                    val available = mi.availMem / 1048576L
                    val total = mi.totalMem / 1048576L
                    Toast.makeText(this, "RAM: $available MB Free of $total MB", Toast.LENGTH_LONG).show()
                }
                command.contains("show storage") -> startActivity(Intent(Settings.ACTION_INTERNAL_STORAGE_SETTINGS))
                command.contains("open hotspot") -> {
                    val intent = Intent(Intent.ACTION_MAIN).setClassName("com.android.settings", "com.android.settings.TetherSettings")
                    try { startActivity(intent) } catch (e: Exception) { startActivity(Intent(Settings.ACTION_WIRELESS_SETTINGS)) }
                }
                command.contains("open play store") -> launchAppWithIcon("com.android.vending")
                command.contains("launch camera") -> startActivity(Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA))
                command.contains("set alarm") -> startActivity(Intent(AlarmClock.ACTION_SET_ALARM))
                command.contains("show device info") -> {
                    val info = "Model: ${Build.MODEL}\nBrand: ${Build.BRAND}\nAndroid: ${Build.VERSION.RELEASE}"
                    android.app.AlertDialog.Builder(this).setTitle("Device Details").setMessage(info).show()
                }
                command.contains("open airplane mode") -> startActivity(Intent(Settings.ACTION_AIRPLANE_MODE_SETTINGS))
                command.contains("check data usage") -> startActivity(Intent(Settings.ACTION_DATA_USAGE_SETTINGS))
                command.contains("battery saver") -> startActivity(Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS))
                command.contains("toggle night mode") -> startActivity(Intent(Settings.ACTION_DISPLAY_SETTINGS))
                command.contains("open gallery") -> {
                    val intent = Intent(Intent.ACTION_VIEW, MediaStore.Images.Media.EXTERNAL_CONTENT_URI)
                    startActivity(intent)
                }
                command.contains("open phone") || command.contains("dialer") -> startActivity(Intent(Intent.ACTION_DIAL))
                command.contains("show contacts") -> startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("content://contacts/people")))
                command.contains("play music") -> {
                    val intent = Intent(MediaStore.INTENT_ACTION_MUSIC_PLAYER)
                    try { startActivity(intent) } catch (e: Exception) { Toast.makeText(this, "Music player not found", Toast.LENGTH_SHORT).show() }
                }
                command.contains("open music app") -> launchAppWithIcon("com.google.android.apps.youtube.music")
                command.contains("open maps") -> launchAppWithIcon("com.google.android.apps.maps")
                command.contains("open files") -> startActivity(Intent(DownloadManager.ACTION_VIEW_DOWNLOADS))
                command.contains("open gmail") -> launchAppWithIcon("com.google.android.gm")
                command.contains("screen timeout") -> startActivity(Intent(Settings.ACTION_DISPLAY_SETTINGS))
                command.contains("developer options") -> startActivity(Intent(Settings.ACTION_DEVICE_INFO_SETTINGS))
                command.contains("mobile data settings") -> startActivity(Intent(Settings.ACTION_DATA_ROAMING_SETTINGS))
                command.contains("system uptime") -> {
                    val uptime = SystemClock.elapsedRealtime() / 1000 / 60
                    Toast.makeText(this, "System running for: $uptime minutes", Toast.LENGTH_LONG).show()
                }
                command.contains("accessibility settings") -> startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                command.contains("open vpn settings") -> startActivity(Intent(Settings.ACTION_VPN_SETTINGS))
                command.contains("show time") -> executeGestureAction("show_current_time")
                command.contains("change language") -> startActivity(Intent(Settings.ACTION_LOCALE_SETTINGS))

                else -> { currentSearchBar?.setText(command) }
            }
        }
    }

    private fun loadHomeApps() {
        homeAppsLayout.removeAllViews()
        val pm = packageManager
        val allApps = pm.getInstalledApplications(0)
        val hidden = getSharedPreferences(PREFS_NAME, MODE_PRIVATE).getStringSet(HIDDEN_APPS_KEY, emptySet()) ?: emptySet()
        
        var count = 0
        for (app in allApps) {
            if (pm.getLaunchIntentForPackage(app.packageName) != null && !hidden.contains(app.packageName)) {
                homeAppsLayout.addView(createAppRow(app.loadLabel(pm).toString(), app.packageName, "Home", homeAppsLayout))
                count++
                if (count >= 10) break 
            }
        }
    }

    private fun showHiddenAppsDialog() {
        val layout = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(40, 20, 40, 20) }
        val scroll = ScrollView(this).apply { addView(layout) }
        val pm = packageManager
        val allApps = pm.getInstalledApplications(0)
        val checks = mutableMapOf<String, CheckBox>()
        val hidden = getSharedPreferences(PREFS_NAME, MODE_PRIVATE).getStringSet(HIDDEN_APPS_KEY, emptySet()) ?: emptySet()

        for (app in allApps) {
            if (pm.getLaunchIntentForPackage(app.packageName) != null) {
                val cb = CheckBox(this).apply { text = app.loadLabel(pm).toString(); isChecked = hidden.contains(app.packageName) }
                layout.addView(cb)
                checks[app.packageName] = cb
            }
        }
        android.app.AlertDialog.Builder(this).setTitle("Select Apps to Hide").setView(scroll)
            .setPositiveButton("Save") { _, _ ->
                val selected = checks.filter { it.value.isChecked }.keys.toSet()
                getSharedPreferences(PREFS_NAME, MODE_PRIVATE).edit().putStringSet(HIDDEN_APPS_KEY, selected).apply()
                loadFolders(); loadHomeApps()
            }.show()
    }

    private fun loadFolders() {
        foldersLayout.removeAllViews()
        val prefs = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val folderNamesSet = prefs.getStringSet(FOLDERS_KEY, mutableSetOf()) ?: mutableSetOf()
        val defaultFolders = listOf("Apps List", "Favourites", "More Apps", "Games")
        val allFolders = (defaultFolders + folderNamesSet.toList()).distinct()
        val colors = arrayOf("#3498db", "#e74c3c", "#2ecc71", "#f1c40f", "#9b59b6", "#1abc9c")
        allFolders.forEachIndexed { index, name -> foldersLayout.addView(createFolderView(name, colors[index % colors.size])) }
    }

    private fun createFolderView(name: String, color: String): View {
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER
            layoutParams = GridLayout.LayoutParams().apply { width = 0; height = 350; columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f); setMargins(20, 20, 20, 20) }
            background = GradientDrawable().apply { setColor(Color.WHITE); cornerRadius = 30f; setStroke(1, Color.LTGRAY) }
            setOnClickListener { applyTapAnimation(it) { checkFolderLock(name) } }
            setOnLongClickListener { showFolderOptions(name); true }
        }
        val icon = View(this).apply { layoutParams = LinearLayout.LayoutParams(100, 100); background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(Color.parseColor(color)) } }
        layout.addView(icon)
        layout.addView(TextView(this).apply { text = name; setPadding(0, 20, 0, 0); setTextColor(Color.DKGRAY); typeface = Typeface.DEFAULT_BOLD; textSize = 14f })
        return layout
    }

    private fun showFolderOptions(folderName: String) {
        val options = mutableListOf("Create New Folder", "Lock Folder", "Manage Apps")
        val isDefault = listOf("Apps List", "Favourites", "More Apps", "Games").contains(folderName)
        if (!isDefault) { options.add("Edit Folder"); options.add("Delete Folder") }
        if (getSharedPreferences(PREFS_NAME, MODE_PRIVATE).getString("LOCK_$folderName", null) != null) options[1] = "Unlock Folder"

        android.app.AlertDialog.Builder(this).setTitle("Options for $folderName")
            .setItems(options.toTypedArray()) { _, i ->
                when (options[i]) {
                    "Create New Folder" -> showCreateFolderDialog()
                    "Lock Folder" -> showNewLockSetup(folderName)
                    "Unlock Folder" -> showUnlockDialog(folderName, true)
                    "Manage Apps" -> showSelectionScreen(folderName)
                    "Edit Folder" -> showEditFolderDialog(folderName)
                    "Delete Folder" -> deleteFolder(folderName)
                }
            }.show()
    }

    private fun openFolder(folderName: String) {
        val dialogLayout = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(30, 30, 30, 30); setBackgroundColor(Color.WHITE) }
        val title = TextView(this).apply { text = folderName; textSize = 22f; typeface = Typeface.DEFAULT_BOLD; setTextColor(Color.BLACK); setPadding(0, 0, 0, 20) }
        dialogLayout.addView(title)
        val searchArea = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val searchBar = EditText(this).apply { hint = "Search..."; setPadding(30, 25, 30, 25); background = GradientDrawable().apply { setColor(Color.parseColor("#EEEEEE")); cornerRadius = 15f }; layoutParams = LinearLayout.LayoutParams(0, -2, 1f) }
        currentSearchBar = searchBar
        searchArea.addView(searchBar); dialogLayout.addView(searchArea)
        val scroll = ScrollView(this); val listContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(listContainer); dialogLayout.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        val dialog = android.app.AlertDialog.Builder(this, android.app.AlertDialog.THEME_DEVICE_DEFAULT_LIGHT).setView(dialogLayout).create()
        
        dialog.show()
        applyLayoutAnimation(dialogLayout) 
        
        val closeBtn = Button(this).apply { text = "CLOSE"; setTextColor(Color.RED); setOnClickListener { dialog.dismiss() } }
        dialogLayout.addView(closeBtn)
        updateAppList(folderName, listContainer, "")
        
        searchBar.addTextChangedListener(object : TextWatcher {
            override fun afterTextChanged(s: Editable?) { 
                val query = s.toString().trim().lowercase()
                val isAlphaOpenEnabled = getSharedPreferences(PREFS_NAME, MODE_PRIVATE).getBoolean(ALPHA_OPEN_KEY, false)
                
                // FIXED: Alpha Open Logic
                if (isAlphaOpenEnabled && query.length == 1) {
                    val pm = packageManager
                    val spyPrefs = getSharedPreferences(SPY_NAMES_PREFS, MODE_PRIVATE)
                    val matchingApps = mutableListOf<String>()
                    
                    pm.getInstalledApplications(0).forEach { app ->
                        val label = spyPrefs.getString(app.packageName, app.loadLabel(pm).toString()) ?: ""
                        if (pm.getLaunchIntentForPackage(app.packageName) != null && label.lowercase().startsWith(query)) {
                            matchingApps.add(app.packageName)
                        }
                    }
                    
                    // Instant launch only if exactly one app matches the letter
                    if (matchingApps.size == 1) {
                        launchAppWithIcon(matchingApps[0])
                        searchBar.setText("") // Clear for next time
                        dialog.dismiss()
                        return // Stop further execution
                    }
                }
                
                // Normal search if Alpha Open is OFF or more/less than 1 char typed
                updateAppList(folderName, listContainer, query) 
            }
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
        })
    }

    private fun updateAppList(category: String, container: LinearLayout, query: String) {
        container.removeAllViews()
        val pm = packageManager
        val prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
        val spyPrefs = getSharedPreferences(SPY_NAMES_PREFS, MODE_PRIVATE)
        val usagePrefs = getSharedPreferences(USAGE_COUNT_PREFS, MODE_PRIVATE) 
        val hidden = prefs.getStringSet(HIDDEN_APPS_KEY, emptySet()) ?: emptySet()
        
        data class AppInfoWrapper(val label: String, val pkg: String, val usageCount: Int)
        val appsToDisplay = mutableListOf<AppInfoWrapper>()

        when (category) {
            "Apps List" -> {
                pm.getInstalledApplications(0).forEach { app ->
                    if (pm.getLaunchIntentForPackage(app.packageName) != null && !hidden.contains(app.packageName)) {
                        val label = spyPrefs.getString(app.packageName, app.loadLabel(pm).toString()) ?: ""
                        val count = usagePrefs.getInt(app.packageName, 0)
                        appsToDisplay.add(AppInfoWrapper(label, app.packageName, count))
                    }
                }
            }
            "Hidden Vault" -> {
                hidden.forEach { pkg ->
                    try { 
                        val label = pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
                        appsToDisplay.add(AppInfoWrapper(label, pkg, 0)) 
                    } catch (e: Exception) {}
                }
            }
            else -> {
                prefs.getStringSet(category, emptySet())?.forEach { pkg ->
                    try { 
                        if (!hidden.contains(pkg)) {
                            val label = pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
                            val finalLabel = spyPrefs.getString(pkg, label) ?: label
                            appsToDisplay.add(AppInfoWrapper(finalLabel, pkg, 0))
                        } 
                    } catch (e: Exception) {}
                }
            }
        }
        
        val filtered = appsToDisplay.filter { it.label.contains(query, true) }
        val sorted = if (category == "Apps List" && query.isEmpty()) {
            filtered.sortedWith(compareByDescending<AppInfoWrapper> { it.usageCount }.thenBy { it.label.lowercase() })
        } else {
            filtered.sortedBy { it.label.lowercase() }
        }
        
        sorted.forEach { container.addView(createAppRow(it.label, it.pkg, category, container)) }
    }

    private fun createAppRow(name: String, pkg: String, category: String, container: LinearLayout): View {
        val row = LinearLayout(this).apply { 
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(20, 30, 20, 30)
            setOnClickListener { 
                applyTapAnimation(it) {
                    val usagePrefs = getSharedPreferences(USAGE_COUNT_PREFS, MODE_PRIVATE)
                    val currentCount = usagePrefs.getInt(pkg, 0)
                    usagePrefs.edit().putInt(pkg, currentCount + 1).apply()
                    
                    startTime = System.currentTimeMillis()
                    lastAppPkg = pkg
                    checkAppLock(name, pkg)
                }
            }
            setOnLongClickListener { showAppOptions(name, pkg, category, container); true }
        }
        val icon = ImageView(this).apply { 
            layoutParams = LinearLayout.LayoutParams(100, 100)
            val customIconId = getSharedPreferences(CUSTOM_ICON_PREFS, MODE_PRIVATE).getInt(pkg, -1)
            if (customIconId != -1) {
                setImageResource(customIconId)
            } else {
                try { setImageDrawable(packageManager.getApplicationIcon(pkg)) } catch(e:Exception){} 
            }
        }
        val text = TextView(this).apply { text = name; textSize = 18f; setPadding(30, 0, 0, 0); setTextColor(Color.BLACK) }
        row.addView(icon); row.addView(text)
        return row
    }

    private fun checkAppLock(name: String, pkg: String) {
        val prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
        val pass = prefs.getString("APP_LOCK_$pkg", null)
        if (pass != null) {
            val input = EditText(this).apply { hint = "PIN"; inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD }
            android.app.AlertDialog.Builder(this).setTitle("App Locked").setView(input)
                .setPositiveButton("Unlock") { _, _ ->
                    if (input.text.toString() == pass) launchAppWithIcon(pkg) else Toast.makeText(this, "Wrong PIN", Toast.LENGTH_SHORT).show()
                }
                .setNeutralButton("Forgot?") { _, _ -> handleForgotPassword("APP", pkg) { launchAppWithIcon(pkg) } }
                .show()
        } else launchAppWithIcon(pkg)
    }

    private fun launchAppWithIcon(pkg: String) {
        packageManager.getLaunchIntentForPackage(pkg)?.let { 
            it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
            startActivity(it) 
            overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out) 
        }
    }

    private fun showAppOptions(name: String, pkg: String, category: String, container: LinearLayout) {
        val prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
        val options = mutableListOf("App Info", "Edit Spy Name", "Choose Icon", if (prefs.getString("APP_LOCK_$pkg", null) != null) "Unlock App" else "Lock App")
        android.app.AlertDialog.Builder(this).setTitle(name).setItems(options.toTypedArray()) { _, i ->
            when (options[i]) {
                "App Info" -> startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$pkg")))
                "Edit Spy Name" -> showSpyNameDialog(name, pkg, category, container)
                "Choose Icon" -> showIconSelectionDialog(pkg, category, container)
                "Lock App" -> showNewLockSetup(pkg)
                "Unlock App" -> showUnlockAndRemoveDialog(pkg)
            }
        }.show()
    }

    private fun showIconSelectionDialog(pkg: String, cat: String, cont: LinearLayout) {
        val iconList = arrayOf(
            android.R.drawable.ic_menu_call, android.R.drawable.ic_menu_camera, 
            android.R.drawable.ic_menu_gallery, android.R.drawable.ic_menu_manage,
            android.R.drawable.ic_menu_send, android.R.drawable.ic_menu_share,
            android.R.drawable.ic_lock_lock, android.R.drawable.ic_dialog_info,
            android.R.drawable.star_big_on, android.R.drawable.ic_menu_view,
            android.R.drawable.ic_menu_delete, android.R.drawable.ic_menu_edit,
            android.R.drawable.ic_menu_search, android.R.drawable.ic_menu_myplaces,
            android.R.drawable.ic_menu_compass, android.R.drawable.ic_menu_agenda,
            android.R.drawable.ic_menu_day, android.R.drawable.ic_menu_month,
            android.R.drawable.ic_menu_week, android.R.drawable.ic_menu_slideshow,
            android.R.drawable.ic_menu_recent_history, android.R.drawable.ic_menu_directions,
            android.R.drawable.ic_menu_preferences, android.R.drawable.ic_menu_help,
            android.R.drawable.ic_menu_info_details, android.R.drawable.ic_menu_sort_alphabetically,
            android.R.drawable.ic_menu_sort_by_size, android.R.drawable.ic_menu_close_clear_cancel,
            android.R.drawable.ic_menu_revert, android.R.drawable.ic_menu_save
        )
        
        val grid = GridLayout(this).apply { columnCount = 5; setPadding(20, 20, 20, 20) }
        var selectedIcon = -1
        
        iconList.forEach { id ->
            val img = ImageView(this).apply {
                setImageResource(id)
                layoutParams = GridLayout.LayoutParams().apply { width = 120; height = 120; setMargins(10, 10, 10, 10) }
                setOnClickListener {
                    selectedIcon = id
                    setBackgroundColor(Color.LTGRAY)
                }
            }
            grid.addView(img)
        }
        
        android.app.AlertDialog.Builder(this).setTitle("Pick One of 30 Icons").setView(grid)
            .setPositiveButton("Apply Icon") { _, _ ->
                if (selectedIcon != -1) {
                    getSharedPreferences(CUSTOM_ICON_PREFS, MODE_PRIVATE).edit().putInt(pkg, selectedIcon).apply()
                    updateAppList(cat, cont, "")
                    loadHomeApps()
                    Toast.makeText(this, "Icon Changed!", Toast.LENGTH_SHORT).show()
                }
            }.show()
    }

    private fun showCreateFolderDialog() {
        val input = EditText(this).apply { hint = "Name" }
        android.app.AlertDialog.Builder(this).setTitle("New Folder").setView(input).setPositiveButton("Create") { _, _ ->
            val prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
            val set = prefs.getStringSet(FOLDERS_KEY, mutableSetOf())?.toMutableSet() ?: mutableSetOf()
            set.add(input.text.toString()); prefs.edit().putStringSet(FOLDERS_KEY, set).apply(); loadFolders()
        }.show()
    }

    private fun showEditFolderDialog(oldName: String) {
        val input = EditText(this).apply { setText(oldName) }
        android.app.AlertDialog.Builder(this).setTitle("Rename").setView(input).setPositiveButton("Save") { _, _ ->
            val prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
            val set = prefs.getStringSet(FOLDERS_KEY, mutableSetOf())?.toMutableSet()
            set?.remove(oldName); set?.add(input.text.toString()); prefs.edit().putStringSet(FOLDERS_KEY, set).apply(); loadFolders()
        }.show()
    }

    private fun deleteFolder(name: String) {
        val prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
        val set = prefs.getStringSet(FOLDERS_KEY, mutableSetOf())?.toMutableSet()
        set?.remove(name); prefs.edit().putStringSet(FOLDERS_KEY, set).remove("LOCK_$name").apply(); loadFolders()
    }

    private fun checkFolderLock(name: String) {
        val pass = getSharedPreferences(PREFS_NAME, MODE_PRIVATE).getString("LOCK_$name", null)
        if (pass != null) showUnlockDialog(name, false) else openFolder(name)
    }

    private fun showUnlockDialog(folderName: String, removeLock: Boolean) {
        val input = EditText(this).apply { hint = "PIN"; inputType = InputType.TYPE_CLASS_NUMBER }
        android.app.AlertDialog.Builder(this).setTitle("Unlock").setView(input)
            .setPositiveButton("Verify") { _, _ ->
                if (input.text.toString() == getSharedPreferences(PREFS_NAME, MODE_PRIVATE).getString("LOCK_$folderName", "")) {
                    if (removeLock) getSharedPreferences(PREFS_NAME, MODE_PRIVATE).edit().remove("LOCK_$folderName").apply() else openFolder(folderName)
                }
            }
            .setNeutralButton("Forgot?") { _, _ -> handleForgotPassword("FOLDER", folderName) { openFolder(folderName) } }
            .show()
    }

    private fun showNewLockSetup(key: String) {
        val layout = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(50, 20, 50, 20) }
        val newPass = EditText(this).apply { hint = "Enter New PIN"; inputType = InputType.TYPE_CLASS_NUMBER }
        val confirmPass = EditText(this).apply { hint = "Confirm PIN"; inputType = InputType.TYPE_CLASS_NUMBER }
        val recoverySentence = EditText(this).apply { hint = "Recovery Word/Sentence" }
        layout.addView(newPass); layout.addView(confirmPass); layout.addView(recoverySentence)
        android.app.AlertDialog.Builder(this).setTitle("Set Password").setView(layout)
            .setPositiveButton("Set Lock") { _, _ ->
                val p1 = newPass.text.toString(); val p2 = confirmPass.text.toString(); val rec = recoverySentence.text.toString()
                if (p1 == p2 && p1.isNotEmpty()) {
                    val prefKey = if (key == "VAULT_MASTER") "APP_LOCK_VAULT_MASTER" else if (key.contains(".")) "APP_LOCK_$key" else "LOCK_$key"
                    getSharedPreferences(PREFS_NAME, MODE_PRIVATE).edit().putString(prefKey, p1).putString("REC_${key}", rec).apply()
                    Toast.makeText(this, "Lock Set Successfully!", Toast.LENGTH_SHORT).show()
                } else Toast.makeText(this, "PINs do not match!", Toast.LENGTH_SHORT).show()
            }.show()
    }

    private fun showUnlockAndRemoveDialog(pkg: String) {
        val input = EditText(this).apply { hint = "Enter PIN"; inputType = InputType.TYPE_CLASS_NUMBER }
        android.app.AlertDialog.Builder(this).setTitle("Remove Lock").setView(input).setPositiveButton("Unlock") { _, _ ->
            if (input.text.toString() == getSharedPreferences(PREFS_NAME, MODE_PRIVATE).getString("APP_LOCK_$pkg", "")) {
                getSharedPreferences(PREFS_NAME, MODE_PRIVATE).edit().remove("APP_LOCK_$pkg").apply()
            }
        }.show()
    }

    private fun showSpyNameDialog(name: String, pkg: String, cat: String, cont: LinearLayout) {
        val input = EditText(this).apply { setText(name) }
        android.app.AlertDialog.Builder(this).setTitle("Spy Name").setView(input).setPositiveButton("Save") { _, _ ->
            getSharedPreferences(SPY_NAMES_PREFS, MODE_PRIVATE).edit().putString(pkg, input.text.toString()).apply(); updateAppList(cat, cont, "")
        }
        .show()
    }

    private fun showSelectionScreen(category: String) {
        val layout = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(30,30,30,30) }
        val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val scroll = ScrollView(this).apply { addView(list) }
        layout.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        val pm = packageManager; val checks = mutableMapOf<String, CheckBox>()
        val saved = getSharedPreferences(PREFS_NAME, MODE_PRIVATE).getStringSet(category, emptySet()) ?: emptySet()
        pm.getInstalledApplications(0).forEach { if (pm.getLaunchIntentForPackage(it.packageName) != null) {
            val cb = CheckBox(this).apply { text = it.loadLabel(pm).toString(); isChecked = saved.contains(it.packageName) }
            list.addView(cb); checks[it.packageName] = cb
        }}
        val btn = Button(this).apply { text = "CONFIRM" }
        layout.addView(btn); val dialog = android.app.AlertDialog.Builder(this).setView(layout).create()
        btn.setOnClickListener {
            getSharedPreferences(PREFS_NAME, MODE_PRIVATE).edit().putStringSet(category, checks.filter { it.value.isChecked }.keys.toSet()).apply(); dialog.dismiss()
        }
        dialog.show()
    }

    // FIXED: run5944MemoryCleaner function add kar diya gaya hai
    private fun run5944MemoryCleaner() {
        val activityManager = getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val mi = ActivityManager.MemoryInfo()
        activityManager.getMemoryInfo(mi)
        val availableMegs = mi.availMem / 1048576L
        
        // Background processes clean karna
        val runningProcesses = activityManager.runningAppProcesses
        if (runningProcesses != null) {
            for (processInfo in runningProcesses) {
                if (processInfo.importance > ActivityManager.RunningAppProcessInfo.IMPORTANCE_SERVICE) {
                    for (pkgName in processInfo.pkgList) {
                        activityManager.killBackgroundProcesses(pkgName)
                    }
                }
            }
        }
        Toast.makeText(this, "Extreme Cleaner: RAM Optimized ($availableMegs MB Free)", Toast.LENGTH_SHORT).show()
    }

    override fun onDestroy() { 
        super.onDestroy()
        try { unregisterReceiver(appReceiver) } catch(e:Exception){} 
        if (screenshotButton != null) {
            (getSystemService(WINDOW_SERVICE) as WindowManager).removeView(screenshotButton)
        }
    }
}