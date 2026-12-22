package app.offllm

import android.app.ActivityManager
import android.app.Application
import android.content.Context
import android.content.pm.PackageManager
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import android.os.StatFs
import java.io.File
import java.util.Locale

object AndroidProbe {
    private const val MB = 1024L * 1024L

    fun ram(app: Application): RamSnapshot {
        val info = ActivityManager.MemoryInfo()
        val manager = app.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        if (manager != null) manager.getMemoryInfo(info)
        return RamSnapshot((info.totalMem / MB).toInt(), (info.availMem / MB).toInt(), info.lowMemory)
    }

    private fun storage(path: File): Pair<Int, Int>? = runCatching {
        if (!path.exists()) return null
        val stat = StatFs(path.absolutePath)
        (stat.totalBytes / MB).toInt() to (stat.availableBytes / MB).toInt()
    }.getOrNull()

    fun probe(app: Application): DeviceProfile {
        val memory = ram(app)
        val disk = storage(app.filesDir) ?: (0 to 0)
        val abis = runCatching { Build.SUPPORTED_ABIS?.filter { it.isNotBlank() }.orEmpty().toList() }.getOrDefault(emptyList())
        // Native libraries may load directly from the APK. A successful JNI probe,
        // rather than an extracted-file existence check, proves availability.
        val cpu = cpuLabel()
        val packaged = when (cpu.substringBefore(',')) {
            "aarch64" -> listOf(Engines.ANDROID_ARM64_BASE)
            "x86_64" -> listOf(Engines.ANDROID_X86_64)
            else -> emptyList()
        }
        val features = featuresFrom(cpu) + procCpuFeatures()
        val power = power(app)
        return DeviceProfile(
            platform = "android",
            abis = abis,
            cores = Runtime.getRuntime().availableProcessors(),
            cpuFeatures = features,
            cpuLabel = cpu,
            totalRamMb = memory.totalMb,
            availRamMb = memory.availMb,
            lowMemory = memory.lowMemory,
            totalStorageMb = disk.first,
            freeStorageMb = disk.second,
            gpuApi = gpuApi(app),
            thermalStatus = power.first,
            batteryPercent = power.second,
            charging = power.third,
            deviceLabel = deviceLabel(),
            osLabel = "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
            packagedEngines = packaged,
        )
    }

    private fun power(app: Application): Triple<String, Int, Boolean> {
        val thermal = runCatching {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return@runCatching "unknown"
            val pm = app.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return@runCatching "unknown"
            when (pm.currentThermalStatus) {
                PowerManager.THERMAL_STATUS_NONE -> "nominal"
                PowerManager.THERMAL_STATUS_LIGHT -> "light"
                PowerManager.THERMAL_STATUS_MODERATE -> "moderate"
                PowerManager.THERMAL_STATUS_SEVERE -> "severe"
                PowerManager.THERMAL_STATUS_CRITICAL -> "critical"
                PowerManager.THERMAL_STATUS_EMERGENCY -> "emergency"
                PowerManager.THERMAL_STATUS_SHUTDOWN -> "shutdown"
                else -> "unknown"
            }
        }.getOrDefault("unknown")
        val battery = runCatching {
            val bm = app.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
            val pct = bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: -1
            val charging = bm?.isCharging ?: false
            pct to charging
        }.getOrDefault(-1 to false)
        return Triple(thermal, battery.first, battery.second)
    }

    private fun cpuLabel(): String = try {
        NativeEngine.cpuInfo()
    } catch (t: Throwable) {
        ""
    }

    private fun featuresFrom(label: String): Set<String> =
        label.split(',').map { it.trim().lowercase(Locale.US) }
            .filter { it.isNotEmpty() && it != "aarch64" && it != "arm" && it != "x86_64" && it != "x86" && it != "unknown" }
            .toSet()

    private fun procCpuFeatures(): Set<String> = runCatching {
        val file = File("/proc/cpuinfo")
        if (!file.canRead()) return emptySet()
        val line = file.useLines { lines ->
            lines.firstOrNull { it.startsWith("Features", true) || it.startsWith("flags", true) }
        } ?: return emptySet()
        line.substringAfter(':').trim().split(Regex("\\s+"))
            .map { it.lowercase(Locale.US) }.filter { it.isNotBlank() }.toSet()
    }.getOrDefault(emptySet())

    private fun gpuApi(app: Application): String? = runCatching {
        val pm = app.packageManager
        val vulkan = pm.hasSystemFeature(PackageManager.FEATURE_VULKAN_HARDWARE_LEVEL)
        val manager = app.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val gles = manager?.deviceConfigurationInfo?.glEsVersion?.takeIf { it.isNotBlank() }?.let { "GLES $it" }
        listOfNotNull(gles, if (vulkan) "Vulkan" else null).joinToString(" / ").ifBlank { null }
    }.getOrNull()

    private fun deviceLabel(): String {
        val maker = Build.MANUFACTURER.orEmpty().trim().replaceFirstChar { it.titlecase(Locale.US) }
        val model = Build.MODEL.orEmpty().trim()
        return listOf(maker, model).filter { it.isNotBlank() }.distinct().joinToString(" ").ifBlank { "Android device" }
    }
}
