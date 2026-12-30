package com.nexusoffline.app

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.os.IBinder
import androidx.core.content.ContextCompat
import org.json.JSONObject
import org.vosk.Model
import org.vosk.Recognizer
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.Locale
import java.util.zip.ZipInputStream

/** Constrained acoustic recognizer only; one conversational intelligence remains. */
object WakePhrase {
    private val phrases = setOf("hey nexus", "okay nexus", "ok nexus")
    const val GRAMMAR = "[\"hey nexus\",\"okay nexus\",\"hey next\",\"okay next\",\"hey next us\",\"okay next us\",\"hey necks\",\"okay necks\",\"hey\",\"okay\",\"nexus\",\"[unk]\"]"
    fun matches(text: String, confidence: Double): Boolean =
        confidence >= 0.65 && confidence <= 1.0 &&
            text.trim().lowercase(Locale.ROOT).replace(Regex("\\s+"), " ") in phrases
}

/** Foreground microphone, explicit opt-in, no audio record or upload. */
@android.annotation.SuppressLint("MissingPermission") // checked before foreground start, microphone and notification
class WakeWordService : Service() {
    private var worker: Thread? = null
    @Volatile private var cancelled = false
    @Volatile private var recorder: AudioRecord? = null
    @Volatile private var connection: HttpURLConnection? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            prefs(this).edit().putBoolean(KEY_ENABLED, false).remove(KEY_PENDING).commit()
            manager(this).cancel(ACTIVATION_ID)
            stopSelf()
            return START_NOT_STICKY
        }
        if (!isEnabled(this) || !permissions(this)) {
            active = false
            stateChanged(this)
            stopSelf()
            return START_NOT_STICKY
        }
        if (worker != null) return START_NOT_STICKY
        makeChannels(this)
        active = true
        listening = false
        lastIssue = null
        try {
            val notification = ongoing(this, "Preparando escucha privada…")
            if (Build.VERSION.SDK_INT >= 29) {
                startForeground(SERVICE_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
            } else startForeground(SERVICE_ID, notification)
        } catch (_: Exception) {
            active = false
            lastIssue = "No se pudo iniciar la escucha. Abre Nexus y comprueba los permisos."
            stateChanged(this)
            stopSelf()
            return START_NOT_STICKY
        }
        stateChanged(this)
        cancelled = false
        worker = Thread({ runDetector() }, "nexus-wake")
        worker!!.start()
        return START_NOT_STICKY
    }

    private fun runDetector() {
        var activated = false
        try {
            val folder = prepareModel()
            if (cancelled) return
            Model(folder.absolutePath).use { model ->
                Recognizer(model, SAMPLE_RATE.toFloat(), WakePhrase.GRAMMAR).use { recognizer ->
                    recognizer.setWords(true)
                    val min = AudioRecord.getMinBufferSize(SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
                    require(min > 0) { "El micrófono no está disponible." }
                    @android.annotation.SuppressLint("MissingPermission")
                    val audio = AudioRecord(
                        MediaRecorder.AudioSource.VOICE_RECOGNITION,
                        SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT,
                        maxOf(min * 2, 6400)
                    )
                    recorder = audio
                    try {
                        require(audio.state == AudioRecord.STATE_INITIALIZED) { "No se pudo abrir el micrófono." }
                        if (cancelled) return
                        audio.startRecording()
                        listening = true
                        manager(this).notify(SERVICE_ID, ongoing(this, "Di «Hey Nexus» u «OK Nexus»"))
                        stateChanged(this)
                        val data = ShortArray(1600)
                        while (!cancelled) {
                            val count = audio.read(data, 0, data.size, AudioRecord.READ_BLOCKING)
                            if (count < 0) {
                                if (!cancelled) error("El micrófono no está disponible.")
                                break
                            }
                            if (count > 0 && recognizer.acceptWaveForm(data, count) &&
                                acceptsResult(recognizer.result)) {
                                activated = true
                                break
                            }
                        }
                        data.fill(0)
                    } finally {
                        if (!cancelled) listening = false
                        runCatching { audio.stop() }
                        runCatching { audio.release() }
                        recorder = null
                    }
                }
            }
        } catch (e: Throwable) {
            if (!cancelled) {
                lastIssue = when (e) {
                    is SecurityException -> "Permiso de micrófono no disponible."
                    else -> "No se pudo preparar la escucha. Comprueba el Wi-Fi, el almacenamiento y el micrófono."
                }
                showStatusNotice(this, "Escucha pausada", lastIssue!!)
            }
        } finally {
            if (!cancelled) listening = false
            if (activated && !cancelled && isEnabled(this)) {
                // AudioRecord has been released; local dictation can capture separately.
                prefs(this).edit().putLong(KEY_PENDING, System.currentTimeMillis()).commit()
                showStatusNotice(this, "¡Hola! Soy Nexus", "Toca para comenzar a hablar.")
                sendBroadcast(Intent(ACTION_ACTIVATED).setPackage(packageName))
            }
            // If onDestroy already ran, a new service may be active. Do not
            // stop or remove its notification from this old cancelled worker.
            if (!cancelled) {
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
        }
    }

    private fun acceptsResult(raw: String): Boolean = runCatching {
        val json = JSONObject(raw)
        val words = json.optJSONArray("result") ?: return false
        if (words.length() < 2 || words.length() > 3) return false
        val confidence = (0 until words.length()).minOf { words.getJSONObject(it).optDouble("conf", 0.0) }
        WakePhrase.matches(json.optString("text"), confidence)
    }.getOrDefault(false)

    private fun prepareModel(): File {
        val base = File(filesDir, "wakevoice")
        val destination = File(base, MODEL_NAME)
        if (ready(destination)) return destination
        require(unmetered(this)) { "Conéctate a Wi-Fi para descargar la voz de activación." }
        base.mkdirs()
        require(base.usableSpace >= 160_000_000L) { "No hay espacio suficiente." }
        val token = System.nanoTime().toString()
        val download = File(base, "wakevoice-" + token + ".zip.part")
        val staging = File(base, "prepare-" + token)
        staging.mkdirs()
        val sha = MessageDigest.getInstance("SHA-256")
        try {
            val conn = (URL(MODEL_URL).openConnection() as HttpURLConnection).apply {
                connectTimeout = 30_000
                readTimeout = 30_000
                instanceFollowRedirects = false
                setRequestProperty("Accept-Encoding", "identity")
            }
            connection = conn
            try {
                require(conn.responseCode == HttpURLConnection.HTTP_OK) { "No se pudo descargar la voz." }
                conn.inputStream.use { input ->
                    download.outputStream().buffered().use { out ->
                        val buffer = ByteArray(64 * 1024)
                        var countTotal = 0L
                        var previousPercent = -1
                        while (true) {
                            check(!cancelled) { "Cancelado." }
                            require(unmetered(this)) { "Se necesita Wi-Fi." }
                            val count = input.read(buffer)
                            if (count < 0) break
                            countTotal += count
                            require(countTotal <= MODEL_SIZE) { "Tamaño de voz incorrecto." }
                            out.write(buffer, 0, count)
                            sha.update(buffer, 0, count)
                            val percent = (100 * countTotal / MODEL_SIZE).toInt()
                            if (percent / 5 != previousPercent / 5) {
                                previousPercent = percent
                                manager(this).notify(SERVICE_ID, ongoing(this, "Preparando escucha: " + percent + "%"))
                            }
                        }
                        require(countTotal == MODEL_SIZE) { "Descarga incompleta." }
                    }
                }
            } finally {
                conn.disconnect()
                connection = null
            }
            val actualSha = sha.digest().joinToString("") { "%02x".format(it.toInt() and 0xff) }
            require(actualSha == MODEL_SHA) { "No coincidió la verificación de voz." }
            var unpacked = 0L
            var entries = 0
            ZipInputStream(download.inputStream().buffered()).use { zip ->
                while (true) {
                    check(!cancelled) { "Cancelado." }
                    val entry = zip.nextEntry ?: break
                    entries++
                    require(entries <= 128) { "Paquete inválido." }
                    val file = File(staging, entry.name)
                    require(file.canonicalPath.startsWith(staging.canonicalPath + File.separator)) { "Ruta de voz inválida." }
                    if (entry.isDirectory) file.mkdirs()
                    else {
                        file.parentFile?.mkdirs()
                        file.outputStream().buffered().use { out ->
                            val buffer = ByteArray(64 * 1024)
                            while (true) {
                                check(!cancelled) { "Cancelado." }
                                val count = zip.read(buffer)
                                if (count < 0) break
                                unpacked += count
                                require(unpacked <= 100_000_000L) { "Paquete mayor del esperado." }
                                out.write(buffer, 0, count)
                            }
                        }
                    }
                    zip.closeEntry()
                }
            }
            val extracted = File(staging, MODEL_NAME)
            require(shapeMatches(extracted)) { "Paquete de voz incompleto." }
            File(extracted, ".verified-sha").writeText(MODEL_SHA)
            if (!ready(destination)) {
                destination.deleteRecursively()
                check(extracted.renameTo(destination)) { "No se pudo guardar la voz." }
            }
            return destination
        } finally {
            download.delete()
            staging.deleteRecursively()
        }
    }

    override fun onDestroy() {
        cancelled = true
        listening = false
        active = false
        runCatching { connection?.disconnect() }
        runCatching { recorder?.stop() }
        worker?.interrupt()
        worker = null
        stopForeground(STOP_FOREGROUND_REMOVE)
        stateChanged(this)
        super.onDestroy()
    }

    companion object {
        const val ACTION_ACTIVATED = "com.nexusoffline.app.WAKE_ACTIVATED"
        const val ACTION_STATE_CHANGED = "com.nexusoffline.app.WAKE_STATE_CHANGED"
        const val EXTRA_WAKE_TEXT = "wake_text"
        private const val ACTION_STOP = "com.nexusoffline.app.WAKE_STOP"
        private const val CHANNEL = "nexus_wake_standby"
        private const val ALERT_CHANNEL = "nexus_wake_alerts"
        private const val SERVICE_ID = 40231
        private const val ACTIVATION_ID = 40232
        private const val KEY_ENABLED = "enabled"
        private const val KEY_PENDING = "pending_at"
        private const val SAMPLE_RATE = 16000
        private const val MODEL_NAME = "vosk-model-small-en-us-0.15"
        private const val MODEL_URL = "https://alphacephei.com/vosk/models/vosk-model-small-en-us-0.15.zip"
        private const val MODEL_SIZE = 41205931L
        private const val MODEL_SHA = "30f26242c4eb449f948e42cb302dd7a686cb29a3423a8367f99ff41780942498"
        @Volatile private var active = false
        @Volatile private var listening = false
        @Volatile private var lastIssue: String? = null

        private fun prefs(context: Context) = context.getSharedPreferences("nexus_voice_activation", Context.MODE_PRIVATE)
        fun isEnabled(context: Context) = prefs(context).getBoolean(KEY_ENABLED, false)
        fun isActive() = active
        fun isListening() = listening
        fun lastIssue(context: Context): String? = lastIssue
        fun modelReady(context: Context) = ready(File(File(context.filesDir, "wakevoice"), MODEL_NAME))
        fun hasPendingActivation(context: Context): Boolean {
            val age = System.currentTimeMillis() - prefs(context).getLong(KEY_PENDING, 0L)
            return age in 0L..120_000L
        }

        /** A pending activation may be consumed once, only while fresh. */
        @Synchronized fun consumeActivation(context: Context): Boolean {
            val pending = hasPendingActivation(context)
            prefs(context).edit().remove(KEY_PENDING).commit()
            manager(context).cancel(ACTIVATION_ID)
            return pending
        }

        /** Invoke only after explicit opt-in and when an activity is visible. */
        @Synchronized fun start(context: Context): Boolean {
            if (!permissions(context)) {
                lastIssue = "Activa el micrófono y las notificaciones para usar «Hey Nexus»."
                return false
            }
            if (!modelReady(context) && !unmetered(context)) {
                lastIssue = "Conéctate a Wi-Fi para preparar el reconocimiento de voz (41 MB)."
                return false
            }
            prefs(context).edit().putBoolean(KEY_ENABLED, true).commit()
            if (active) return true
            lastIssue = null
            return try {
                active = true
                ContextCompat.startForegroundService(context, Intent(context, WakeWordService::class.java))
                true
            } catch (_: Exception) {
                active = false
                lastIssue = "Abre Nexus para activar la escucha."
                stateChanged(context)
                false
            }
        }

        /** Release microphone while dictating/speaking without revoking consent. */
        fun pauseForConversation(context: Context) {
            context.stopService(Intent(context, WakeWordService::class.java))
        }

        /** Explicit opt-out; microphone and notification are shut down. */
        fun stop(context: Context) {
            prefs(context).edit().putBoolean(KEY_ENABLED, false).remove(KEY_PENDING).commit()
            manager(context).cancel(ACTIVATION_ID)
            context.stopService(Intent(context, WakeWordService::class.java))
            stateChanged(context)
        }

        private fun permissions(context: Context): Boolean =
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED &&
                (Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) &&
                manager(context).areNotificationsEnabled()

        private fun stateChanged(context: Context) {
            context.sendBroadcast(Intent(ACTION_STATE_CHANGED).setPackage(context.packageName))
        }

        private fun shapeMatches(folder: File) = File(folder, "am/final.mdl").isFile &&
            File(folder, "graph/HCLr.fst").isFile && File(folder, "graph/Gr.fst").isFile &&
            File(folder, "conf/model.conf").isFile
        private fun ready(folder: File) = shapeMatches(folder) &&
            runCatching { File(folder, ".verified-sha").readText() == MODEL_SHA }.getOrDefault(false)

        private fun unmetered(context: Context): Boolean {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
            return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) &&
                caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
        }
        private fun manager(context: Context) = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        private fun makeChannels(context: Context) {
            manager(context).createNotificationChannel(NotificationChannel(CHANNEL, "Activación por voz", NotificationManager.IMPORTANCE_LOW).apply {
                description = "Indica cuándo Nexus escucha la frase de activación."
            })
            manager(context).createNotificationChannel(NotificationChannel(ALERT_CHANNEL, "Nexus te escucha", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "Aviso cuando Nexus detecta la frase de activación."
            })
        }
        private fun openIntent(context: Context) = PendingIntent.getActivity(
            context, 40233,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                .putExtra(EXTRA_WAKE_TEXT, "Nexus"),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        private fun ongoing(context: Context, text: String): Notification =
            Notification.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_mic).setContentTitle("Nexus · Escucha privada")
                .setContentText(text).setOngoing(true).setOnlyAlertOnce(true)
                .setContentIntent(openIntent(context))
                .addAction(Notification.Action.Builder(null, "Desactivar", PendingIntent.getService(
                    context, 40234, Intent(context, WakeWordService::class.java).setAction(ACTION_STOP),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )).build()).build()
        private fun showStatusNotice(context: Context, title: String, message: String) {
            makeChannels(context)
            manager(context).notify(ACTIVATION_ID, Notification.Builder(context, ALERT_CHANNEL)
                .setSmallIcon(R.drawable.ic_mic).setContentTitle(title).setContentText(message)
                .setContentIntent(openIntent(context)).setAutoCancel(true).setTimeoutAfter(120_000L).build())
        }
    }
}
