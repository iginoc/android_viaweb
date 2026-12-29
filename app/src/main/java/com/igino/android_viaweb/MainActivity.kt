package com.igino.android_viaweb

import android.Manifest
import android.os.Bundle
import android.os.Environment
import android.util.Log
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.ImageFormat
import android.graphics.Rect
import android.graphics.YuvImage
import android.hardware.camera2.*
import android.content.Context
import android.content.pm.PackageManager
import android.content.ComponentName
import android.view.Surface
import android.view.accessibility.AccessibilityManager
import android.accessibilityservice.AccessibilityServiceInfo
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.media.ImageReader
import android.media.projection.MediaProjectionManager
import android.os.Handler
import android.os.HandlerThread
import android.app.ActivityOptions
import android.app.PendingIntent
import android.provider.Settings
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.core.app.ActivityCompat
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.automirrored.filled.InsertDriveFile
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.BatteryFull
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.Watch
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffold
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.graphics.set
import com.igino.android_viaweb.ui.theme.Android_viawebTheme
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import androidx.compose.ui.tooling.preview.Preview
import com.google.gson.Gson
import io.ktor.server.engine.*
import io.ktor.server.cio.*
import io.ktor.server.routing.*
import io.ktor.server.response.*
import io.ktor.server.request.*
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.*
import io.ktor.server.request.*
import io.ktor.server.response.*
import io.ktor.http.content.*
import io.ktor.utils.io.*
import android.app.WallpaperManager
import android.graphics.BitmapFactory
import android.os.Build
import android.util.Size
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.net.InetAddress
import java.net.NetworkInterface
import java.text.SimpleDateFormat
import java.util.*
import kotlin.math.abs
import kotlin.system.exitProcess

private const val NOTIFICATIONS_TAG = "INTERNAL://NOTIFICATIONS"
private const val GPS_TAG = "INTERNAL://GPS"
private const val BATTERY_TAG = "INTERNAL://BATTERY"
private const val APPS_TAG = "INTERNAL://APPS"
private const val LOGCAT_TAG = "INTERNAL://LOGCAT"
private const val PEBBLE_TAG = "INTERNAL://PEBBLE"

class MainActivity : ComponentActivity() {
    private var server: EmbeddedServer<*, *>? = null
    private var currentServedPath by mutableStateOf("")
    private var isFlashlightOn = false
    
    private var cameraDevice: CameraDevice? = null
    private var captureSession: CameraCaptureSession? = null
    private var cameraImageReader: ImageReader? = null
    private var previewImageReader: ImageReader? = null
    private var backgroundHandler: Handler? = null
    private var backgroundThread: HandlerThread? = null
    private var cameraManager: CameraManager? = null
    private var cameraId: String? = null

    private var lastPebbleScreenshot: Bitmap? = null

    private var photoDeferred: CompletableDeferred<File>? = null
    private var lastPhotoFile: File? = null
    private var lastLocation: Location? = null
    private val favoritePaths = mutableStateListOf<String>()
    private lateinit var favoritesManager: FavoritesManager
    
    private var locationListener: LocationListener? = null

    private fun startLocationUpdates() {
        if (locationListener != null) return
        val locationManager = getSystemService(Context.LOCATION_SERVICE) as LocationManager
        try {
            locationListener = object : LocationListener {
                override fun onLocationChanged(location: Location) {
                    lastLocation = location
                }
                override fun onProviderEnabled(provider: String) {}
                override fun onProviderDisabled(provider: String) {}
                override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
            }
            locationManager.requestLocationUpdates(
                LocationManager.GPS_PROVIDER,
                2000L,
                1f,
                locationListener!!
            )
        } catch (e: SecurityException) { e.printStackTrace() }
    }

    private fun stopLocationUpdates() {
        locationListener?.let {
            val locationManager = getSystemService(Context.LOCATION_SERVICE) as LocationManager
            locationManager.removeUpdates(it)
            locationListener = null
        }
    }

    private fun isNotificationServiceEnabled(): Boolean {
        val pkgName = packageName
        val flat = Settings.Secure.getString(contentResolver, "enabled_notification_listeners")
        if (!flat.isNullOrEmpty()) {
            val names = flat.split(":")
            for (name in names) {
                val cn = ComponentName.unflattenFromString(name)
                if (cn != null && pkgName == cn.packageName) return true
            }
        }
        return false
    }

    private fun getBatteryInfo(): Map<String, Any> {
        val intent = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
        val status = intent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val health = intent?.getIntExtra(BatteryManager.EXTRA_HEALTH, -1) ?: -1
        val voltage = intent?.getIntExtra(BatteryManager.EXTRA_VOLTAGE, -1) ?: -1
        val temperature = intent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, -1) ?: -1
        val technology = intent?.getStringExtra(BatteryManager.EXTRA_TECHNOLOGY) ?: "Unknown"
        val plugged = intent?.getIntExtra(BatteryManager.EXTRA_PLUGGED, -1) ?: -1

        val batteryPct = if (level != -1 && scale != -1) level / scale.toFloat() * 100 else -1f

        val statusStr = when (status) {
            BatteryManager.BATTERY_STATUS_CHARGING -> "Charging"
            BatteryManager.BATTERY_STATUS_DISCHARGING -> "Discharging"
            BatteryManager.BATTERY_STATUS_FULL -> "Full"
            BatteryManager.BATTERY_STATUS_NOT_CHARGING -> "Not Charging"
            else -> "Unknown"
        }

        val healthStr = when (health) {
            BatteryManager.BATTERY_HEALTH_COLD -> "Cold"
            BatteryManager.BATTERY_HEALTH_DEAD -> "Dead"
            BatteryManager.BATTERY_HEALTH_GOOD -> "Good"
            BatteryManager.BATTERY_HEALTH_OVERHEAT -> "Overheat"
            BatteryManager.BATTERY_HEALTH_OVER_VOLTAGE -> "Over Voltage"
            BatteryManager.BATTERY_HEALTH_UNSPECIFIED_FAILURE -> "Unspecified Failure"
            else -> "Unknown"
        }

        val pluggedStr = when (plugged) {
            BatteryManager.BATTERY_PLUGGED_AC -> "AC"
            BatteryManager.BATTERY_PLUGGED_USB -> "USB"
            BatteryManager.BATTERY_PLUGGED_WIRELESS -> "Wireless"
            else -> "Battery"
        }

        val batteryManager = getSystemService(Context.BATTERY_SERVICE) as BatteryManager
        
        // Try to get CURRENT_NOW, fallback to CURRENT_AVERAGE if 0
        var currentNow = batteryManager.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW)
        if (currentNow == 0 || currentNow == Int.MIN_VALUE) {
            currentNow = batteryManager.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_AVERAGE)
        }
        
        // On some devices current is in mA, on others in uA. 
        // If it's very large, it's likely uA.
        val currentMA = if (kotlin.math.abs(currentNow) > 10000) currentNow / 1000 else currentNow
        
        val currentAmp = currentMA / 1000.0
        val powerWatt = (voltage / 1000.0) * currentAmp

        // Detection of some common battery charging limits/protections
        val isPlugged = plugged == BatteryManager.BATTERY_PLUGGED_AC || plugged == BatteryManager.BATTERY_PLUGGED_USB || plugged == BatteryManager.BATTERY_PLUGGED_WIRELESS
        val isProtected = isPlugged && status == BatteryManager.BATTERY_STATUS_NOT_CHARGING && batteryPct > 70

        return mapOf(
            "percentage" to batteryPct.toInt(),
            "status" to statusStr,
            "health" to healthStr,
            "voltage" to if (voltage > 0) voltage else 0,
            "temperature" to temperature / 10.0,
            "technology" to technology,
            "plugged" to pluggedStr,
            "current" to kotlin.math.abs(currentMA),
            "power" to String.format(Locale.US, "%.2f", kotlin.math.abs(powerWatt)),
            "isProtected" to isProtected
        )
    }

    private val requestPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { isGranted: Boolean ->
        if (isGranted) {
            startCamera()
        }
    }

    private val requestLocationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        if (permissions[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            permissions[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        ) {
            startGpsServing()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        cameraManager = getSystemService(Context.CAMERA_SERVICE) as CameraManager
        cameraId = cameraManager?.cameraIdList?.firstOrNull { id ->
            cameraManager?.getCameraCharacteristics(id)?.get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK
        } ?: cameraManager?.cameraIdList?.firstOrNull()

        if (Build.VERSION.SDK_INT >= 30) {
            if (!Environment.isExternalStorageManager()) {
                try {
                    val intent = Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)
                    startActivity(intent)
                } catch (e: Exception) { e.printStackTrace() }
            }
        } else {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
                ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.WRITE_EXTERNAL_STORAGE), 100)
            }
        }

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            requestPermissionLauncher.launch(Manifest.permission.CAMERA)
        } else {
            startCamera()
        }

        if (android.os.Build.VERSION.SDK_INT >= 33) {
            if (ContextCompat.checkSelfPermission(this, "android.permission.POST_NOTIFICATIONS") != PackageManager.PERMISSION_GRANTED) {
                registerForActivityResult(ActivityResultContracts.RequestPermission()) {}.launch("android.permission.POST_NOTIFICATIONS")
            }
        }

        if (ContextCompat.checkSelfPermission(this, "android.permission.ACCESS_LOCAL_NETWORK") != PackageManager.PERMISSION_GRANTED) {
            registerForActivityResult(ActivityResultContracts.RequestPermission()) {}.launch("android.permission.ACCESS_LOCAL_NETWORK")
        }

        if (Build.VERSION.SDK_INT >= 23 && !Settings.canDrawOverlays(this)) {
            try {
                val intent = Intent(
                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:$packageName")
                )
                startActivity(intent)
            } catch (e: Exception) { e.printStackTrace() }
        }

        if (!Settings.System.canWrite(this)) {
            try {
                val intent = Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS)
                intent.data = Uri.parse("package:" + packageName)
                startActivity(intent)
            } catch (e: Exception) {
                startActivity(Intent(Settings.ACTION_SETTINGS))
            }
        }

        val downloadDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
        val defaultDir = File(downloadDir, "serverweb")
        if (!defaultDir.exists()) defaultDir.mkdirs()
        currentServedPath = defaultDir.absolutePath

        favoritesManager = FavoritesManager(this)
        val loadedFavorites = favoritesManager.loadFavorites()
        favoritePaths.clear()
        if (loadedFavorites.isNotEmpty()) {
            favoritePaths.addAll(loadedFavorites)
        }
        if (!favoritePaths.contains(currentServedPath)) favoritePaths.add(currentServedPath)
        if (!favoritePaths.contains(NOTIFICATIONS_TAG)) favoritePaths.add(NOTIFICATIONS_TAG)
        if (!favoritePaths.contains(GPS_TAG)) favoritePaths.add(GPS_TAG)
        if (!favoritePaths.contains(BATTERY_TAG)) favoritePaths.add(BATTERY_TAG)
        if (!favoritePaths.contains(APPS_TAG)) favoritePaths.add(APPS_TAG)
        if (!favoritePaths.contains(LOGCAT_TAG)) favoritePaths.add(LOGCAT_TAG)
        if (!favoritePaths.contains(PEBBLE_TAG)) favoritePaths.add(PEBBLE_TAG)

        if (!isNotificationServiceEnabled()) {
            try {
                startActivity(Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS"))
            } catch (e: Exception) { e.printStackTrace() }
        }

        createDefaultIndexHtml(defaultDir)
        val serviceIntent = Intent(this, WebServerService::class.java)
        startForegroundService(serviceIntent)
        startServer()

        setContent {
            Android_viawebTheme {
                Android_viawebApp(
                    ipAddress = getIpAddress(),
                    currentServedPath = currentServedPath,
                    favoritePaths = favoritePaths,
                    onPathChanged = { newPath ->
                        if (newPath != GPS_TAG && currentServedPath == GPS_TAG) {
                            stopLocationUpdates()
                        }
                        
                        when (newPath) {
                            NOTIFICATIONS_TAG -> startNotificationsServing()
                            GPS_TAG -> startGpsServing()
                            BATTERY_TAG -> startBatteryServing()
                            APPS_TAG -> startAppsServing()
                            LOGCAT_TAG -> startLogcatServing()
                            PEBBLE_TAG -> startPebbleServing()
                            else -> {
                                currentServedPath = newPath
                            }
                        }
                    },
                    onToggleFavorite = { path ->
                        if (path == NOTIFICATIONS_TAG || path == GPS_TAG || path == BATTERY_TAG || path == APPS_TAG || path == LOGCAT_TAG || path == PEBBLE_TAG) return@Android_viawebApp
                        if (favoritePaths.contains(path)) {
                            if (path != defaultDir.absolutePath) {
                                favoritePaths.remove(path)
                                favoritesManager.saveFavorites(favoritePaths)
                            }
                        } else {
                            favoritePaths.add(path)
                            favoritesManager.saveFavorites(favoritePaths)
                        }
                    },
                    onExit = { exitApp() }
                )
            }
        }
    }

    private fun startNotificationsServing() {
        currentServedPath = NOTIFICATIONS_TAG
    }

    private fun startGpsServing() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            requestLocationPermissionLauncher.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
        } else {
            startLocationUpdates()
            currentServedPath = GPS_TAG
        }
    }

    private fun startBatteryServing() {
        currentServedPath = BATTERY_TAG
    }

    private fun startAppsServing() {
        currentServedPath = APPS_TAG
    }

    private fun startLogcatServing() {
        currentServedPath = LOGCAT_TAG
    }

    private fun startPebbleServing() {
        currentServedPath = PEBBLE_TAG
    }

    private fun getPebbleHtml(): String {
        return """
            <!DOCTYPE html>
            <html>
            <head>
                <title>Pebble Smartwatch</title>
                <meta name="viewport" content="width=device-width, initial-scale=1.0">
                <style>
                    body { font-family: sans-serif; padding: 20px; background-color: #f0f2f5; text-align: center; }
                    .card { background: white; padding: 20px; border-radius: 12px; box-shadow: 0 4px 12px rgba(0,0,0,0.1); max-width: 400px; margin: 0 auto; }
                    h1 { color: #1877f2; }
                    .screenshot-container { margin: 20px 0; border: 10px solid #333; border-radius: 20px; background: #000; padding: 5px; display: inline-block; }
                    #pebble-screen { width: 144px; height: 168px; background: #888; display: block; image-rendering: pixelated; }
                    .btn-capture { background: #1877f2; color: white; border: none; padding: 12px 24px; border-radius: 8px; font-weight: bold; cursor: pointer; font-size: 1rem; }
                    .btn-capture:active { transform: scale(0.98); }
                </style>
            </head>
            <body>
                ${getSidebarHtml()}
                <div class="card">
                    <h1>Pebble Screenshot</h1>
                    <div class="screenshot-container">
                        <img id="pebble-screen" src="/api/pebble-screenshot" alt="Pebble Screen">
                    </div>
                    <br>
                    <button class="btn-capture" onclick="takeScreenshot()">CAPTURE SCREENSHOT</button>
                </div>
                <script>
                    async function takeScreenshot() {
                        const btn = event.target;
                        btn.innerText = 'CAPTURING...';
                        btn.disabled = true;
                        try {
                            const resp = await fetch('/api/pebble-take-screenshot', { method: 'POST' });
                            if (resp.ok) {
                                document.getElementById('pebble-screen').src = '/api/pebble-screenshot?t=' + new Date().getTime();
                            } else {
                                alert('Failed to take screenshot');
                            }
                        } catch (e) { console.error(e); }
                        btn.innerText = 'CAPTURE SCREENSHOT';
                        btn.disabled = false;
                    }
                </script>
                ${getWatchdogScript(PEBBLE_TAG)}
            </body>
            </html>
        """.trimIndent()
    }

    private fun getLogcatHtml(): String {
        return """
            <!DOCTYPE html>
            <html>
            <head>
                <title>System Logcat</title>
                <meta name="viewport" content="width=device-width, initial-scale=1.0">
                <style>
                    body { font-family: 'Courier New', monospace; padding: 20px; background-color: #1e1e1e; color: #d4d4d4; }
                    #log-container { white-space: pre-wrap; word-wrap: break-word; font-size: 0.85rem; line-height: 1.4; max-width: 100%; }
                    .log-entry { margin-bottom: 2px; border-bottom: 1px solid #333; padding: 2px 0; }
                    .level-E { color: #f44336; font-weight: bold; }
                    .level-W { color: #ffeb3b; }
                    .level-I { color: #4caf50; }
                    .level-D { color: #2196f3; }
                    .level-V { color: #9e9e9e; }
                    h1 { font-family: sans-serif; color: #fff; text-align: center; }
                    .controls { position: sticky; top: 0; background: #1e1e1e; padding: 10px; border-bottom: 1px solid #444; display: flex; gap: 10px; justify-content: center; z-index: 100; }
                    button { padding: 8px 15px; cursor: pointer; background: #333; color: #fff; border: 1px solid #555; border-radius: 4px; }
                    button:hover { background: #444; }
                </style>
            </head>
            <body>
                ${getSidebarHtml()}
                <div class="controls">
                    <button onclick="clearLogs()">Clear Screen</button>
                    <button onclick="scrollToBottom()">Scroll to Bottom</button>
                </div>
                <h1>Live System Logcat</h1>
                <div id="log-container">Loading logs...</div>
                <script>
                    let lastTimestamp = 0;
                    function clearLogs() { document.getElementById('log-container').innerHTML = ''; }
                    function scrollToBottom() { window.scrollTo(0, document.body.scrollHeight); }
                    
                    async function fetchLogs() {
                        try {
                            const response = await fetch('/api/logcat');
                            const logs = await response.json();
                            const container = document.getElementById('log-container');
                            if (container.innerText === 'Loading logs...') container.innerText = '';
                            
                            logs.forEach(line => {
                                const div = document.createElement('div');
                                div.className = 'log-entry';
                                if (line.includes(' E ')) div.classList.add('level-E');
                                else if (line.includes(' W ')) div.classList.add('level-W');
                                else if (line.includes(' I ')) div.classList.add('level-I');
                                else if (line.includes(' D ')) div.classList.add('level-D');
                                div.textContent = line;
                                container.appendChild(div);
                            });
                            
                            if (logs.length > 0) {
                                // Limit to last 500 lines to prevent browser lag
                                while (container.children.length > 500) {
                                    container.removeChild(container.firstChild);
                                }
                            }
                        } catch (e) { console.error(e); }
                    }
                    setInterval(fetchLogs, 2000);
                    fetchLogs();
                </script>
                ${getWatchdogScript(LOGCAT_TAG)}
            </body>
            </html>
        """.trimIndent()
    }

    private fun getInstalledApps(): List<Map<String, Any>> {
        val pm = packageManager
        val apps = pm.getInstalledApplications(PackageManager.GET_META_DATA)
        return apps.filter { app ->
            pm.getLaunchIntentForPackage(app.packageName) != null
        }.map { app ->
            val pInfo = try { pm.getPackageInfo(app.packageName, 0) } catch (e: Exception) { null }
            val apkFile = File(app.sourceDir)
            val apkSize = if (apkFile.exists()) apkFile.length() else 0L
            mapOf(
                "name" to app.loadLabel(pm).toString(),
                "packageName" to app.packageName,
                "versionName" to (pInfo?.versionName ?: "N/A"),
                "versionCode" to (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) pInfo?.longVersionCode else pInfo?.versionCode ?: 0).toString(),
                "apkSize" to apkSize,
                "targetSdk" to app.targetSdkVersion
            )
        }.sortedBy { (it["name"] as String).lowercase() }
    }

    private fun getAppsHtml(): String {
        return """
            <!DOCTYPE html>
            <html>
            <head>
                <title>App Launcher</title>
                <meta name="viewport" content="width=device-width, initial-scale=1.0">
                <style>
                    * { box-sizing: border-box; }
                    body { font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, sans-serif; margin: 0; padding: 20px; background-color: #f0f2f5; color: #1c1e21; height: 100vh; overflow: hidden; display: flex; flex-direction: column; }
                    body { margin-left: 220px !important; }
                    @media (max-width: 768px) { body { margin-left: 0 !important; } }
                    .main-container { max-width: 800px; margin: 0 auto; width: 100%; display: flex; flex-direction: column; height: calc(100vh - 40px); }
                    h1 { margin: 0 0 15px 0; color: #1877f2; text-align: center; font-size: 1.8rem; }
                    
                    .search-bar { width: 100%; padding: 12px 16px; font-size: 1rem; border: 1px solid #ccc; border-radius: 8px; margin-bottom: 15px; outline: none; }
                    .search-bar:focus { border-color: #1877f2; box-shadow: 0 0 0 2px rgba(24,119,242,0.2); }
                    
                    .app-list { flex: 1; overflow-y: auto; background: white; border-radius: 12px; border: 1px solid #e0e0e0; box-shadow: 0 2px 8px rgba(0,0,0,0.05); margin-bottom: 20px; }
                    .app-item { padding: 14px 18px; border-bottom: 1px solid #f0f0f0; cursor: pointer; transition: background 0.15s; }
                    .app-item:last-child { border-bottom: none; }
                    .app-item:hover { background-color: #f7f9fa; }
                    .app-item.selected { background-color: #e7f3ff; border-left: 4px solid #1877f2; }
                    .app-name { font-weight: 600; font-size: 1.05rem; color: #111; margin-bottom: 4px; }
                    .app-package { font-size: 0.85rem; color: #65676b; }
                    
                    .bottom-panel { position: fixed; bottom: 0; left: 220px; right: 0; background: white; border-top: 1px solid #ccc; box-shadow: 0 -4px 20px rgba(0,0,0,0.15); padding: 20px; border-top-left-radius: 16px; border-top-right-radius: 16px; transform: translateY(100%); transition: transform 0.3s cubic-bezier(0.1, 0.9, 0.2, 1); z-index: 1000; max-width: 800px; margin: 0 auto; }
                    @media (max-width: 768px) { .bottom-panel { left: 0; } }
                    .bottom-panel.visible { transform: translateY(0); }
                    .panel-header { display: flex; justify-content: space-between; align-items: flex-start; margin-bottom: 12px; }
                    .panel-title { font-size: 1.3rem; font-weight: bold; color: #1c1e21; margin: 0; }
                    .panel-pkg { font-size: 0.85rem; color: #65676b; word-break: break-all; margin-top: 2px; }
                    .close-btn { background: none; border: none; font-size: 1.5rem; cursor: pointer; color: #888; padding: 0 8px; }
                    .close-btn:hover { color: #000; }
                    
                    .info-grid { display: grid; grid-template-columns: repeat(auto-fit, minmax(130px, 1fr)); gap: 10px; background: #f8f9fa; padding: 12px; border-radius: 8px; margin-bottom: 18px; }
                    .info-item { display: flex; flex-direction: column; }
                    .info-label { font-size: 0.75rem; text-transform: uppercase; color: #888; font-weight: bold; }
                    .info-value { font-size: 0.95rem; color: #222; font-weight: 500; margin-top: 2px; }
                    
                    .panel-actions { display: flex; gap: 12px; justify-content: flex-end; }
                    .btn-action { padding: 12px 24px; border: none; border-radius: 8px; font-size: 1rem; font-weight: bold; cursor: pointer; transition: background 0.2s, transform 0.1s; display: flex; align-items: center; justify-content: center; gap: 6px; text-decoration: none; }
                    .btn-action:active { transform: scale(0.98); }
                    .btn-launch { background: #1877f2; color: white; flex: 1; }
                    .btn-launch:hover { background: #166fe5; }
                    .btn-download { background: #42b72a; color: white; flex: 1; }
                    .btn-download:hover { background: #36a420; }

                    .modal-overlay { position: fixed; top: 0; left: 0; right: 0; bottom: 0; background: rgba(0,0,0,0.5); display: flex; align-items: center; justify-content: center; z-index: 2000; opacity: 0; pointer-events: none; transition: opacity 0.2s; }
                    .modal-overlay.visible { opacity: 1; pointer-events: auto; }
                    .modal-box { background: white; border-radius: 12px; padding: 24px; max-width: 420px; width: 90%; box-shadow: 0 10px 30px rgba(0,0,0,0.25); text-align: center; }
                    .modal-text { font-size: 1.1rem; font-weight: 500; color: #1c1e21; margin-bottom: 20px; }
                    .modal-actions { display: flex; flex-direction: column; gap: 10px; }
                    .btn-modal { padding: 12px 18px; border-radius: 8px; border: none; font-size: 0.95rem; font-weight: bold; cursor: pointer; transition: background 0.15s; }
                    .btn-close-app { background: #dc3545; color: white; }
                    .btn-close-app:hover { background: #c82333; }
                    .btn-dismiss { background: #e4e6eb; color: #050505; }
                    .btn-dismiss:hover { background: #d8dadf; }
                </style>
            </head>
            <body>
                ${getSidebarHtml()}
                <div class="main-container">
                    <h1>Installed Apps</h1>
                    <input type="text" id="searchInput" class="search-bar" placeholder="Cerca applicazione..." oninput="filterApps()" />
                    <div id="app-list" class="app-list">Caricamento applicazioni...</div>
                </div>

                <div id="bottomPanel" class="bottom-panel">
                    <div class="panel-header">
                        <div>
                            <div id="panelTitle" class="panel-title">App Name</div>
                            <div id="panelPkg" class="panel-pkg">com.example.package</div>
                        </div>
                        <button class="close-btn" onclick="closePanel()">×</button>
                    </div>
                    <div class="info-grid">
                        <div class="info-item">
                            <span class="info-label">Versione</span>
                            <span id="infoVersion" class="info-value">-</span>
                        </div>
                        <div class="info-item">
                            <span class="info-label">Codice Versione</span>
                            <span id="infoVersionCode" class="info-value">-</span>
                        </div>
                        <div class="info-item">
                            <span class="info-label">Dimensione APK</span>
                            <span id="infoSize" class="info-value">-</span>
                        </div>
                        <div class="info-item">
                            <span class="info-label">Target SDK</span>
                            <span id="infoTargetSdk" class="info-value">-</span>
                        </div>
                    </div>
                    <div class="panel-actions">
                        <button id="btnLaunch" class="btn-action btn-launch" onclick="launchCurrentApp()">Avvia</button>
                        <button id="btnDownload" class="btn-action btn-download" onclick="downloadCurrentApp()">Scarica</button>
                    </div>
                </div>

                <div id="launchModal" class="modal-overlay">
                    <div class="modal-box">
                        <div id="launchModalText" class="modal-text">App avviata sul telefono</div>
                        <div class="modal-actions">
                            <button class="btn-modal btn-close-app" onclick="bringToForeground()">Chiudi (Torna a questa app)</button>
                            <button class="btn-modal btn-dismiss" onclick="dismissModal()">OK</button>
                        </div>
                    </div>
                </div>

                <script>
                    let allApps = [];
                    let selectedApp = null;

                    function formatBytes(bytes) {
                        if (!bytes || bytes === 0) return 'Sconosciuta';
                        const k = 1024;
                        const sizes = ['B', 'KB', 'MB', 'GB'];
                        const i = Math.floor(Math.log(bytes) / Math.log(k));
                        return parseFloat((bytes / Math.pow(k, i)).toFixed(2)) + ' ' + sizes[i];
                    }

                    async function fetchApps() {
                        try {
                            const response = await fetch('/api/apps');
                            allApps = await response.json();
                            renderApps(allApps);
                        } catch (e) {
                            document.getElementById('app-list').innerText = 'Errore nel caricamento delle app';
                        }
                    }

                    function renderApps(apps) {
                        const list = document.getElementById('app-list');
                        if (apps.length === 0) {
                            list.innerHTML = '<div style="padding: 20px; text-align: center; color: #888;">Nessuna app trovata</div>';
                            return;
                        }
                        list.innerHTML = apps.map(app => `
                            <div class="app-item ${"$"}{selectedApp && selectedApp.packageName === app.packageName ? 'selected' : ''}" onclick="selectApp('${"$"}{app.packageName}')">
                                <div class="app-name">${"$"}{app.name}</div>
                                <div class="app-package">${"$"}{app.packageName}</div>
                            </div>
                        `).join('');
                    }

                    function filterApps() {
                        const query = document.getElementById('searchInput').value.toLowerCase();
                        const filtered = allApps.filter(app => 
                            app.name.toLowerCase().includes(query) || 
                            app.packageName.toLowerCase().includes(query)
                        );
                        renderApps(filtered);
                    }

                    function selectApp(packageName) {
                        selectedApp = allApps.find(a => a.packageName === packageName);
                        if (!selectedApp) return;

                        renderApps(allApps.filter(app => {
                            const query = document.getElementById('searchInput').value.toLowerCase();
                            return app.name.toLowerCase().includes(query) || app.packageName.toLowerCase().includes(query);
                        }));

                        document.getElementById('panelTitle').innerText = selectedApp.name;
                        document.getElementById('panelPkg').innerText = selectedApp.packageName;
                        document.getElementById('infoVersion').innerText = selectedApp.versionName || 'N/A';
                        document.getElementById('infoVersionCode').innerText = selectedApp.versionCode || 'N/A';
                        document.getElementById('infoSize').innerText = formatBytes(selectedApp.apkSize);
                        document.getElementById('infoTargetSdk').innerText = selectedApp.targetSdk || 'N/A';

                        document.getElementById('bottomPanel').classList.add('visible');
                    }

                    function closePanel() {
                        document.getElementById('bottomPanel').classList.remove('visible');
                        selectedApp = null;
                        renderApps(allApps.filter(app => {
                            const query = document.getElementById('searchInput').value.toLowerCase();
                            return app.name.toLowerCase().includes(query) || app.packageName.toLowerCase().includes(query);
                        }));
                    }

                    async function launchCurrentApp() {
                        if (!selectedApp) return;
                        try {
                            const res = await fetch('/api/launch-app?package=' + encodeURIComponent(selectedApp.packageName), { method: 'POST' });
                            if (res.ok) {
                                document.getElementById('launchModalText').innerText = 'App "' + selectedApp.name + '" avviata sul telefono';
                                document.getElementById('launchModal').classList.add('visible');
                            } else {
                                alert('Impossibile avviare l\'app');
                            }
                        } catch (e) { alert('Errore durante l\'avvio dell\'app'); }
                    }

                    async function bringToForeground() {
                        dismissModal();
                        try {
                            await fetch('/api/bring-to-foreground', { method: 'POST' });
                        } catch (e) { console.error('Error bringing to foreground', e); }
                    }

                    function dismissModal() {
                        document.getElementById('launchModal').classList.remove('visible');
                    }

                    function downloadCurrentApp() {
                        if (!selectedApp) return;
                        window.location.href = '/api/download-apk?package=' + encodeURIComponent(selectedApp.packageName);
                    }

                    fetchApps();
                </script>
                ${getWatchdogScript(APPS_TAG)}
            </body>
            </html>
        """.trimIndent()
    }

    private fun getSidebarHtml(): String {
        val favoritesHtml = favoritePaths.joinToString("") { path ->
            val label = when (path) {
                NOTIFICATIONS_TAG -> "Notifications"
                GPS_TAG -> "GPS Tracker"
                BATTERY_TAG -> "Battery Status"
                APPS_TAG -> "Apps"
                LOGCAT_TAG -> "Logcat"
                PEBBLE_TAG -> "Pebble"
                else -> File(path).name.ifEmpty { "Root" }
            }
            val activeClass = if (path == currentServedPath) "active" else ""
            """<div class="sidebar-item $activeClass" onclick="changeMode('$path')">$label</div>"""
        }

        return """
            <div id="sidebar">
                <div class="sidebar-header">Android via Web</div>
                $favoritesHtml
            </div>
            <style>
                #sidebar { width: 220px; height: 100vh; background: #2c3e50; color: white; position: fixed; left: 0; top: 0; overflow-y: auto; z-index: 1000; border-right: 1px solid #34495e; transition: transform 0.3s; }
                .sidebar-header { padding: 20px; font-size: 1.2rem; font-weight: bold; background: #1a252f; text-align: center; }
                .sidebar-item { padding: 15px 20px; cursor: pointer; border-bottom: 1px solid #34495e; transition: background 0.2s; font-size: 0.95rem; }
                .sidebar-item:hover { background: #34495e; }
                .sidebar-item.active { background: #3498db; border-left: 5px solid #2980b9; }
                body { margin-left: 220px !important; transition: margin-left 0.3s; }
                @media (max-width: 768px) {
                    #sidebar { transform: translateX(-220px); }
                    body { margin-left: 0 !important; }
                    #sidebar.open { transform: translateX(0); }
                    .sidebar-toggle { display: block !important; }
                }
                .sidebar-toggle { display: none; position: fixed; top: 10px; right: 10px; z-index: 1100; background: #2c3e50; color: white; border: none; padding: 10px 15px; border-radius: 5px; cursor: pointer; font-size: 1.2rem; box-shadow: 0 2px 5px rgba(0,0,0,0.3); }
            </style>
            <button class="sidebar-toggle" onclick="document.getElementById('sidebar').classList.toggle('open')">☰ MENU</button>
            <script>
                async function changeMode(path) {
                    try {
                        const resp = await fetch('/api/change-mode?path=' + encodeURIComponent(path), { method: 'POST' });
                        if (resp.ok) window.location.href = '/';
                    } catch (e) { console.error(e); }
                }
            </script>
        """.trimIndent()
    }

    private fun getWatchdogScript(mode: String): String {
        return """
            <script>
                setInterval(async () => {
                    try {
                        const resp = await fetch('/api/current-mode');
                        if (resp.ok) {
                            const currentMode = await resp.text();
                            if (currentMode !== "$mode") {
                                window.location.href = '/';
                            }
                        }
                    } catch (e) { }
                }, 2000);
            </script>
        """.trimIndent()
    }

    private fun getBatteryHtml(): String {
        return """
            <!DOCTYPE html>
            <html>
            <head>
                <title>Battery Monitor</title>
                <meta name="viewport" content="width=device-width, initial-scale=1.0">
                <style>
                    body { font-family: sans-serif; padding: 20px; background-color: #f8f9fa; color: #212529; }
                    .card { background: white; padding: 25px; border-radius: 15px; box-shadow: 0 4px 6px rgba(0,0,0,0.1); max-width: 400px; margin: 0 auto; text-align: center; }
                    h1 { color: #28a745; margin-bottom: 20px; }
                    .battery-level { font-size: 3rem; font-weight: bold; margin: 15px 0; color: #333; }
                    .battery-icon { font-size: 5rem; color: #28a745; }
                    .info-grid { display: grid; grid-template-columns: 1fr 1fr; gap: 15px; margin-top: 25px; text-align: left; }
                    .info-item { background: #f1f3f5; padding: 10px; border-radius: 8px; }
                    .label { font-size: 0.8rem; color: #6c757d; display: block; }
                    .val { font-weight: bold; font-size: 1rem; }
                </style>
            </head>
            <body>
                ${getSidebarHtml()}
                <div class="card">
                    <h1>Battery Status</h1>
                    <div id="levelIcon" class="battery-icon">🔋</div>
                    <div id="pct" class="battery-level">--%</div>
                    <div id="status" style="font-size: 1.2rem; margin-bottom: 20px;">Loading...</div>
                    <div class="info-grid">
                        <div class="info-item"><span class="label">Health</span><span id="health" class="val">--</span></div>
                        <div class="info-item"><span class="label">Temperature</span><span id="temp" class="val">--</span></div>
                        <div class="info-item"><span class="label">Voltage</span><span id="volt" class="val">--</span></div>
                        <div class="info-item"><span class="label">Source</span><span id="plug" class="val">--</span></div>
                        <div class="info-item"><span class="label">Current</span><span id="curr" class="val">--</span></div>
                        <div class="info-item"><span class="label">Power</span><span id="pow" class="val">--</span></div>
                    </div>
                    <div id="protectionWarn" style="margin-top: 20px; color: #d63301; font-weight: bold; display: none;">
                        ⚠️ Charging Limit / Protection Active
                    </div>
                </div>
                <script>
                    function updateBattery() {
                        fetch('/api/battery')
                            .then(response => response.json())
                            .then(data => {
                                document.getElementById('pct').innerText = data.percentage + '%';
                                document.getElementById('status').innerText = data.status;
                                document.getElementById('health').innerText = data.health;
                                document.getElementById('temp').innerText = data.temperature + ' °C';
                                document.getElementById('volt').innerText = data.voltage + ' mV';
                                document.getElementById('plug').innerText = data.plugged;
                                document.getElementById('curr').innerText = data.current + ' mA';
                                document.getElementById('pow').innerText = data.power + ' W';
                                document.getElementById('protectionWarn').style.display = data.isProtected ? 'block' : 'none';
                                
                                const icon = document.getElementById('levelIcon');
                                if (data.status === 'Charging') icon.innerText = '⚡';
                                else if (data.percentage > 80) icon.innerText = '🔋';
                                else if (data.percentage > 20) icon.innerText = '🪫';
                                else icon.innerText = '⚠️';
                            })
                            .catch(err => console.error(err));
                    }
                    updateBattery();
                    setInterval(updateBattery, 5000);
                </script>
                ${getWatchdogScript(BATTERY_TAG)}
            </body>
            </html>
        """.trimIndent()
    }

    private fun getGpsHtml(): String {
        return """
            <!DOCTYPE html>
            <html>
            <head>
                <title>GPS Tracker</title>
                <meta name="viewport" content="width=device-width, initial-scale=1.0">
                <link rel="stylesheet" href="https://unpkg.com/leaflet@1.9.4/dist/leaflet.css" />
                <script src="https://unpkg.com/leaflet@1.9.4/dist/leaflet.js"></script>
                <style>
                    body { font-family: sans-serif; padding: 20px; background-color: #f0f2f5; color: #1c1e21; }
                    .card { background: white; padding: 20px; border-radius: 12px; box-shadow: 0 4px 12px rgba(0,0,0,0.1); max-width: 600px; margin: 0 auto; }
                    h1 { color: #1877f2; text-align: center; margin-bottom: 25px; }
                    .data-grid { display: grid; grid-template-columns: 1fr 1fr; gap: 10px; margin-bottom: 20px; }
                    .data-row { display: flex; flex-direction: column; padding: 10px; background: #f8f9fa; border-radius: 8px; }
                    .label { font-weight: bold; color: #65676b; font-size: 0.8rem; }
                    .value { font-family: monospace; color: #050505; font-size: 1rem; }
                    #map { height: 300px; width: 100%; border-radius: 12px; margin-top: 20px; border: 1px solid #ddd; }
                    .map-link { display: block; text-align: center; margin-top: 20px; padding: 12px; background: #1877f2; color: white; text-decoration: none; border-radius: 8px; font-weight: bold; }
                </style>
            </head>
            <body>
                ${getSidebarHtml()}
                <div class="card">
                    <h1>Live GPS Data</h1>
                    <div class="data-grid">
                        <div class="data-row"><span class="label">Latitude</span><span class="value" id="lat">--</span></div>
                        <div class="data-row"><span class="label">Longitude</span><span class="value" id="lng">--</span></div>
                        <div class="data-row"><span class="label">Altitude</span><span class="value" id="alt">--</span></div>
                        <div class="data-row"><span class="label">Speed</span><span class="value" id="spd">--</span></div>
                        <div class="data-row"><span class="label">Accuracy</span><span class="value" id="acc">--</span></div>
                        <div class="data-row"><span class="label">Last Update</span><span class="value" id="time">--</span></div>
                    </div>
                    <div id="map"></div>
                    <a id="mapLink" href="#" target="_blank" class="map-link">Open in Google Maps</a>
                </div>
                <script>
                    let map, marker;
                    function initMap() {
                        map = L.map('map').setView([0, 0], 2);
                        L.tileLayer('https://{s}.tile.openstreetmap.org/{z}/{x}/{y}.png', {
                            attribution: '© OpenStreetMap contributors'
                        }).addTo(map);
                        marker = L.marker([0, 0]).addTo(map);
                    }
                    function updateGps() {
                        fetch('/api/gps')
                            .then(response => response.json())
                            .then(data => {
                                if (data.error) return;
                                const lat = data.latitude;
                                const lng = data.longitude;
                                document.getElementById('lat').innerText = lat.toFixed(6);
                                document.getElementById('lng').innerText = lng.toFixed(6);
                                document.getElementById('alt').innerText = data.altitude.toFixed(2) + ' m';
                                document.getElementById('spd').innerText = (data.speed * 3.6).toFixed(1) + ' km/h';
                                document.getElementById('acc').innerText = data.accuracy.toFixed(1) + ' m';
                                document.getElementById('time').innerText = new Date(data.time).toLocaleTimeString();
                                document.getElementById('mapLink').href = `https://www.google.com/maps?q=${"$"}{lat},${"$"}{lng}`;
                                
                                if (!map) initMap();
                                const pos = [lat, lng];
                                map.setView(pos, 15);
                                marker.setLatLng(pos);
                            })
                            .catch(err => console.error(err));
                    }
                    updateGps();
                    setInterval(updateGps, 3000);
                </script>
                ${getWatchdogScript(GPS_TAG)}
            </body>
            </html>
        """.trimIndent()
    }

    private fun getNotificationsHtml(): String {
        return """
            <!DOCTYPE html>
            <html>
            <head>
                <title>Smartphone Notifications</title>
                <meta name="viewport" content="width=device-width, initial-scale=1.0">
                <style>
                    body { font-family: sans-serif; padding: 20px; background-color: #f4f4f9; color: #333; }
                    .notification { background: white; padding: 15px; margin-bottom: 10px; border-radius: 8px; box-shadow: 0 2px 4px rgba(0,0,0,0.1); }
                    .title { font-weight: bold; font-size: 1.1rem; color: #007bff; }
                    .text { margin-top: 5px; color: #555; }
                    .meta { font-size: 0.8rem; color: #888; margin-top: 10px; }
                    h1 { text-align: center; color: #333; }
                </style>
            </head>
            <body>
                ${getSidebarHtml()}
                <h1>Last 10 Notifications</h1>
                <div id="notifications">Loading...</div>
                <script>
                    function fetchNotifications() {
                        fetch('/api/notifications')
                            .then(response => response.json())
                            .then(data => {
                                const container = document.getElementById('notifications');
                                container.innerHTML = data.length === 0 ? '<p>No notifications received yet.</p>' :
                                    data.map(n => `
                                    <div class="notification">
                                        <div class="title">${"$"}{n.title || 'No Title'}</div>
                                        <div class="text">${"$"}{n.text || ''}</div>
                                        <div class="meta">${"$"}{n.packageName} • ${"$"}{new Date(n.timestamp).toLocaleString()}</div>
                                    </div>
                                `).join('');
                            })
                            .catch(err => {
                                document.getElementById('notifications').innerHTML = 'Error loading notifications: ' + err;
                            });
                    }
                    fetchNotifications();
                    setInterval(fetchNotifications, 5000);
                </script>
                ${getWatchdogScript(NOTIFICATIONS_TAG)}
            </body>
            </html>
        """.trimIndent()
    }

    private fun exitApp() {
        stopLocationUpdates()
        server?.stop(500, 1000)
        captureSession?.close()
        cameraDevice?.close()
        cameraImageReader?.close()
        previewImageReader?.close()
        backgroundThread?.quitSafely()
        finishAffinity()
        exitProcess(0)
    }

    private fun bringAppToForeground() {
        try {
            val intent = Intent(applicationContext, MainActivity::class.java).apply {
                action = Intent.ACTION_MAIN
                addCategory(Intent.CATEGORY_LAUNCHER)
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP or
                        Intent.FLAG_ACTIVITY_CLEAR_TOP
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                val options = ActivityOptions.makeBasic().apply {
                    setPendingIntentBackgroundActivityStartMode(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED)
                }.toBundle()

                val pendingIntent = PendingIntent.getActivity(
                    applicationContext,
                    System.currentTimeMillis().toInt(),
                    intent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                pendingIntent.send(applicationContext, 0, null, null, null, null, options)
            } else {
                val pendingIntent = PendingIntent.getActivity(
                    applicationContext,
                    System.currentTimeMillis().toInt(),
                    intent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                pendingIntent.send()
            }
        } catch (e: Exception) {
            e.printStackTrace()
            try {
                val fallbackIntent = Intent(applicationContext, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT
                }
                startActivity(fallbackIntent)
            } catch (ex: Exception) {
                ex.printStackTrace()
            }
        }
    }

    private fun startCamera() {
        if (cameraId == null) return
        backgroundThread = HandlerThread("CameraBackground").also { it.start() }
        backgroundHandler = Handler(backgroundThread!!.looper)

        val characteristics = try { cameraManager?.getCameraCharacteristics(cameraId!!) } catch (e: Exception) { null }
        val map = characteristics?.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
        val jpegSizes = map?.getOutputSizes(ImageFormat.JPEG)
        val jpegSize = jpegSizes?.maxByOrNull { it.width * it.height } ?: Size(1920, 1080)
        val yuvSizes = map?.getOutputSizes(ImageFormat.YUV_420_888)
        val yuvSize = yuvSizes?.find { it.width == 640 && it.height == 480 }
            ?: yuvSizes?.minByOrNull { abs(it.width - 640) + abs(it.height - 480) }
            ?: Size(640, 480)

        cameraImageReader = ImageReader.newInstance(jpegSize.width, jpegSize.height, ImageFormat.JPEG, 2)
        cameraImageReader?.setOnImageAvailableListener({ reader ->
            val image = reader.acquireLatestImage() ?: return@setOnImageAvailableListener
            val deferred = photoDeferred
            if (deferred == null || deferred.isCompleted) { image.close(); return@setOnImageAvailableListener }
            try {
                val buffer = image.planes[0].buffer
                val bytes = ByteArray(buffer.remaining())
                buffer.get(bytes)
                val photoFile = File(currentServedPath, "capture.jpg")
                FileOutputStream(photoFile).use { it.write(bytes) }
                deferred.complete(photoFile)
                photoDeferred = null
            } catch (e: Exception) { deferred.completeExceptionally(e)
            } finally { image.close() }
        }, backgroundHandler)

        previewImageReader = ImageReader.newInstance(yuvSize.width, yuvSize.height, ImageFormat.YUV_420_888, 2)
        previewImageReader?.setOnImageAvailableListener({ reader ->
            reader.acquireLatestImage()?.close()
        }, backgroundHandler)

        try {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
                cameraManager?.openCamera(cameraId!!, object : CameraDevice.StateCallback() {
                    override fun onOpened(camera: CameraDevice) {
                        cameraDevice = camera
                        val surfaces = listOf(cameraImageReader!!.surface, previewImageReader!!.surface)
                        camera.createCaptureSession(surfaces, object : CameraCaptureSession.StateCallback() {
                            override fun onConfigured(session: CameraCaptureSession) {
                                captureSession = session
                                updateCaptureRequest()
                            }
                            override fun onConfigureFailed(session: CameraCaptureSession) {
                                Log.e("KtorServer", "Camera capture session configuration failed")
                            }
                        }, backgroundHandler)
                    }
                    override fun onDisconnected(camera: CameraDevice) { camera.close(); cameraDevice = null; captureSession = null }
                    override fun onError(camera: CameraDevice, error: Int) { camera.close(); cameraDevice = null; captureSession = null }
                }, backgroundHandler)
            }
        } catch (e: Exception) { e.printStackTrace() }
    }

    private fun updateCaptureRequest() {
        val device = cameraDevice ?: return
        val session = captureSession ?: return
        try {
            val builder = device.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW)
            builder.addTarget(previewImageReader!!.surface)
            builder.set(CaptureRequest.FLASH_MODE, if (isFlashlightOn) CaptureRequest.FLASH_MODE_TORCH else CaptureRequest.FLASH_MODE_OFF)
            session.setRepeatingRequest(builder.build(), null, backgroundHandler)
            if (cameraId != null) {
                try {
                    cameraManager?.setTorchMode(cameraId!!, isFlashlightOn)
                } catch (e: Exception) { e.printStackTrace() }
            }
        } catch (e: Exception) { e.printStackTrace() }
    }

    private fun setScreenTimeout(minutes: Int) {
        if (!Settings.System.canWrite(this)) return
        val timeoutMs = if (minutes <= 0) 24 * 60 * 60 * 1000 else minutes * 60 * 1000
        try {
            Settings.System.putInt(contentResolver, Settings.System.SCREEN_OFF_TIMEOUT, timeoutMs)
        } catch (e: Exception) { e.printStackTrace() }
    }

    private suspend fun takePhoto(): File {
        if (cameraDevice == null || captureSession == null) {
            val cameraOpened = CompletableDeferred<Boolean>()
            runOnUiThread {
                startCamera()
            }
            repeat(30) {
                if (cameraDevice != null && captureSession != null) {
                    cameraOpened.complete(true)
                    return@repeat
                }
                delay(100)
            }
            if (cameraDevice == null || captureSession == null) {
                throw Exception("Camera not ready")
            }
        }

        val session = captureSession ?: throw Exception("Camera not ready")
        val device = cameraDevice ?: throw Exception("Camera not ready")
        photoDeferred = CompletableDeferred()
        val builder = device.createCaptureRequest(CameraDevice.TEMPLATE_STILL_CAPTURE)
        builder.addTarget(cameraImageReader!!.surface)
        if (isFlashlightOn) {
            builder.set(CaptureRequest.FLASH_MODE, CaptureRequest.FLASH_MODE_TORCH)
            try {
                if (cameraId != null) {
                    cameraManager?.setTorchMode(cameraId!!, true)
                }
            } catch (e: Exception) { e.printStackTrace() }
        }
        session.capture(builder.build(), null, backgroundHandler)
        val resultFile = photoDeferred!!.await()
        if (isFlashlightOn && cameraId != null) {
            try {
                cameraManager?.setTorchMode(cameraId!!, true)
            } catch (e: Exception) { e.printStackTrace() }
        }
        return resultFile
    }

    private fun createDefaultIndexHtml(dir: File) {
        val indexFile = File(dir, "index.html")
        val html = """
            <!DOCTYPE html>
            <html>
            <head>
                <title>Android Remote Photo</title>
                <meta name="viewport" content="width=device-width, initial-scale=1.0">
                <style>
                    body { font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, sans-serif; margin: 0; background-color: #000; color: white; overflow: hidden; height: 100vh; display: flex; flex-direction: column; }
                    .controls { position: absolute; bottom: 30px; left: 0; right: 0; display: flex; justify-content: center; gap: 15px; z-index: 100; padding: 0 20px; flex-wrap: wrap; }
                    button, .btn-link { padding: 18px 25px; font-size: 0.9rem; cursor: pointer; border: none; border-radius: 50px; font-weight: bold; box-shadow: 0 4px 20px rgba(0,0,0,0.6); transition: background-color 0.2s, transform 0.1s; text-decoration: none; display: flex; align-items: center; justify-content: center; }
                    button:active { transform: scale(0.95); }
                    .btn-photo { background-color: #fff; color: #000; min-width: 140px; }
                    .btn-download { background-color: #2196F3; color: #fff; min-width: 140px; display: none; }
                    .btn-torch { background-color: #333; color: #fff; min-width: 110px; border: 1px solid #444; }
                    .btn-torch.active { background-color: #ffc107; color: #000; border-color: #ffc107; }
                    .btn-wallpaper { background-color: #4CAF50; color: white; display: none; }
                    .upload-section { position: absolute; top: 130px; left: 0; right: 0; display: flex; flex-direction: column; align-items: center; z-index: 100; gap: 10px; }
                    .btn-upload { background-color: #9C27B0; color: white; padding: 10px 20px; border-radius: 20px; font-size: 0.8rem; }
                    #fileInput { display: none; }
                    #fullScreenImage { width: 100vw; height: 100vh; object-fit: contain; display: none; background-color: #000; }
                    .welcome-msg { position: absolute; top: 50%; left: 50%; transform: translate(-50%, -50%); text-align: center; width: 100%; }
                    .loading { display: none; position: absolute; top: 30px; left: 50%; transform: translateX(-50%); background: rgba(255,255,255,0.9); color: #000; padding: 12px 25px; border-radius: 30px; font-weight: bold; z-index: 200; }
                    .timeout-container { position: absolute; top: 80px; left: 0; right: 0; display: flex; flex-direction: column; align-items: center; z-index: 100; }
                    input[type=range] { width: 80%; max-width: 300px; margin: 10px 0; }
                    .timeout-label { font-size: 0.8rem; background: rgba(0,0,0,0.5); padding: 5px 15px; border-radius: 15px; }
                </style>
            </head>
            <body>
                ${getSidebarHtml()}
                <div id="welcome" class="welcome-msg"><h1>REMOTE CAMERA</h1><p>Ready to capture</p></div>
                <div id="loading" class="loading">CAPTURING...</div>
                <div class="timeout-container">
                    <div class="timeout-label">Screen Timeout: <span id="timeoutVal">1</span> min</div>
                    <input type="range" min="0" max="30" value="1" id="timeoutSlider" oninput="updateTimeout(this.value)">
                </div>
                <div class="upload-section">
                    <input type="file" id="fileInput" accept="image/*" onchange="uploadWallpaper(this)">
                    <button class="btn-upload" onclick="document.getElementById('fileInput').click()">UPLOAD & SET WALLPAPER</button>
                </div>
                <img id="fullScreenImage">
                <div class="controls">
                    <button id="torchBtn" class="btn-torch" onclick="toggleFlashlight()">TORCH: OFF</button>
                    <button class="btn-photo" onclick="capturePhoto()">TAKE PHOTO</button>
                    <button id="setWallpaperBtn" class="btn-wallpaper btn-link" onclick="setWallpaperFromPhoto()">SET AS WALLPAPER</button>
                    <a id="downloadBtn" href="#" download="capture.jpg" class="btn-link btn-download">DOWNLOAD</a>
                </div>
                <script>
                    let currentImageUrl = '';
                    async function toggleFlashlight() {
                        const btn = document.getElementById('torchBtn');
                        try {
                            const response = await fetch('/api/flashlight', { method: 'POST' });
                            const data = await response.json();
                            if (data.status === 'on') { btn.classList.add('active'); btn.innerText = 'TORCH: ON'; }
                            else { btn.classList.remove('active'); btn.innerText = 'TORCH: OFF'; }
                        } catch (e) { console.error(e); }
                    }
                    async function updateTimeout(val) {
                        document.getElementById('timeoutVal').innerText = val == 0 ? 'ALWAYS ON' : val;
                        try { await fetch('/api/screen-timeout?minutes=' + val, { method: 'POST' }); } catch (e) { console.error(e); }
                    }
                    async function capturePhoto() {
                        const loader = document.getElementById('loading');
                        loader.style.display = 'block';
                        try {
                            const response = await fetch('/api/take-photo', { method: 'POST' });
                            const data = await response.json();
                            if (data.url) {
                                currentImageUrl = data.url + '?t=' + new Date().getTime();
                                document.getElementById('fullScreenImage').src = currentImageUrl;
                                document.getElementById('fullScreenImage').style.display = 'block';
                                document.getElementById('downloadBtn').href = currentImageUrl;
                                document.getElementById('downloadBtn').style.display = 'flex';
                                document.getElementById('setWallpaperBtn').style.display = 'flex';
                                document.getElementById('welcome').style.display = 'none';
                            }
                        } catch (e) { alert('Error taking photo'); } finally { loader.style.display = 'none'; }
                    }
                    async function setWallpaperFromPhoto() {
                        try {
                            const response = await fetch('/api/set-wallpaper-last', { method: 'POST' });
                            const data = await response.json();
                            if (data.status === 'success') alert('Wallpaper set!');
                            else alert('Error: ' + data.error);
                        } catch (e) { alert('Error setting wallpaper'); }
                    }
                    async function uploadWallpaper(input) {
                        if (!input.files || !input.files[0]) return;
                        const formData = new FormData();
                        formData.append('image', input.files[0]);
                        try {
                            const response = await fetch('/api/set-wallpaper-upload', {
                                method: 'POST',
                                body: formData
                            });
                            const data = await response.json();
                            if (data.status === 'success') alert('Wallpaper set from upload!');
                            else alert('Error: ' + data.error);
                        } catch (e) { alert('Error uploading wallpaper'); }
                        input.value = '';
                    }
                </script>
                ${getWatchdogScript(currentServedPath)}
            </body>
            </html>
        """.trimIndent()
        try { indexFile.writeText(html) } catch (e: Exception) { e.printStackTrace() }
    }

    private fun startServer() {
        server = embeddedServer(CIO, host = "0.0.0.0", port = 8080) {
            routing {
                post("/api/flashlight") {
                    try {
                        isFlashlightOn = !isFlashlightOn
                        updateCaptureRequest()
                        call.respondText("{\"status\": \"${if (isFlashlightOn) "on" else "off"}\"}", ContentType.Application.Json)
                    } catch (e: Exception) { call.respond(HttpStatusCode.InternalServerError, "{\"error\": \"${e.message}\"}") }
                }

                post("/api/screen-timeout") {
                    val minutes = call.request.queryParameters["minutes"]?.toIntOrNull() ?: 1
                    setScreenTimeout(minutes)
                    call.respondText("{\"timeout\": $minutes}", ContentType.Application.Json)
                }

                post("/api/take-photo") {
                    try {
                        val photoFile = takePhoto()
                        lastPhotoFile = photoFile
                        call.respondText("{\"url\": \"/${photoFile.name}\"}", ContentType.Application.Json)
                    } catch (e: Exception) {
                        call.respond(HttpStatusCode.InternalServerError, "{\"error\": \"${e.message}\"}")
                    }
                }

                post("/api/set-wallpaper-last") {
                    try {
                        val file = lastPhotoFile ?: throw Exception("No photo taken yet")
                        val bitmap = BitmapFactory.decodeFile(file.absolutePath)
                        WallpaperManager.getInstance(this@MainActivity).setBitmap(bitmap)
                        call.respondText("{\"status\": \"success\"}", ContentType.Application.Json)
                    } catch (e: Exception) {
                        call.respond(HttpStatusCode.InternalServerError, "{\"error\": \"${e.message}\"}")
                    }
                }

                post("/api/set-wallpaper-upload") {
                    try {
                        val multipart = call.receiveMultipart()
                        var bitmap: android.graphics.Bitmap? = null
                        multipart.forEachPart { part ->
                            if (part is PartData.FileItem) {
                                val bytes = part.streamProvider().readBytes()
                                bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                            }
                            part.dispose()
                        }
                        if (bitmap != null) {
                            WallpaperManager.getInstance(this@MainActivity).setBitmap(bitmap)
                            call.respondText("{\"status\": \"success\"}", ContentType.Application.Json)
                        } else {
                            call.respond(HttpStatusCode.BadRequest, "{\"error\": \"No image uploaded\"}")
                        }
                    } catch (e: Exception) {
                        call.respond(HttpStatusCode.InternalServerError, "{\"error\": \"${e.message}\"}")
                    }
                }

                get("/api/notifications") {
                    val list = NotificationReceiverService.notifications
                    val json = Gson().toJson(list)
                    call.respondText(json, ContentType.Application.Json)
                }

                get("/api/current-mode") {
                    call.respondText(currentServedPath)
                }

                post("/api/change-mode") {
                    val path = call.request.queryParameters["path"] ?: return@post call.respond(HttpStatusCode.BadRequest)
                    runOnUiThread {
                        when (path) {
                            NOTIFICATIONS_TAG -> startNotificationsServing()
                            GPS_TAG -> startGpsServing()
                            BATTERY_TAG -> startBatteryServing()
                            else -> {
                                currentServedPath = path
                            }
                        }
                    }
                    call.respondText("OK")
                }

                get("/api/gps") {
                    val loc = lastLocation
                    if (loc != null) {
                        val map = mapOf(
                            "latitude" to loc.latitude,
                            "longitude" to loc.longitude,
                            "altitude" to loc.altitude,
                            "speed" to loc.speed,
                            "accuracy" to loc.accuracy,
                            "time" to loc.time
                        )
                        call.respondText(Gson().toJson(map), ContentType.Application.Json)
                    } else {
                        call.respondText("{\"error\": \"Waiting for GPS signal...\"}", ContentType.Application.Json)
                    }
                }

                get("/api/battery") {
                    val info = getBatteryInfo()
                    call.respondText(Gson().toJson(info), ContentType.Application.Json)
                }

                get("/api/apps") {
                    val apps = getInstalledApps()
                    call.respondText(Gson().toJson(apps), ContentType.Application.Json)
                }

                post("/api/launch-app") {
                    val pkg = call.request.queryParameters["package"] ?: return@post call.respond(HttpStatusCode.BadRequest)
                    val intent = packageManager.getLaunchIntentForPackage(pkg)
                    if (intent != null) {
                        startActivity(intent)
                        call.respondText("Launched")
                    } else {
                        call.respond(HttpStatusCode.NotFound, "App not found")
                    }
                }

                post("/api/bring-to-foreground") {
                    try {
                        bringAppToForeground()
                        call.respondText("Brought to foreground")
                    } catch (e: Exception) {
                        call.respond(HttpStatusCode.InternalServerError, "Error: ${e.message}")
                    }
                }

                get("/api/download-apk") {
                    val pkg = call.request.queryParameters["package"] ?: return@get call.respond(HttpStatusCode.BadRequest)
                    try {
                        val appInfo = packageManager.getApplicationInfo(pkg, 0)
                        val apkFile = File(appInfo.sourceDir)
                        if (apkFile.exists()) {
                            call.response.header("Content-Disposition", "attachment; filename=\"${pkg}.apk\"")
                            call.respondFile(apkFile)
                        } else {
                            call.respond(HttpStatusCode.NotFound, "APK file not found")
                        }
                    } catch (e: Exception) {
                        call.respond(HttpStatusCode.InternalServerError, "Error: ${e.message}")
                    }
                }

                get("/api/logcat") {
                    try {
                        val process = Runtime.getRuntime().exec("logcat -d -t 100")
                        val reader = process.inputStream.bufferedReader()
                        val logs = reader.readLines()
                        call.respondText(Gson().toJson(logs), ContentType.Application.Json)
                    } catch (e: Exception) {
                        call.respond(HttpStatusCode.InternalServerError, "Error reading logs")
                    }
                }

                get("/api/pebble-screenshot") {
                    val bitmap = lastPebbleScreenshot
                    if (bitmap != null) {
                        val out = ByteArrayOutputStream()
                        bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
                        call.respondBytes(out.toByteArray(), ContentType.Image.PNG)
                    } else {
                        // Return a default blank pebble screen
                        val dummy = Bitmap.createBitmap(144, 168, Bitmap.Config.ARGB_8888)
                        dummy.eraseColor(android.graphics.Color.DKGRAY)
                        val out = ByteArrayOutputStream()
                        dummy.compress(Bitmap.CompressFormat.PNG, 100, out)
                        call.respondBytes(out.toByteArray(), ContentType.Image.PNG)
                    }
                }

                post("/api/pebble-take-screenshot") {
                    val bitmap = PebbleScreenshotHelper.captureScreenshot()
                    if (bitmap != null) {
                        lastPebbleScreenshot = bitmap
                        call.respondText("OK")
                    } else {
                        call.respond(HttpStatusCode.InternalServerError, "Failed to capture screenshot from Pebble")
                    }
                }

                get("/") {
                    try {
                        val currentPath = currentServedPath
                        Log.d("KtorServer", "GET / received, currentPath=$currentPath")
                        when (currentPath) {
                            NOTIFICATIONS_TAG -> call.respondText(getNotificationsHtml(), ContentType.Text.Html)
                            GPS_TAG -> call.respondText(getGpsHtml(), ContentType.Text.Html)
                            BATTERY_TAG -> call.respondText(getBatteryHtml(), ContentType.Text.Html)
                            APPS_TAG -> call.respondText(getAppsHtml(), ContentType.Text.Html)
                            LOGCAT_TAG -> call.respondText(getLogcatHtml(), ContentType.Text.Html)
                            PEBBLE_TAG -> call.respondText(getPebbleHtml(), ContentType.Text.Html)
                            else -> {
                                val dir = File(currentPath)
                                val indexHtml = File(dir, "index.html")
                                if (indexHtml.exists()) {
                                    call.respondFile(indexHtml)
                                } else {
                                    val files = dir.listFiles()?.sortedWith(compareBy({ !it.isDirectory }, { it.name })) ?: emptyList()
                                    call.respondText(generateDirectoryListing("", files), ContentType.Text.Html)
                                }
                            }
                        }
                    } catch (e: Exception) {
                        Log.e("KtorServer", "Error in GET /", e)
                        call.respondText("Internal Error: ${e.message}", ContentType.Text.Plain, HttpStatusCode.InternalServerError)
                    }
                }
                
                get("/{path...}") {
                    try {
                        val relativePath = call.parameters.getAll("path")?.joinToString("/") ?: ""
                        val currentPath = currentServedPath
                        Log.d("KtorServer", "GET /$relativePath received, currentPath=$currentPath")
                        if (relativePath == "index.html" || relativePath == "index.htm") {
                            when (currentPath) {
                                NOTIFICATIONS_TAG -> { call.respondText(getNotificationsHtml(), ContentType.Text.Html); return@get }
                                GPS_TAG -> { call.respondText(getGpsHtml(), ContentType.Text.Html); return@get }
                                BATTERY_TAG -> { call.respondText(getBatteryHtml(), ContentType.Text.Html); return@get }
                                APPS_TAG -> { call.respondText(getAppsHtml(), ContentType.Text.Html); return@get }
                                LOGCAT_TAG -> { call.respondText(getLogcatHtml(), ContentType.Text.Html); return@get }
                                PEBBLE_TAG -> { call.respondText(getPebbleHtml(), ContentType.Text.Html); return@get }
                            }
                        }
                        val requestedFile = File(File(currentPath), relativePath)
                        if (!requestedFile.exists()) { call.respond(HttpStatusCode.NotFound, "File not found"); return@get }
                        if (requestedFile.isDirectory) {
                            val indexHtml = File(requestedFile, "index.html")
                            val indexHtm = File(requestedFile, "index.htm")
                            when {
                                indexHtml.exists() -> call.respondFile(indexHtml)
                                indexHtm.exists() -> call.respondFile(indexHtm)
                                else -> {
                                    val files = requestedFile.listFiles()?.sortedWith(compareBy({ !it.isDirectory }, { it.name })) ?: emptyList()
                                    call.respondText(generateDirectoryListing(relativePath, files), ContentType.Text.Html)
                                }
                            }
                        } else { call.respondFile(requestedFile) }
                    } catch (e: Exception) {
                        Log.e("KtorServer", "Error in GET path", e)
                        call.respondText("Internal Error: ${e.message}", ContentType.Text.Plain, HttpStatusCode.InternalServerError)
                    }
                }
            }
        }.start(wait = false)
    }

    private fun generateDirectoryListing(relativePath: String, files: List<File>): String {
        return buildString {
            append("<html><head><title>Index of /$relativePath</title>")
            append("<meta name=\"viewport\" content=\"width=device-width, initial-scale=1.0\">")
            append("<style>body{font-family:sans-serif;padding:20px;} li{margin:10px 0;} a{text-decoration:none;color:#007bff;} a:hover{text-decoration:underline;}</style>")
            append("</head><body>")
            append(getSidebarHtml())
            append("<h1>Index of /$relativePath</h1><hr><ul>")
            if (relativePath.isNotEmpty()) append("<li><a href=\"..\">.. (Parent Directory)</a></li>")
            files.forEach { file ->
                val name = file.name + (if (file.isDirectory) "/" else "")
                append("<li><a href=\"$name\">$name</a></li>")
            }
            append("</ul><hr>")
            append(getWatchdogScript(currentServedPath))
            append("</body></html>")
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        stopLocationUpdates()
        server?.stop(1000, 5000)
        captureSession?.close()
        cameraDevice?.close()
        cameraImageReader?.close()
        previewImageReader?.close()
        backgroundThread?.quitSafely()
    }

    private fun getIpAddress(): String {
        try {
            val interfaces = NetworkInterface.getNetworkInterfaces()
            while (interfaces.hasMoreElements()) {
                val networkInterface = interfaces.nextElement()
                val addresses = networkInterface.inetAddresses
                while (addresses.hasMoreElements()) {
                    val address = addresses.nextElement()
                    if (!address.isLoopbackAddress && (address is InetAddress) && (address.address.size == 4)) {
                        return address.hostAddress ?: "Unknown"
                    }
                }
            }
        } catch (e: Exception) { e.printStackTrace() }
        return "127.0.0.1"
    }
}

@Composable
fun Android_viawebApp(
    ipAddress: String,
    currentServedPath: String,
    favoritePaths: List<String>,
    onPathChanged: (String) -> Unit,
    onToggleFavorite: (String) -> Unit,
    onExit: () -> Unit
) {
    var currentDestination by rememberSaveable { mutableStateOf(AppDestinations.HOME) }
    val serverUrl = "http://$ipAddress:8080"

    NavigationSuiteScaffold(
        navigationSuiteItems = {
            AppDestinations.entries.forEach {
                item(
                    icon = { Icon(painterResource(it.icon), contentDescription = it.label) },
                    label = { Text(it.label) },
                    selected = it == currentDestination,
                    onClick = { currentDestination = it },
                )
            }
            item(
                icon = { Icon(Icons.AutoMirrored.Filled.ExitToApp, contentDescription = "Exit") },
                label = { Text("Exit") },
                selected = false,
                onClick = onExit,
            )
        }
    ) {
        Scaffold(modifier = Modifier.fillMaxSize()) { innerPadding ->
            when (currentDestination) {
                AppDestinations.HOME -> HomeScreen(serverUrl, currentServedPath, innerPadding)
                AppDestinations.FILES -> FileBrowserScreen(currentServedPath, onPathChanged, onToggleFavorite, favoritePaths, innerPadding)
                AppDestinations.FAVORITES -> FavoritesScreen(favoritePaths, currentServedPath, onPathChanged, innerPadding)
            }
        }
    }
}

@Composable
fun HomeScreen(serverUrl: String, currentServedPath: String, padding: androidx.compose.foundation.layout.PaddingValues) {
    val uriHandler = LocalUriHandler.current
    val qrCodeBitmap = remember(serverUrl) { generateQrCode(serverUrl) }
    Column(
        modifier = Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(text = "Web Server Address:", style = MaterialTheme.typography.titleMedium)
        Text(
            text = serverUrl,
            style = MaterialTheme.typography.headlineSmall.copy(color = MaterialTheme.colorScheme.primary),
            modifier = Modifier.clickable { uriHandler.openUri(serverUrl) }
        )
        Spacer(modifier = Modifier.height(16.dp))
        qrCodeBitmap?.let {
            Image(bitmap = it.asImageBitmap(), contentDescription = "QR Code for $serverUrl", modifier = Modifier.size(250.dp))
        }
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = when(currentServedPath) {
                NOTIFICATIONS_TAG -> "Notifications Display Active"
                GPS_TAG -> "GPS Tracking Active"
                BATTERY_TAG -> "Battery Monitor Active"
                APPS_TAG -> "App Launcher Active"
                LOGCAT_TAG -> "System Logcat Active"
                PEBBLE_TAG -> "Pebble Screenshot Active"
                else -> "Serving: $currentServedPath"
            },
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.padding(16.dp)
        )
    }
}

@Composable
fun FavoritesScreen(
    favoritePaths: List<String>,
    currentServedPath: String,
    onPathChanged: (String) -> Unit,
    padding: androidx.compose.foundation.layout.PaddingValues
) {
    Column(modifier = Modifier.fillMaxSize().padding(padding)) {
        Text(text = "Favorite Folders", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.padding(16.dp))
        HorizontalDivider()
        LazyColumn(modifier = Modifier.weight(1f)) {
            items(favoritePaths) { path ->
                Row(
                    modifier = Modifier.fillMaxWidth().clickable { onPathChanged(path) }.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = when(path) {
                            NOTIFICATIONS_TAG -> Icons.Default.Notifications
                            GPS_TAG -> Icons.Default.LocationOn
                            BATTERY_TAG -> Icons.Default.BatteryFull
                            APPS_TAG -> Icons.Default.Apps
                            LOGCAT_TAG -> Icons.Default.List
                            PEBBLE_TAG -> Icons.Default.Watch
                            else -> Icons.Default.Folder
                        },
                        contentDescription = null,
                        tint = if (path == currentServedPath) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondary
                    )
                    Spacer(modifier = Modifier.width(16.dp))
                    Column {
                        Text(
                            text = when(path) {
                                NOTIFICATIONS_TAG -> "Notifications"
                                GPS_TAG -> "GPS Tracker"
                                BATTERY_TAG -> "Battery Status"
                                APPS_TAG -> "App Launcher"
                                LOGCAT_TAG -> "System Logcat"
                                PEBBLE_TAG -> "Pebble Watch"
                                else -> File(path).name.ifEmpty { "Root" }
                            },
                            style = MaterialTheme.typography.bodyLarge
                        )
                        Text(
                            text = when(path) {
                                NOTIFICATIONS_TAG -> "Last 10 Notifications"
                                GPS_TAG -> "Live Position Data"
                                BATTERY_TAG -> "Level and Health Info"
                                APPS_TAG -> "Launch Installed Apps"
                                LOGCAT_TAG -> "Live Android Logs"
                                PEBBLE_TAG -> "Watch Screenshot"
                                else -> path
                            },
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    if (path == currentServedPath) {
                        Spacer(modifier = Modifier.weight(1f))
                        Text(text = "Active", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                    }
                }
                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
            }
        }
    }
}

@Composable
fun FileBrowserScreen(
    currentServedPath: String,
    onPathChanged: (String) -> Unit,
    onToggleFavorite: (String) -> Unit,
    favoritePaths: List<String>,
    padding: androidx.compose.foundation.layout.PaddingValues
) {
    var currentDir by remember { mutableStateOf(File(if (currentServedPath.startsWith("INTERNAL")) Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS).absolutePath else currentServedPath)) }
    val files = remember(currentDir) { currentDir.listFiles()?.sortedWith(compareBy({ !it.isDirectory }, { it.name })) ?: emptyList() }
    Column(modifier = Modifier.fillMaxSize().padding(padding)) {
        Row(modifier = Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { currentDir.parentFile?.let { currentDir = it } }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
            Text(text = currentDir.absolutePath, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
        }
        Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Button(onClick = { onPathChanged(currentDir.absolutePath) }, modifier = Modifier.weight(1f), enabled = currentDir.absolutePath != currentServedPath) {
                Text(if (currentDir.absolutePath == currentServedPath) "Currently Serving" else "Serve This Folder")
            }
            Spacer(modifier = Modifier.width(8.dp))
            IconButton(onClick = { onToggleFavorite(currentDir.absolutePath) }) {
                Icon(
                    imageVector = if (favoritePaths.contains(currentDir.absolutePath)) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                    contentDescription = "Toggle Favorite",
                    tint = if (favoritePaths.contains(currentDir.absolutePath)) androidx.compose.ui.graphics.Color.Red else MaterialTheme.colorScheme.outline
                )
            }
        }
        HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
        LazyColumn(modifier = Modifier.weight(1f)) {
            items(files) { file -> FileItem(file = file, onClick = { if (file.isDirectory) currentDir = file }) }
        }
    }
}

@Composable
fun FileItem(file: File, onClick: () -> Unit) {
    Row(modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(
            imageVector = if (file.isDirectory) Icons.Default.Folder else Icons.AutoMirrored.Filled.InsertDriveFile,
            contentDescription = null,
            tint = if (file.isDirectory) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondary
        )
        Spacer(modifier = Modifier.width(16.dp))
        Text(text = file.name, style = MaterialTheme.typography.bodyLarge)
    }
}

fun generateQrCode(text: String): Bitmap? {
    return try {
        val writer = QRCodeWriter()
        val bitMatrix = writer.encode(text, BarcodeFormat.QR_CODE, 512, 512)
        val width = bitMatrix.width
        val height = bitMatrix.height
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.RGB_565)
        for (x in 0 until width) { for (y in 0 until height) { bitmap[x, y] = if (bitMatrix.get(x, y)) Color.BLACK else Color.WHITE } }
        bitmap
    } catch (e: Exception) { null }
}

enum class AppDestinations(val label: String, val icon: Int) {
    HOME("Home", R.drawable.ic_home),
    FAVORITES("Favorites", R.drawable.ic_favorite),
    FILES("Files", R.drawable.ic_account_box),
}

@Composable
fun Greeting(name: String, modifier: Modifier = Modifier) {
    Text(text = "Hello $name!", modifier = modifier)
}

@Preview(showBackground = true)
@Composable
fun GreetingPreview() {
    Android_viawebTheme { Greeting("Android") }
}