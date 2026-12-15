package com.arwen.app.gate

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import android.os.StatFs
import java.util.Locale

data class DeviceHardwareSnapshot(
    val supportedAbis: List<String>,
    val sdkInt: Int,
    val totalRamBytes: Long,
    val cpuCores: Int,
    val availableStorageBytes: Long,
)

data class CapabilityCheck(
    val id: String,
    val title: String,
    val requiredText: String,
    val detectedText: String,
    val passed: Boolean,
)

data class DeviceCapabilityReport(
    val isCompatible: Boolean,
    val checks: List<CapabilityCheck>,
)

/**
 * Hardware Gatekeeper rigoroso all'avvio:
 * Arwen offre esclusivamente sintesi neurale Kokoro ad alta qualità senza profili degradati.
 * Se uno qualsiasi dei requisiti minimi non è soddisfatto, l'app blocca l'accesso.
 */
object DeviceCapabilityGate {

    const val REQUIRED_ABI = "arm64-v8a"
    const val MIN_SDK_INT = 29 // Android 10
    const val MIN_RAM_BYTES = 5_500_000_000L // ~6 GB nominali al netto della memoria riservata dal kernel
    const val MIN_CPU_CORES = 6
    const val MIN_STORAGE_BYTES = 500L * 1024L * 1024L // 500 MB liberi

    fun evaluate(context: Context): DeviceCapabilityReport {
        val activityManager = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val memoryInfo = ActivityManager.MemoryInfo()
        activityManager.getMemoryInfo(memoryInfo)

        val statFs = StatFs(context.filesDir.absolutePath)

        val snapshot = DeviceHardwareSnapshot(
            supportedAbis = Build.SUPPORTED_ABIS.toList(),
            sdkInt = Build.VERSION.SDK_INT,
            totalRamBytes = memoryInfo.totalMem,
            cpuCores = Runtime.getRuntime().availableProcessors(),
            availableStorageBytes = statFs.availableBytes,
        )
        return evaluateSnapshot(snapshot)
    }

    fun evaluateSnapshot(snapshot: DeviceHardwareSnapshot): DeviceCapabilityReport {
        val abiPassed = snapshot.supportedAbis.any { it.equals(REQUIRED_ABI, ignoreCase = true) }
        val osPassed = snapshot.sdkInt >= MIN_SDK_INT
        val ramPassed = snapshot.totalRamBytes >= MIN_RAM_BYTES
        val cpuPassed = snapshot.cpuCores >= MIN_CPU_CORES
        val storagePassed = snapshot.availableStorageBytes >= MIN_STORAGE_BYTES

        val checks = listOf(
            CapabilityCheck(
                id = "abi",
                title = "Architettura CPU",
                requiredText = REQUIRED_ABI,
                detectedText = snapshot.supportedAbis.joinToString(", ").ifBlank { "Sconosciuta" },
                passed = abiPassed,
            ),
            CapabilityCheck(
                id = "os",
                title = "Sistema Operativo",
                requiredText = "Android 10 (API 29)+",
                detectedText = "API ${snapshot.sdkInt}",
                passed = osPassed,
            ),
            CapabilityCheck(
                id = "ram",
                title = "Memoria RAM fisica",
                requiredText = ">= 6,0 GB (5,5 GB utili)",
                detectedText = formatGigabytes(snapshot.totalRamBytes),
                passed = ramPassed,
            ),
            CapabilityCheck(
                id = "cpu",
                title = "Core Processore",
                requiredText = ">= $MIN_CPU_CORES core",
                detectedText = "${snapshot.cpuCores} core",
                passed = cpuPassed,
            ),
            CapabilityCheck(
                id = "storage",
                title = "Spazio interno libero",
                requiredText = ">= 500 MB",
                detectedText = formatMegabytes(snapshot.availableStorageBytes),
                passed = storagePassed,
            ),
        )

        return DeviceCapabilityReport(
            isCompatible = checks.all { it.passed },
            checks = checks,
        )
    }

    private fun formatGigabytes(bytes: Long): String {
        val gb = bytes.toDouble() / 1_000_000_000.0
        return String.format(Locale.ITALIAN, "%.2f GB", gb)
    }

    private fun formatMegabytes(bytes: Long): String {
        val mb = bytes.toDouble() / (1024.0 * 1024.0)
        return String.format(Locale.ITALIAN, "%.0f MB", mb)
    }
}
