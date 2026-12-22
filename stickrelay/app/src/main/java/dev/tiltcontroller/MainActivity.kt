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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import dev.tiltcontroller.transport.ControllerTrust
import dev.tiltcontroller.transport.GamepadRumble
import dev.tiltcontroller.transport.GamepadTransport
import dev.tiltcontroller.transport.LinkStatus
import dev.tiltcontroller.transport.PcEndpoint
import dev.tiltcontroller.transport.androidAddress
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
    private var pcRumble = 0

    private val neutralState = ControllerState()
    private val rumble by lazy { GamepadRumble(this) }
    private val trust by lazy { ControllerTrust(this) }
    private var controllerId by mutableStateOf<String?>(null)
    private var pairingCode by mutableStateOf<String?>(null)
    private val transport by lazy {
        GamepadTransport(
            dispatch = { task -> runOnUiThread { task() } },
            onStatus = { pcStatus = it },
            trust = trust,
            onCode = { pairingCode = it },
            onTrusted = {
                controllerId = trust.id
                rememberPc(it)
                trust.resume = true
            },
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
    private var saved by mutableStateOf(ControllerProfile())
    private var draft by mutableStateOf<ControllerProfile?>(null)
    private val settings get() = saved.settings
    private var showPresets by mutableStateOf(false)
    private var settingsControl by mutableStateOf<Control?>(null)
    private val leftPulse = FullPressurePulse()
    private val rightPulse = FullPressurePulse()
    private var showPcDialog by mutableStateOf(false)
    private var pcStatus by mutableStateOf(LinkStatus.OFFLINE)
    private var requestedPc by mutableStateOf<PcEndpoint?>(null)
    private var savedPc by mutableStateOf<PcEndpoint?>(null)
    private var localAddress by mutableStateOf<String?>(null)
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
        saved = preferences.loadProfile()
        savedPc = preferences.loadPc()
        controllerId = trust.id
        requestedPc = savedPc?.takeIf {
            if (it.wired) savedInstanceState?.getBoolean("gamepad.pcRequested") == true
            else controllerId != null && trust.resume
        }
        state = ControllerState(sensorAvailable = rotationSensor != null).withSavedTargets()
        draft = savedInstanceState?.getString("gamepad.draft")?.let { layout ->
            val target = savedInstanceState.getString("gamepad.tiltTarget") ?: saved.tiltTarget.name
            ControllerProfile(
                layout = decodeLayout(layout),
                tiltTarget = decodeStickTarget(target),
                settings = savedInstanceState.getString("controls.draft")?.let(::decodeSettings) ?: settings,
            )
        }
        setContent {
            val profile = draft ?: saved
            MaterialTheme(colorScheme = Cockpit) {
                CompositionLocalProvider(LocalControlSettings provides profile.settings) {
                    GamepadScreen(profile)
                }
            }
        }
    }

    @Composable
    private fun GamepadScreen(profile: ControllerProfile) {
        ControllerScreen(
            state = state,
            profile = profile,
            editing = draft != null,
            connectionStatus = pcStatus,
            onConnection = {
                showPcDialog = true
                pauseControls()
            },
            onPresets = { showPresets = true },
            onSettings = { settingsControl = it ?: Control.RT_ANALOG },
            onEdit = {
                draft = saved
                pauseControls()
            },
            onChangeLayout = { draft = draft?.copy(layout = it) },
            onChangeProfile = { draft = it },
            onDrivingLayout = {
                draft = draft?.copy(layout = preferences.drivingLayout(), tiltTarget = Control.LS)
            },
            onCancel = {
                draft = null
                publishInput()
                syncRumble()
            },
            onSave = ::saveLayout,
            onToggleTilt = ::toggleTilt,
            onCalibrate = ::recenterTilt,
            onInput = ::receiveInput,
        )
        if (draft != null && showPresets) {
            PresetDialog(
                profile = profile,
                preferences = preferences,
                onLoad = {
                    draft = it
                    showPresets = false
                },
                onDismiss = { showPresets = false },
            )
        }
        if (draft != null && settingsControl != null) {
            ControlSettingsDialog(
                selected = settingsControl,
                initial = profile,
                hasVibrator = rumble.hasVibrator,
                adjustableStrength = rumble.adjustableStrength,
                onApply = {
                    draft = it
                    settingsControl = null
                },
                onDismiss = { settingsControl = null },
            )
        }
        val endpoint = savedPc
        if (showPcDialog && endpoint != null) {
            PcConnectionDialog(
                initial = endpoint,
                status = pcStatus,
                canDisconnect = requestedPc != null,
                searching = discoveryRunning,
                discovered = discoveredPcs,
                localAddress = localAddress,
                searchedPort = searchedPort,
                onSearch = ::findPcs,
                onConnect = ::connectPc,
                pairingCode = pairingCode,
                controllerId = controllerId,
                onConfirm = transport::confirm,
                onDisconnect = ::disconnectPc,
                onForget = {
                    disconnectPc()
                    trust.forget()
                    controllerId = null
                },
                onDismiss = {
                    if (requestedPc?.wired == false && controllerId == null) disconnectPc()
                    showPcDialog = false
                    publishInput()
                    syncRumble()
                },
            )
        }
    }

    private fun toggleTilt() {
        if (!state.sensorReady) return
        if (!steering.calibrated) {
            recenterTilt()
            return
        }
        steering.clearCalibration()
        state = state.withInput(Control.TILT, Neutral).copy(calibrated = false)
    }

    private fun recenterTilt() {
        if (!state.sensorReady) return
        steering.calibrate()
        state = state.withInput(Control.TILT, Neutral).copy(calibrated = steering.calibrated)
        if (settings.tiltPulse && steering.calibrated) pulse()
    }

    private fun receiveInput(control: Control, input: GamepadInput, touching: Boolean) {
        val released = !touching && input == Neutral
        if (!released && (!playing || !lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))) return
        state = state.withInput(control, input, touching)
        val feedback = when (control) {
            Control.LT_ANALOG -> leftPulse.update(input.x) && settings.ltPulse
            Control.RT_ANALOG -> rightPulse.update(input.x) && settings.rtPulse
            else -> false
        }
        if (touching && feedback) pulse()
    }

    private fun pulse() = rumble.pulse(settings.pulseMs, settings.pulseStrength)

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
        leftPulse.update(0f)
        rightPulse.update(0f)
        transport.stop()
        super.onPause()
    }

    override fun onDestroy() {
        transport.close()
        super.onDestroy()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        draft?.let {
            outState.putString("gamepad.draft", encodeLayout(it.layout))
            outState.putString("controls.draft", encodeSettings(it.settings))
            outState.putString("gamepad.tiltTarget", it.tiltTarget.name)
        }
        outState.putBoolean("gamepad.pcRequested", requestedPc != null)
        super.onSaveInstanceState(outState)
    }

    private val playing get() = draft == null && !showPcDialog

    private fun pauseControls() {
        state = state.releaseAll()
        syncRumble()
    }

    private fun publishInput() {
        transport.submit(if (playing) state else neutralState)
    }

    private fun syncRumble() {
        rumble.update(if (playing && settings.gameRumble) pcRumble else 0)
    }

    private fun disconnectPc() {
        requestedPc = null
        trust.resume = false
        transport.stop()
    }

    private fun connectPc(endpoint: PcEndpoint) {
        trust.resume = !endpoint.wired && controllerId != null
        rememberPc(endpoint)
        transport.connect(endpoint)
    }

    private fun rememberPc(endpoint: PcEndpoint) {
        savedPc = endpoint
        requestedPc = endpoint
        preferences.savePc(endpoint)
    }

    private fun findPcs(port: Int) {
        if (discoveryRunning) return
        discoveryRunning = true
        searchedPort = null
        Thread({
            val local = runCatching { androidAddress() }.getOrNull()
            val results = runCatching { discoverPcs(port) }.getOrDefault(emptyList())
            runOnUiThread {
                if (!isDestroyed) {
                    localAddress = local
                    discoveredPcs = results
                    searchedPort = port
                    discoveryRunning = false
                }
            }
        }, "controller-discovery").start()
    }

    private fun ControllerState.withSavedTargets() = copy(
        tiltTarget = saved.tiltTarget,
        wheelTarget = settings.wheelTarget,
        sliderTarget = settings.sliderTarget,
    )

    private fun saveLayout() {
        saved = draft ?: return
        preferences.saveProfile(saved)
        draft = null
        state = state.withSavedTargets()
        syncRumble()
        updateSensor()
    }

    private fun updateSensor() {
        if (Control.TILT !in saved.layout) {
            if (listening) stopSensor()
        } else if (!listening) {
            val sensor = rotationSensor ?: return
            listening = sensorManager.registerListener(this, sensor, SensorManager.SENSOR_DELAY_GAME)
            if (!listening) state = state.copy(sensorAvailable = false)
        }
    }

    private fun stopSensor() {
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
        val value = steering.update(screenMatrix, settings.tilt)
        state = state.withInput(Control.TILT, if (draft == null) GamepadInput(value) else Neutral)
            .copy(sensorReady = true, calibrated = steering.calibrated)
    }

    override fun onAccuracyChanged(sensor: Sensor, accuracy: Int) = Unit
}
