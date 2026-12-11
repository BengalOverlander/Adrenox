package com.carncamp.tuvdash

import android.Manifest
import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.BatteryManager
import android.os.Bundle
import android.os.Looper
import android.provider.Settings
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import com.google.android.gms.location.*
import org.json.JSONObject
import kotlin.math.roundToInt

class MainActivity : AppCompatActivity(), SensorEventListener {

    private lateinit var webView: WebView
    private lateinit var sensorManager: SensorManager
    private lateinit var fusedLocationClient: FusedLocationProviderClient

    private val rotationMatrix = FloatArray(9)
    private val remappedMatrix = FloatArray(9)
    private val orientationAngles = FloatArray(3)

    private var rawPitch = 0f
    private var rawRoll = 0f
    private var pitchOffset = 0f
    private var rollOffset = 0f
    private var azimuthDeg = 0

    private var currentSpeedKmh = 0
    private var currentAltitudeM = 0
    private var currentLat = 22.5726
    private var currentLng = 88.3639
    private var batteryPct = 100

    private val batteryReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
            val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
            if (level >= 0 && scale > 0) {
                batteryPct = (level * 100) / scale
            }
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        webView = WebView(this).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.allowFileAccess = true
            webViewClient = WebViewClient()
            webChromeClient = WebChromeClient()
            addJavascriptInterface(DashboardBridge(), "AndroidBridge")
            loadUrl("file:///android_asset/index.html")
        }
        setContentView(webView)
        hideSystemBars()

        sensorManager = getSystemService(Context.SENSOR_SERVICE) as SensorManager
        fusedLocationClient = LocationServices.getFusedLocationProviderClient(this)

        registerReceiver(batteryReceiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        requestPermissionsAndStartLocation()

        MediaSessionBridgeService.onMetadataChanged = { title, artist, isPlaying, art, pct ->
            runOnUiThread {
                val payload = JSONObject().apply {
                    put("title", title)
                    put("artist", artist)
                    put("isPlaying", isPlaying)
                    put("art", art)
                    put("progress", pct)
                }
                webView.evaluateJavascript("updateYtMusic($payload);", null)
            }
        }
    }

    private fun hideSystemBars() {
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
            window.insetsController?.let {
                it.hide(WindowInsets.Type.statusBars() or WindowInsets.Type.navigationBars())
                it.systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            }
        } else {
            @Suppress("DEPRECATION")
            window.decorView.systemUiVisibility = (
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                    or View.SYSTEM_UI_FLAG_FULLSCREEN
                    or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
            )
        }
    }

    private fun requestPermissionsAndStartLocation() {
        if (ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION)
            != PackageManager.PERMISSION_GRANTED
        ) {
            ActivityCompat.requestPermissions(
                this,
                arrayOf(Manifest.permission.ACCESS_FINE_LOCATION),
                101
            )
            return
        }
        startLocationUpdates()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 101 && grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
            startLocationUpdates()
        }
    }

    @SuppressLint("MissingPermission")
    private fun startLocationUpdates() {
        val request = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 500L)
            .setMinUpdateIntervalMillis(250L)
            .build()

        fusedLocationClient.requestLocationUpdates(request, object : LocationCallback() {
            override fun onLocationResult(result: LocationResult) {
                val loc = result.lastLocation ?: return
                currentLat = loc.latitude
                currentLng = loc.longitude
                currentSpeedKmh = if (loc.hasSpeed()) (loc.speed * 3.6f).roundToInt() else 0
                if (loc.hasAltitude()) {
                    currentAltitudeM = loc.altitude.roundToInt()
                }
                pushTelemetryToWeb()
            }
        }, Looper.getMainLooper())
    }

    override fun onResume() {
        super.onResume()
        sensorManager.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)?.let {
            sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_UI)
        }
    }

    override fun onPause() {
        super.onPause()
        sensorManager.unregisterListener(this)
    }

    override fun onDestroy() {
        super.onDestroy()
        unregisterReceiver(batteryReceiver)
    }

    override fun onSensorChanged(event: SensorEvent) {
        if (event.sensor.type == Sensor.TYPE_ROTATION_VECTOR) {
            SensorManager.getRotationMatrixFromVector(rotationMatrix, event.values)
            SensorManager.remapCoordinateSystem(
                rotationMatrix,
                SensorManager.AXIS_X,
                SensorManager.AXIS_Z,
                remappedMatrix
            )
            SensorManager.getOrientation(remappedMatrix, orientationAngles)

            val az = Math.toDegrees(orientationAngles[0].toDouble()).toFloat()
            azimuthDeg = ((az + 360f) % 360f).roundToInt()
            rawPitch = Math.toDegrees(orientationAngles[1].toDouble()).toFloat()
            rawRoll = Math.toDegrees(orientationAngles[2].toDouble()).toFloat()

            pushTelemetryToWeb()
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}

    private fun pushTelemetryToWeb() {
        val calPitch = (rawPitch - pitchOffset).roundToInt()
        val calRoll = (rawRoll - rollOffset).roundToInt()
        val cardinal = getCardinalDirection(azimuthDeg)

        val json = JSONObject().apply {
            put("speed", currentSpeedKmh)
            put("alt", currentAltitudeM)
            put("pitch", calPitch)
            put("roll", calRoll)
            put("azimuth", azimuthDeg)
            put("cardinal", cardinal)
            put("lat", currentLat)
            put("lng", currentLng)
            put("battery", batteryPct)
        }
        webView.evaluateJavascript("updateTelemetry($json);", null)
    }

    private fun getCardinalDirection(deg: Int): String {
        val dirs = arrayOf("N", "NE", "E", "SE", "S", "SW", "W", "NW")
        return dirs[((deg + 22) / 45) % 8]
    }

    inner class DashboardBridge {
        @JavascriptInterface
        fun calibrateZero() {
            pitchOffset = rawPitch
            rollOffset = rawRoll
            pushTelemetryToWeb()
        }

        @JavascriptInterface
        fun mediaAction(action: String) {
            if (MediaSessionBridgeService.activeController == null) {
                launchPackage("com.google.android.apps.youtube.music")
            } else {
                MediaSessionBridgeService.sendCommand(action)
            }
        }

        @JavascriptInterface
        fun openNotificationAccess() {
            startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        }

        @JavascriptInterface
        fun launchPackage(pkg: String) {
            val intent = packageManager.getLaunchIntentForPackage(pkg)
            if (intent != null) {
                startActivity(intent)
            }
        }

        @JavascriptInterface
        fun openDialer() {
            startActivity(Intent(Intent.ACTION_DIAL))
        }

        @JavascriptInterface
        fun openVoiceAssistant() {
            try {
                startActivity(Intent(Intent.ACTION_VOICE_COMMAND).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK
                })
            } catch (_: Exception) {}
        }

        @JavascriptInterface
        fun openSettings() {
            startActivity(Intent(Settings.ACTION_SETTINGS))
        }

        @JavascriptInterface
        fun openAppDrawer() {
            val mainIntent = Intent(Intent.ACTION_MAIN, null).apply {
                addCategory(Intent.CATEGORY_LAUNCHER)
            }
            startActivity(Intent.createChooser(mainIntent, "Open App"))
        }
    }
}
