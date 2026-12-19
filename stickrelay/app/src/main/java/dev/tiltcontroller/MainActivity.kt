package dev.tiltcontroller

import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Bundle
import android.view.Surface
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import dev.tiltcontroller.transport.GamepadRumble
import dev.tiltcontroller.transport.GamepadTransport
import dev.tiltcontroller.transport.LinkStatus
import dev.tiltcontroller.transport.PcEndpoint
import dev.tiltcontroller.transport.discoverPcs

class MainActivity : ComponentActivity(), SensorEventListener {
    private val preferences by lazy { ControllerPreferences(this) }
    private val sensorManager by lazy { getSystemService(SensorManager::class.java) }
    private val rotationSensor by lazy {
        sensorManager.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR)
            ?: sensorManager.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
    }
    private val steering = TiltSteering()
    private val deviceMatrix = FloatArray(9)
    private val screenMatrix = FloatArray(9)
    private var lastDisplayRotation: Int? = null
    private var listening = false
    private var pendingCalibration = false
    private var pcRumble = 0

    private val neutralState = ControllerState()
    private val rumble by lazy { GamepadRumble(this) }
    private val transport by lazy {
        GamepadTransport(
            dispatch = { task -> runOnUiThread { task() } },
            onStatus = { pcStatus = it },
            onRumble = { strength ->
                pcRumble = strength
                syncRumble()
            },
        )
    }
    private var controllerState by mutableStateOf(ControllerState())
    private var state: ControllerState
        get() = controllerState
        set(value) {
            controllerState = value
            publishInput()
        }
    private var savedLayout by mutableStateOf(XboxLayout)
    private var savedTiltTarget by mutableStateOf(Control.LS)
    private var draft by mutableStateOf<ControlLayout?>(null)
    private var draftTiltTarget by mutableStateOf<Control?>(null)
    private var showPcDialog by mutableStateOf(false)
    private var pcStatus by mutableStateOf(LinkStatus.OFFLINE)
    private var requestedPc by mutableStateOf<PcEndpoint?>(null)
    private var savedPc by mutableStateOf<PcEndpoint?>(null)
    private var discoveryRunning by mutableStateOf(false)
    private var discoveredPcs by mutableStateOf(emptyList<String>())
    private var searchedPort by mutableStateOf<Int?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val transparent = android.graphics.Color.TRANSPARENT
        enableEdgeToEdge(SystemBarStyle.dark(transparent), SystemBarStyle.dark(transparent))
        if (android.os.Build.VERSION.SDK_INT >= 28) {
            window.attributes = window.attributes.apply {
                layoutInDisplayCutoutMode = if (android.os.Build.VERSION.SDK_INT >= 30) {
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                } else {
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                }
            }
        }
        enterFullscreen()
        savedLayout = preferences.loadLayout()
        savedTiltTarget = preferences.loadTiltTarget()
        savedPc = preferences.loadPc()
        requestedPc = savedPc?.takeIf { savedInstanceState?.getBoolean("gamepad.pcRequested") == true }
        state = ControllerState(sensorAvailable = rotationSensor != null, tiltTarget = savedTiltTarget)
        draft = savedInstanceState?.getString("gamepad.draft")?.let(::decodeLayout)
        draftTiltTarget = savedInstanceState?.getString("gamepad.tiltTarget")?.let {
            if (it == Control.RS.name) Control.RS else Control.LS
        }
        setContent {
            ControllerScreen(
                state = state,
                layout = draft ?: savedLayout,
                tiltTarget = draftTiltTarget ?: savedTiltTarget,
                editing = draft != null,
                connectionStatus = pcStatus,
                onConnection = {
                    showPcDialog = true
                    state = state.releaseAll()
                    syncRumble()
                },
                onEdit = {
                    pendingCalibration = false
                    state = state.releaseAll()
                    draft = savedLayout
                    draftTiltTarget = savedTiltTarget
                    publishInput()
                    syncRumble()
                },
                onChangeLayout = { draft = it },
                onChangeTiltTarget = { draftTiltTarget = it },
                onDrivingLayout = {
                    draft = preferences.drivingLayout()
                    draftTiltTarget = Control.LS
                },
                onCancel = {
                    draft = null
                    draftTiltTarget = null
                    publishInput()
                    syncRumble()
                },
                onSave = ::saveLayout,
                onToggleTilt = {
                    if (state.sensorAvailable) {
                        if (steering.calibrated || pendingCalibration) {
                            pendingCalibration = false
                            steering.clearCalibration()
                            state = state.withInput(Control.TILT, Neutral).copy(calibrated = false)
                        } else {
                            steering.calibrate()
                            pendingCalibration = !steering.calibrated
                            state = state.withInput(Control.TILT, Neutral).copy(calibrated = steering.calibrated)
                        }
                    }
                },
                onCalibrate = {
                    if (state.sensorAvailable) {
                        steering.calibrate()
                        pendingCalibration = !steering.calibrated
                        state = state.withInput(Control.TILT, Neutral).copy(calibrated = steering.calibrated)
                    }
                },
                onInput = { control, input, touching ->
                    if ((!touching && input == Neutral) ||
                        (draft == null && !showPcDialog && lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
                    ) {
                        state = state.withInput(control, input, touching)
                    }
                },
            )
            val endpoint = savedPc
            if (showPcDialog && endpoint != null) {
                MaterialTheme(colorScheme = Cockpit) {
                    PcConnectionDialog(
                        initial = endpoint,
                        status = pcStatus,
                        canDisconnect = requestedPc != null,
                        searching = discoveryRunning,
                        discovered = discoveredPcs,
                        searchedPort = searchedPort,
                        onSearch = ::findPcs,
                        onConnect = ::connectPc,
                        onDisconnect = {
                            requestedPc = null
                            transport.stop()
                        },
                        onDismiss = {
                            showPcDialog = false
                            publishInput()
                            syncRumble()
                        },
                    )
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        updateSensor()
        requestedPc?.let(transport::connect)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) enterFullscreen()
    }

    private fun enterFullscreen() {
        WindowCompat.getInsetsController(window, window.decorView).apply {
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsetsCompat.Type.systemBars())
        }
    }

    override fun onPause() {
        stopSensor()
        state = state.releaseAll()
        transport.stop()
        super.onPause()
    }

    override fun onDestroy() {
        transport.close()
        super.onDestroy()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        draft?.let { outState.putString("gamepad.draft", encodeLayout(it)) }
        draftTiltTarget?.let { outState.putString("gamepad.tiltTarget", it.name) }
        outState.putBoolean("gamepad.pcRequested", requestedPc != null)
        super.onSaveInstanceState(outState)
    }

    private fun publishInput() {
        transport.submit(if (draft == null && !showPcDialog) state else neutralState)
    }

    private fun syncRumble() {
        rumble.update(if (draft == null && !showPcDialog) pcRumble else 0)
    }

    private fun connectPc(endpoint: PcEndpoint) {
        savedPc = endpoint
        requestedPc = endpoint
        preferences.savePc(endpoint)
        transport.connect(endpoint)
    }

    private fun findPcs(port: Int) {
        if (discoveryRunning) return
        discoveryRunning = true
        searchedPort = null
        Thread({
            val results = runCatching { discoverPcs(port) }.getOrDefault(emptyList())
            runOnUiThread {
                if (!isDestroyed) {
                    discoveredPcs = results
                    searchedPort = port
                    discoveryRunning = false
                }
            }
        }, "controller-discovery").start()
    }

    private fun saveLayout() {
        savedLayout = draft ?: return
        savedTiltTarget = draftTiltTarget ?: savedTiltTarget
        preferences.saveLayout(savedLayout)
        preferences.saveTiltTarget(savedTiltTarget)
        draft = null
        draftTiltTarget = null
        state = state.copy(tiltTarget = savedTiltTarget)
        syncRumble()
        updateSensor()
    }

    private fun updateSensor() {
        if (Control.TILT !in savedLayout) {
            if (listening) stopSensor()
        } else if (!listening) {
            val sensor = rotationSensor ?: return
            listening = sensorManager.registerListener(this, sensor, SensorManager.SENSOR_DELAY_GAME)
            if (!listening) state = state.copy(sensorAvailable = false)
        }
    }

    private fun stopSensor() {
        pendingCalibration = false
        if (listening) sensorManager.unregisterListener(this)
        listening = false
        lastDisplayRotation = null
        steering.reset()
        state = state.withInput(Control.TILT, Neutral).copy(sensorReady = false, calibrated = false)
    }

    override fun onSensorChanged(event: SensorEvent) {
        if (!listening) return
        val rotation = window.decorView.display?.rotation ?: return
        if (rotation != lastDisplayRotation) {
            pendingCalibration = false
            steering.reset()
            lastDisplayRotation = rotation
        }

        SensorManager.getRotationMatrixFromVector(deviceMatrix, event.values)
        val (screenX, screenY) = when (rotation) {
            Surface.ROTATION_90 -> SensorManager.AXIS_Y to SensorManager.AXIS_MINUS_X
            Surface.ROTATION_180 -> SensorManager.AXIS_MINUS_X to SensorManager.AXIS_MINUS_Y
            Surface.ROTATION_270 -> SensorManager.AXIS_MINUS_Y to SensorManager.AXIS_X
            else -> SensorManager.AXIS_X to SensorManager.AXIS_Y
        }
        if (!SensorManager.remapCoordinateSystem(deviceMatrix, screenX, screenY, screenMatrix)) return
        var value = steering.update(screenMatrix)
        if (pendingCalibration && !steering.calibrated) {
            steering.calibrate()
            pendingCalibration = false
            value = steering.update(screenMatrix)
        }
        state = state.withInput(Control.TILT, if (draft == null) GamepadInput(value) else Neutral)
            .copy(sensorReady = true, calibrated = steering.calibrated)
    }

    override fun onAccuracyChanged(sensor: Sensor, accuracy: Int) = Unit
}
