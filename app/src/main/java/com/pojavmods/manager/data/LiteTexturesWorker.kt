package com.pojavmods.manager.data

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.pojavmods.manager.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Makes the light textures pack and turns it on. Runs as WorkManager work with a notification, so it
 * keeps going if the person leaves the app (it can take minutes with many mods on a slow phone).
 */
class LiteTexturesWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val path = inputData.getStringArray(KEY_PATH)?.toList() ?: return fail("Falta la instalación")
        val mc = inputData.getString(KEY_MC)
        val forge = inputData.getBoolean(KEY_FORGE, true)
        val uri = Prefs(applicationContext).treeUri ?: return fail("No hay carpeta elegida")
        runCatching { setForeground(foreground("Preparando…", 0f)) }
        return withContext(Dispatchers.IO) {
            try {
                val folder = GameFolder(applicationContext, uri)
                var last = 0L
                val r = LiteMode.buildPack(folder, path, mc, cancelled = { isStopped }) { msg, frac ->
                    val now = System.currentTimeMillis()
                    if (now - last > 400) {
                        last = now
                        setProgressAsync(workDataOf(KEY_MSG to msg, KEY_FRAC to frac))
                        runCatching { setForegroundAsync(foreground(msg, frac)) }
                    }
                }
                LiteMode.texturesSwitch(folder, path, true, forge, r.fingerprint)
                val mb = { b: Long -> "%.1f MB".format(b / 1_048_576.0) }
                val msg = buildString {
                    append("Texturas livianas listas: ${r.stats.textures} texturas (${mb(r.stats.bytesBefore)} → ${mb(r.stats.bytesAfter)})")
                    if (!r.withGame) append(". No encontré el .jar de Minecraft: solo se achicaron las de los mods")
                    if (r.failed.isNotEmpty()) append(". No pude leer: ${r.failed.joinToString()}")
                }
                Result.success(workDataOf(KEY_MSG to msg))
            } catch (e: InterruptedException) {
                fail("Se canceló: el paquete anterior quedó como estaba")
            } catch (e: Exception) {
                fail("No se pudieron hacer las texturas: ${e.message ?: e.javaClass.simpleName}")
            } catch (e: OutOfMemoryError) {
                fail("Al teléfono no le alcanzó la memoria para hacer las texturas")
            }
        }
    }

    private fun fail(msg: String) = Result.failure(workDataOf(KEY_MSG to msg))

    private fun foreground(msg: String, frac: Float): ForegroundInfo {
        val nm = applicationContext.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Modo liviano", NotificationManager.IMPORTANCE_LOW))
        val n = NotificationCompat.Builder(applicationContext, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Haciendo texturas livianas")
            .setContentText(msg)
            .setProgress(100, (frac * 100).toInt(), false)
            .setOngoing(true)
            .setSilent(true)
            .build()
        return if (Build.VERSION.SDK_INT >= 29) ForegroundInfo(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        else ForegroundInfo(NOTIF_ID, n)
    }

    companion object {
        const val WORK = "lite-textures"
        /** Tag prefix carrying the installation's key. */
        const val TAG = "inst:"
        const val KEY_PATH = "path"
        const val KEY_MC = "mc"
        const val KEY_FORGE = "forge"
        const val KEY_MSG = "msg"
        const val KEY_FRAC = "frac"
        private const val CHANNEL = "lite_mode"
        private const val NOTIF_ID = 7

        fun start(context: Context, path: List<String>, mc: String?, forge: Boolean) {
            val req = OneTimeWorkRequestBuilder<LiteTexturesWorker>()
                .setInputData(workDataOf(KEY_PATH to path.toTypedArray(), KEY_MC to mc, KEY_FORGE to forge))
                .addTag(TAG + path.joinToString("/"))
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(WORK, ExistingWorkPolicy.REPLACE, req)
        }

        fun cancel(context: Context) = WorkManager.getInstance(context).cancelUniqueWork(WORK)
    }
}
