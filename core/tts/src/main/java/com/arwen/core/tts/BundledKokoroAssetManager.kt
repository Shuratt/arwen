package com.arwen.core.tts

import android.content.Context
import android.content.res.AssetManager
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import javax.inject.Inject
import javax.inject.Singleton

data class KokoroModelPaths(
    val rootDir: File,
    val modelFile: File,
    val voicesFile: File,
    val tokensFile: File,
    val espeakDataDir: File,
)

/**
 * Estrae in modo atomico e idempotente gli asset Kokoro incorporati nell'APK
 * dentro `filesDir/kokoro/` al primo avvio su dispositivo compatibile.
 */
@Singleton
class BundledKokoroAssetManager @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val prepareMutex = Mutex()

    suspend fun ensurePrepared(): KokoroModelPaths = withContext(Dispatchers.IO) {
        prepareMutex.withLock {
            val targetDir = File(context.filesDir, KOKORO_DIR_NAME)
            val markerFile = File(targetDir, VERSION_MARKER_FILE)
            val expectedVersion = readBundledVersion(context.assets)

            if (isAlreadyPrepared(targetDir, markerFile, expectedVersion)) {
                return@withLock buildPaths(targetDir)
            }

            val stagingDir = File(context.filesDir, "${KOKORO_DIR_NAME}_staging_${System.currentTimeMillis()}")
            if (stagingDir.exists()) {
                stagingDir.deleteRecursively()
            }
            check(stagingDir.mkdirs()) {
                "Impossibile creare la directory temporanea per gli asset Kokoro: ${stagingDir.absolutePath}"
            }

            try {
                copyAssetTree(context.assets, ASSET_KOKORO_ROOT, stagingDir)
                File(stagingDir, VERSION_MARKER_FILE).writeText(expectedVersion)

                val backupDir = File(context.filesDir, "${KOKORO_DIR_NAME}_old")
                if (backupDir.exists()) {
                    backupDir.deleteRecursively()
                }
                if (targetDir.exists()) {
                    if (!targetDir.renameTo(backupDir)) {
                        targetDir.deleteRecursively()
                    }
                }
                if (!stagingDir.renameTo(targetDir)) {
                    stagingDir.copyRecursively(targetDir, overwrite = true)
                    stagingDir.deleteRecursively()
                }
                if (backupDir.exists()) {
                    backupDir.deleteRecursively()
                }
            } catch (t: Throwable) {
                stagingDir.deleteRecursively()
                throw t
            }

            val paths = buildPaths(targetDir)
            require(paths.modelFile.isFile && paths.voicesFile.isFile && paths.tokensFile.isFile && paths.espeakDataDir.isDirectory) {
                "Estrazione incompleta degli asset Kokoro in ${targetDir.absolutePath}"
            }
            paths
        }
    }

    private fun isAlreadyPrepared(
        targetDir: File,
        markerFile: File,
        expectedVersion: String,
    ): Boolean {
        if (!targetDir.isDirectory || !markerFile.isFile) return false
        val currentVersion = runCatching { markerFile.readText().trim() }.getOrNull() ?: return false
        if (currentVersion != expectedVersion) return false
        val paths = buildPaths(targetDir)
        return paths.modelFile.isFile &&
            paths.modelFile.length() > 0L &&
            paths.voicesFile.isFile &&
            paths.voicesFile.length() > 0L &&
            paths.tokensFile.isFile &&
            paths.espeakDataDir.isDirectory &&
            File(paths.espeakDataDir, "it_dict").isFile
    }

    private fun readBundledVersion(assets: AssetManager): String =
        runCatching {
            assets.open("$ASSET_KOKORO_ROOT/$VERSION_MARKER_FILE").bufferedReader().use {
                it.readText().trim()
            }
        }.getOrDefault(FALLBACK_ASSET_VERSION)

    private fun copyAssetTree(
        assets: AssetManager,
        assetPath: String,
        targetDir: File,
    ) {
        val children = assets.list(assetPath).orEmpty()
        if (children.isEmpty()) {
            // Foglia: è un file singolo
            targetDir.parentFile?.mkdirs()
            assets.open(assetPath).use { input ->
                FileOutputStream(targetDir).use { output ->
                    input.copyTo(output, bufferSize = 64 * 1024)
                }
            }
            return
        }

        if (!targetDir.exists()) {
            check(targetDir.mkdirs()) { "Impossibile creare directory: ${targetDir.absolutePath}" }
        }
        for (child in children) {
            val childAssetPath = "$assetPath/$child"
            val childTarget = File(targetDir, child)
            copyAssetTree(assets, childAssetPath, childTarget)
        }
    }

    private fun buildPaths(rootDir: File): KokoroModelPaths = KokoroModelPaths(
        rootDir = rootDir,
        modelFile = File(rootDir, "model.int8.onnx"),
        voicesFile = File(rootDir, "voices.bin"),
        tokensFile = File(rootDir, "tokens.txt"),
        espeakDataDir = File(rootDir, "espeak-ng-data"),
    )

    companion object {
        const val ASSET_KOKORO_ROOT = "kokoro"
        const val KOKORO_DIR_NAME = "kokoro"
        const val VERSION_MARKER_FILE = ".kokoro_asset_version"
        const val FALLBACK_ASSET_VERSION = "v1.0-int8-it"
    }
}
