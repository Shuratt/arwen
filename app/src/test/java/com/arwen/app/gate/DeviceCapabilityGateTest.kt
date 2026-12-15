package com.arwen.app.gate

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class DeviceCapabilityGateTest {

    private fun validSnapshot() = DeviceHardwareSnapshot(
        supportedAbis = listOf("arm64-v8a", "armeabi-v7a"),
        sdkInt = 34,
        totalRamBytes = 6_000_000_000L,
        cpuCores = 8,
        availableStorageBytes = 1024L * 1024L * 1024L,
    )

    @Test
    fun `compatible device passes all capability checks`() {
        val report = DeviceCapabilityGate.evaluateSnapshot(validSnapshot())
        assertThat(report.isCompatible).isTrue()
        assertThat(report.checks).hasSize(5)
        assertThat(report.checks.all { it.passed }).isTrue()
    }

    @Test
    fun `boundary thresholds pass exactly`() {
        val boundary = DeviceHardwareSnapshot(
            supportedAbis = listOf("arm64-v8a"),
            sdkInt = DeviceCapabilityGate.MIN_SDK_INT,
            totalRamBytes = DeviceCapabilityGate.MIN_RAM_BYTES,
            cpuCores = DeviceCapabilityGate.MIN_CPU_CORES,
            availableStorageBytes = DeviceCapabilityGate.MIN_STORAGE_BYTES,
        )
        val report = DeviceCapabilityGate.evaluateSnapshot(boundary)
        assertThat(report.isCompatible).isTrue()
    }

    @Test
    fun `missing arm64 abi blocks device`() {
        val report = DeviceCapabilityGate.evaluateSnapshot(
            validSnapshot().copy(supportedAbis = listOf("armeabi-v7a", "x86")),
        )
        assertThat(report.isCompatible).isFalse()
        assertThat(report.checks.first { it.id == "abi" }.passed).isFalse()
    }

    @Test
    fun `android version below API 29 blocks device`() {
        val report = DeviceCapabilityGate.evaluateSnapshot(
            validSnapshot().copy(sdkInt = 28),
        )
        assertThat(report.isCompatible).isFalse()
        assertThat(report.checks.first { it.id == "os" }.passed).isFalse()
    }

    @Test
    fun `ram below 5_5 GB blocks device`() {
        val report = DeviceCapabilityGate.evaluateSnapshot(
            validSnapshot().copy(totalRamBytes = 4_000_000_000L),
        )
        assertThat(report.isCompatible).isFalse()
        assertThat(report.checks.first { it.id == "ram" }.passed).isFalse()
    }

    @Test
    fun `cpu cores below 6 blocks device`() {
        val report = DeviceCapabilityGate.evaluateSnapshot(
            validSnapshot().copy(cpuCores = 4),
        )
        assertThat(report.isCompatible).isFalse()
        assertThat(report.checks.first { it.id == "cpu" }.passed).isFalse()
    }

    @Test
    fun `storage below 500 MB blocks device`() {
        val report = DeviceCapabilityGate.evaluateSnapshot(
            validSnapshot().copy(availableStorageBytes = 499L * 1024L * 1024L),
        )
        assertThat(report.isCompatible).isFalse()
        assertThat(report.checks.first { it.id == "storage" }.passed).isFalse()
    }
}
