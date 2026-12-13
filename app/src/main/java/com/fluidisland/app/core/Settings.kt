package com.fluidisland.app.core

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.spring
import org.json.JSONObject

enum class IslandStyle(val label: String) {
    OLED("OLED Pitch Black"),
    FROSTED("Frosted Dark Glass"),
    LIQUID_GLASS("Liquid Glass (iOS 26/27)"),
    NEON("Neon Rim Glow"),
    ADAPTIVE("Adaptive Album Gradient"),
    OUTLINE("Minimal Outline")
}

enum class AnimPreset(val label: String, val damping: Float, val stiffness: Float) {
    IOS27("iOS 27 Classic", 0.85f, 322f),
    ORIGIN7("OriginOS 7 Atomic", 0.78f, 540f),
    COLOROS17("ColorOS 17 Fluid", 0.92f, 280f),
    JELLY("Liquid Jelly (Elastic)", 0.52f, 240f),
    SNAPPY("Snappy Minimal", 1.0f, 900f),
    CUSTOM("Custom", 0.85f, 322f)
}

enum class ParticleEffect(val label: String) {
    NONE("Mati"),
    SNOW("Snowfall"),
    RAIN("Gentle Rain"),
    AURORA("Aurora Shimmer"),
    STARS("Starlight Sparkles"),
    AUDIO_PULSE("Audio-Reactive Pulse"),
    CYBER_GRID("Cyber Grid")
}

enum class PerfMode(val label: String) { AUTO("Otomatis"), ON("Selalu hemat"), OFF("Performa penuh") }
enum class TapAction(val label: String) { OPEN_APP("Buka aplikasi"), EXPAND("Perluas island"), SHADE("Panel notifikasi") }
enum class BiometricMode(val label: String) { AUTO("Otomatis"), FACE("Face unlock"), FINGERPRINT("Sidik jari") }

data class AppRule(val enabled: Boolean = true, val accent: Int = 0)

data class IslandSettings(
    val masterEnabled: Boolean = true,
    val onboardingDone: Boolean = false,

    // geometry
    val compactWidthDp: Float = 190f,
    val compactHeightDp: Float = 34f,
    val offsetXDp: Float = 0f,
    val offsetYDp: Float = 0f,
    val expandedRadiusDp: Float = 34f,
    val splitMode: Boolean = true,
    val showWhenIdle: Boolean = false,

    // style
    val style: IslandStyle = IslandStyle.LIQUID_GLASS,
    val refraction: Float = 0.6f,
    val distortion: Float = 0.5f,
    val chromatic: Float = 0.35f,
    val specular: Float = 0.7f,
    val blurRadiusDp: Float = 18f,
    val tintOpacity: Float = 0.55f,
    val realBlur: Boolean = false,

    // touch
    val touchGlow: Boolean = true,
    val touchRipple: Boolean = true,
    val touchTilt: Boolean = true,
    val tiltStrength: Float = 0.6f,

    // particles
    val particle: ParticleEffect = ParticleEffect.NONE,
    val particleDensity: Float = 0.5f,
    val particleSpeed: Float = 0.5f,
    val particleColor: Int = 0,

    // physics
    val preset: AnimPreset = AnimPreset.IOS27,
    val customDamping: Float = 0.85f,
    val customStiffness: Float = 322f,
    val customOvershoot: Float = 0f,
    val customSpeed: Float = 1f,
    val motionBlur: Boolean = true,
    val motionBlurIntensity: Float = 0.6f,

    // performance
    val perfMode: PerfMode = PerfMode.AUTO,
    val perfNoShader: Boolean = true,
    val perfNoMotionBlur: Boolean = true,
    val perfNoParticles: Boolean = true,
    val perfFps30: Boolean = true,

    // modules
    val modNotifications: Boolean = true,
    val modMedia: Boolean = true,
    val modLyrics: Boolean = true,
    val modCalls: Boolean = true,
    val modNavigation: Boolean = true,
    val modLive: Boolean = true,
    val modCharging: Boolean = true,
    val modBiometric: Boolean = true,
    val modBluetooth: Boolean = true,
    val modVolume: Boolean = true,
    val modPrivacy: Boolean = true,
    val modStatus: Boolean = true,
    val modClipboard: Boolean = false,
    val modNetSpeed: Boolean = false,
    val modLowBattery: Boolean = true,
    val modLandscape: Boolean = true,
    val autoHideFullscreen: Boolean = true,
    val shizukuStatusBar: Boolean = false,
    val statusHideClock: Boolean = true,
    val statusHideIcons: Boolean = true,

    // behaviour
    val biometricMode: BiometricMode = BiometricMode.AUTO,
    val tapAction: TapAction = TapAction.OPEN_APP,
    val haptics: Boolean = true,
    val notifLingerSec: Int = 12,
    val mediaPeek: Boolean = true,
    val pauseLingerSec: Int = 30,

    // per-app rules
    val whitelistMode: Boolean = false,
    val appRules: Map<String, AppRule> = emptyMap()
)

fun IslandSettings.isKindEnabled(k: ActivityKind): Boolean = when (k) {
    ActivityKind.CALL -> modCalls
    ActivityKind.NAVIGATION -> modNavigation
    ActivityKind.TIMER, ActivityKind.LIVE -> modLive
    ActivityKind.CHARGING -> modCharging
    ActivityKind.BIOMETRIC -> modBiometric
    ActivityKind.BLUETOOTH -> modBluetooth
    ActivityKind.HUD -> modVolume
    ActivityKind.PRIVACY -> modPrivacy
    ActivityKind.STATUS -> modStatus
    ActivityKind.CLIPBOARD -> modClipboard
    ActivityKind.NETWORK -> modNetSpeed
    ActivityKind.NOTIFICATION -> modNotifications
    ActivityKind.MEDIA -> modMedia
    ActivityKind.ALERT -> true
}

fun IslandSettings.allowsPackage(pkg: String?): Boolean {
    if (pkg == null) return true
    val rule = appRules[pkg]
    return if (whitelistMode) rule?.enabled == true else rule?.enabled != false
}

fun IslandSettings.accentOverride(pkg: String?): Int = if (pkg == null) 0 else (appRules[pkg]?.accent ?: 0)

// ---------- physics ----------

fun IslandSettings.dampingRatio(): Float =
    if (preset == AnimPreset.CUSTOM) (customDamping - customOvershoot * 0.3f).coerceIn(0.25f, 1.5f) else preset.damping

fun IslandSettings.stiffness(): Float =
    if (preset == AnimPreset.CUSTOM) (customStiffness * customSpeed).coerceIn(80f, 4000f) else preset.stiffness

fun IslandSettings.morphSpec(): SpringSpec<Float> =
    spring(dampingRatio = dampingRatio(), stiffness = stiffness())

// ---------- performance ----------

data class PerfProfile(
    val shaders: Boolean,
    val motionBlur: Boolean,
    val particles: Boolean,
    val fps30: Boolean,
    val low: Boolean
)

object DeviceTier {
    @Volatile private var cached: Boolean? = null
    fun isLowEnd(ctx: Context): Boolean {
        cached?.let { return it }
        val am = ctx.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val mi = ActivityManager.MemoryInfo()
        am.getMemoryInfo(mi)
        val low = am.isLowRamDevice || mi.totalMem < 4L * 1024 * 1024 * 1024
        cached = low
        return low
    }
}

fun IslandSettings.perfProfile(ctx: Context): PerfProfile {
    val low = when (perfMode) {
        PerfMode.ON -> true
        PerfMode.OFF -> false
        PerfMode.AUTO -> DeviceTier.isLowEnd(ctx)
    }
    val shaderSupported = Build.VERSION.SDK_INT >= 33
    return PerfProfile(
        shaders = shaderSupported && !(low && perfNoShader),
        motionBlur = motionBlur && !(low && perfNoMotionBlur),
        particles = !(low && perfNoParticles),
        fps30 = low && perfFps30,
        low = low
    )
}

// ---------- JSON (backup / restore + DataStore payload) ----------

private fun JSONObject.f(key: String, def: Float): Float = optDouble(key, def.toDouble()).toFloat()

private inline fun <reified E : Enum<E>> enumOf(name: String?, def: E): E =
    enumValues<E>().firstOrNull { it.name == name } ?: def

fun IslandSettings.toJson(): JSONObject {
    val o = JSONObject()
    o.put("masterEnabled", masterEnabled)
    o.put("onboardingDone", onboardingDone)
    o.put("compactWidthDp", compactWidthDp.toDouble())
    o.put("compactHeightDp", compactHeightDp.toDouble())
    o.put("offsetXDp", offsetXDp.toDouble())
    o.put("offsetYDp", offsetYDp.toDouble())
    o.put("expandedRadiusDp", expandedRadiusDp.toDouble())
    o.put("splitMode", splitMode)
    o.put("showWhenIdle", showWhenIdle)
    o.put("style", style.name)
    o.put("refraction", refraction.toDouble())
    o.put("distortion", distortion.toDouble())
    o.put("chromatic", chromatic.toDouble())
    o.put("specular", specular.toDouble())
    o.put("blurRadiusDp", blurRadiusDp.toDouble())
    o.put("tintOpacity", tintOpacity.toDouble())
    o.put("realBlur", realBlur)
    o.put("touchGlow", touchGlow)
    o.put("touchRipple", touchRipple)
    o.put("touchTilt", touchTilt)
    o.put("tiltStrength", tiltStrength.toDouble())
    o.put("particle", particle.name)
    o.put("particleDensity", particleDensity.toDouble())
    o.put("particleSpeed", particleSpeed.toDouble())
    o.put("particleColor", particleColor)
    o.put("preset", preset.name)
    o.put("customDamping", customDamping.toDouble())
    o.put("customStiffness", customStiffness.toDouble())
    o.put("customOvershoot", customOvershoot.toDouble())
    o.put("customSpeed", customSpeed.toDouble())
    o.put("motionBlur", motionBlur)
    o.put("motionBlurIntensity", motionBlurIntensity.toDouble())
    o.put("perfMode", perfMode.name)
    o.put("perfNoShader", perfNoShader)
    o.put("perfNoMotionBlur", perfNoMotionBlur)
    o.put("perfNoParticles", perfNoParticles)
    o.put("perfFps30", perfFps30)
    o.put("modNotifications", modNotifications)
    o.put("modMedia", modMedia)
    o.put("modLyrics", modLyrics)
    o.put("modCalls", modCalls)
    o.put("modNavigation", modNavigation)
    o.put("modLive", modLive)
    o.put("modCharging", modCharging)
    o.put("modBiometric", modBiometric)
    o.put("modBluetooth", modBluetooth)
    o.put("modVolume", modVolume)
    o.put("modPrivacy", modPrivacy)
    o.put("modStatus", modStatus)
    o.put("modClipboard", modClipboard)
    o.put("modNetSpeed", modNetSpeed)
    o.put("modLowBattery", modLowBattery)
    o.put("modLandscape", modLandscape)
    o.put("autoHideFullscreen", autoHideFullscreen)
    o.put("shizukuStatusBar", shizukuStatusBar)
    o.put("statusHideClock", statusHideClock)
    o.put("statusHideIcons", statusHideIcons)
    o.put("biometricMode", biometricMode.name)
    o.put("tapAction", tapAction.name)
    o.put("haptics", haptics)
    o.put("notifLingerSec", notifLingerSec)
    o.put("mediaPeek", mediaPeek)
    o.put("pauseLingerSec", pauseLingerSec)
    o.put("whitelistMode", whitelistMode)
    val rules = JSONObject()
    for ((pkg, r) in appRules) {
        val ro = JSONObject()
        ro.put("e", r.enabled)
        ro.put("a", r.accent)
        rules.put(pkg, ro)
    }
    o.put("appRules", rules)
    return o
}

fun settingsFromJson(o: JSONObject): IslandSettings {
    val d = IslandSettings()
    val rules = HashMap<String, AppRule>()
    val ro = o.optJSONObject("appRules")
    if (ro != null) {
        val keys = ro.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            val r = ro.optJSONObject(k) ?: continue
            rules[k] = AppRule(r.optBoolean("e", true), r.optInt("a", 0))
        }
    }
    return IslandSettings(
        masterEnabled = o.optBoolean("masterEnabled", d.masterEnabled),
        onboardingDone = o.optBoolean("onboardingDone", d.onboardingDone),
        compactWidthDp = o.f("compactWidthDp", d.compactWidthDp),
        compactHeightDp = o.f("compactHeightDp", d.compactHeightDp),
        offsetXDp = o.f("offsetXDp", d.offsetXDp),
        offsetYDp = o.f("offsetYDp", d.offsetYDp),
        expandedRadiusDp = o.f("expandedRadiusDp", d.expandedRadiusDp),
        splitMode = o.optBoolean("splitMode", d.splitMode),
        showWhenIdle = o.optBoolean("showWhenIdle", d.showWhenIdle),
        style = enumOf(o.optString("style"), d.style),
        refraction = o.f("refraction", d.refraction),
        distortion = o.f("distortion", d.distortion),
        chromatic = o.f("chromatic", d.chromatic),
        specular = o.f("specular", d.specular),
        blurRadiusDp = o.f("blurRadiusDp", d.blurRadiusDp),
        tintOpacity = o.f("tintOpacity", d.tintOpacity),
        realBlur = o.optBoolean("realBlur", d.realBlur),
        touchGlow = o.optBoolean("touchGlow", d.touchGlow),
        touchRipple = o.optBoolean("touchRipple", d.touchRipple),
        touchTilt = o.optBoolean("touchTilt", d.touchTilt),
        tiltStrength = o.f("tiltStrength", d.tiltStrength),
        particle = enumOf(o.optString("particle"), d.particle),
        particleDensity = o.f("particleDensity", d.particleDensity),
        particleSpeed = o.f("particleSpeed", d.particleSpeed),
        particleColor = o.optInt("particleColor", d.particleColor),
        preset = enumOf(o.optString("preset"), d.preset),
        customDamping = o.f("customDamping", d.customDamping),
        customStiffness = o.f("customStiffness", d.customStiffness),
        customOvershoot = o.f("customOvershoot", d.customOvershoot),
        customSpeed = o.f("customSpeed", d.customSpeed),
        motionBlur = o.optBoolean("motionBlur", d.motionBlur),
        motionBlurIntensity = o.f("motionBlurIntensity", d.motionBlurIntensity),
        perfMode = enumOf(o.optString("perfMode"), d.perfMode),
        perfNoShader = o.optBoolean("perfNoShader", d.perfNoShader),
        perfNoMotionBlur = o.optBoolean("perfNoMotionBlur", d.perfNoMotionBlur),
        perfNoParticles = o.optBoolean("perfNoParticles", d.perfNoParticles),
        perfFps30 = o.optBoolean("perfFps30", d.perfFps30),
        modNotifications = o.optBoolean("modNotifications", d.modNotifications),
        modMedia = o.optBoolean("modMedia", d.modMedia),
        modLyrics = o.optBoolean("modLyrics", d.modLyrics),
        modCalls = o.optBoolean("modCalls", d.modCalls),
        modNavigation = o.optBoolean("modNavigation", d.modNavigation),
        modLive = o.optBoolean("modLive", d.modLive),
        modCharging = o.optBoolean("modCharging", d.modCharging),
        modBiometric = o.optBoolean("modBiometric", d.modBiometric),
        modBluetooth = o.optBoolean("modBluetooth", d.modBluetooth),
        modVolume = o.optBoolean("modVolume", d.modVolume),
        modPrivacy = o.optBoolean("modPrivacy", d.modPrivacy),
        modStatus = o.optBoolean("modStatus", d.modStatus),
        modClipboard = o.optBoolean("modClipboard", d.modClipboard),
        modNetSpeed = o.optBoolean("modNetSpeed", d.modNetSpeed),
        modLowBattery = o.optBoolean("modLowBattery", d.modLowBattery),
        modLandscape = o.optBoolean("modLandscape", d.modLandscape),
        autoHideFullscreen = o.optBoolean("autoHideFullscreen", d.autoHideFullscreen),
        shizukuStatusBar = o.optBoolean("shizukuStatusBar", d.shizukuStatusBar),
        statusHideClock = o.optBoolean("statusHideClock", d.statusHideClock),
        statusHideIcons = o.optBoolean("statusHideIcons", d.statusHideIcons),
        biometricMode = enumOf(o.optString("biometricMode"), d.biometricMode),
        tapAction = enumOf(o.optString("tapAction"), d.tapAction),
        haptics = o.optBoolean("haptics", d.haptics),
        notifLingerSec = o.optInt("notifLingerSec", d.notifLingerSec),
        mediaPeek = o.optBoolean("mediaPeek", d.mediaPeek),
        pauseLingerSec = o.optInt("pauseLingerSec", d.pauseLingerSec),
        whitelistMode = o.optBoolean("whitelistMode", d.whitelistMode),
        appRules = rules
    )
}
