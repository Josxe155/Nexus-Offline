package com.nexusoffline.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Build
import android.os.IBinder
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.net.HttpURLConnection
import java.net.URL
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import kotlin.coroutines.coroutineContext

data class DownloadSnapshot(
    val state: String,
    val bytes: Long,
    val total: Long,
    val message: String,
    val allowMetered: Boolean
) {
    val percent: Int get() = DownloadPolicy.percent(bytes,total)
    val active: Boolean get() = state in setOf(
        ModelDownloadService.STATE_DOWNLOADING,
        ModelDownloadService.STATE_WAITING_WIFI,
        ModelDownloadService.STATE_VERIFYING
    )
}

/** Used by the downloader and JVM tests. No Android dependencies. */
internal object DownloadPolicy {
    fun percent(bytes: Long, total: Long): Int =
        if (total <= 0L) 0 else ((bytes.coerceIn(0L,total).toDouble()/total)*100).toInt().coerceIn(0,100)

    /** A successful range transfer must begin exactly at the local file's current end. */
    fun rangeMatches(value: String?, offset: Long, total: Long): Boolean {
        val match = Regex("^bytes ([0-9]+)-([0-9]+)/([0-9]+)$").matchEntire(value.orEmpty().trim()) ?: return false
        val (first,last,size) = match.destructured
        val start = first.toLongOrNull() ?: return false
        val end = last.toLongOrNull() ?: return false
        val declared = size.toLongOrNull() ?: return false
        return start == offset && declared == total && end >= start && end < total
    }
}

class ModelDownloadService : Service() {
    companion object {
        const val PREFS = "model_download_v4"
        const val STATE_IDLE = "idle"
        const val STATE_DOWNLOADING = "downloading"
        const val STATE_WAITING_WIFI = "waiting_wifi"
        const val STATE_VERIFYING = "verifying"
        const val STATE_PAUSED = "paused"
        const val STATE_COMPLETE = "complete"
        const val STATE_ERROR = "error"

        private const val ACTION_START = "com.nexusoffline.app.download.START"
        private const val ACTION_PAUSE = "com.nexusoffline.app.download.PAUSE"
        private const val EXTRA_ALLOW_METERED = "allow_metered"
        private const val CHANNEL = "nexus_model_download_v4"
        private const val NOTIFICATION_ID = 4101
        @Volatile private var inProcess = false
        private val transferMutex=Mutex()

        /** Call from a visible Activity after the user agrees, or from our notification action. */
        fun start(context: Context, allowMetered: Boolean = false) {
            val i = Intent(context, ModelDownloadService::class.java).setAction(ACTION_START)
                .putExtra(EXTRA_ALLOW_METERED,allowMetered)
            ContextCompat.startForegroundService(context,i)
        }

        /** Pauses without deleting downloaded bytes. Start again to resume. */
        fun pause(context: Context) {
            if (inProcess) {
                context.startService(Intent(context,ModelDownloadService::class.java).setAction(ACTION_PAUSE))
            } else {
                context.getSharedPreferences(PREFS,Context.MODE_PRIVATE).edit()
                    .putString("state",STATE_PAUSED).putString("message","Descarga pausada").apply()
            }
        }

        /** Durable across Activity recreation and app process restarts. */
        fun snapshot(context: Context): DownloadSnapshot {
            val prefs=context.getSharedPreferences(PREFS,Context.MODE_PRIVATE)
            val dir=File(context.filesDir,"models")
            val model=File(dir,ModelCatalog.NAME)
            val part=File(dir,"nexus-download.part")
            val marker=context.getSharedPreferences("model_integrity",Context.MODE_PRIVATE)
            val installed=model.isFile&&model.length()==ModelCatalog.SIZE&&marker.getString("primary","")==ModelCatalog.SHA
            val saved=prefs.getString("state",STATE_IDLE) ?: STATE_IDLE
            val active=saved in setOf(STATE_DOWNLOADING,STATE_WAITING_WIFI,STATE_VERIFYING)
            val state=when {
                installed -> STATE_COMPLETE
                saved==STATE_COMPLETE || (active&&!inProcess) -> STATE_PAUSED
                else -> saved
            }
            val msg=when {
                installed -> "Nexus está listo"
                state==STATE_PAUSED && active -> "Descarga interrumpida; puedes continuar"
                else -> prefs.getString("message","") ?: ""
            }
            return DownloadSnapshot(state,if(installed)ModelCatalog.SIZE else part.length().coerceIn(0L,ModelCatalog.SIZE),ModelCatalog.SIZE,msg,prefs.getBoolean(EXTRA_ALLOW_METERED,false))
        }
    }

    private val scope=CoroutineScope(SupervisorJob()+Dispatchers.Main.immediate)
    private var job: Job?=null
    @Volatile private var paused=false
    @Volatile private var connection:HttpURLConnection?=null
    @Volatile private var allowMetered=false
    private val prefs by lazy {getSharedPreferences(PREFS,MODE_PRIVATE)}
    private val manager by lazy {requireNotNull(getSystemService(NotificationManager::class.java))}
    private val connectivity by lazy {requireNotNull(getSystemService(ConnectivityManager::class.java))}
    private val dir by lazy {File(filesDir,"models").apply{mkdirs()}}
    private val model by lazy {File(dir,ModelCatalog.NAME)}
    private val part by lazy {File(dir,"nexus-download.part")}
    private val markers by lazy {getSharedPreferences("model_integrity",MODE_PRIVATE)}

    override fun onBind(intent: Intent?):IBinder?=null

    override fun onCreate(){
        super.onCreate()
        manager.createNotificationChannel(NotificationChannel(CHANNEL,"Preparación de Nexus",NotificationManager.IMPORTANCE_LOW).apply {
            description="Progreso y estado de la descarga del asistente"
            setShowBadge(false)
        })
    }

    override fun onStartCommand(intent:Intent?,flags:Int,startId:Int):Int{
        if(intent?.action==ACTION_PAUSE){
            paused=true
            connection?.disconnect()
            job?.cancel()
            publish(STATE_PAUSED,part.length(),"Descarga pausada. Se conservará lo descargado.")
            stopForeground(STOP_FOREGROUND_DETACH)
            stopSelf()
            return START_NOT_STICKY
        }
        // Only an explicit user-initiated start, or redelivery of that same intent, can start work.
        if(intent?.action!=ACTION_START){stopSelf();return START_NOT_STICKY}
        if(job?.isActive==true)return START_REDELIVER_INTENT
        paused=false
        allowMetered=intent.getBooleanExtra(EXTRA_ALLOW_METERED,false)
        inProcess=true
        prefs.edit().putBoolean(EXTRA_ALLOW_METERED,allowMetered).apply()
        val n=notification(STATE_DOWNLOADING,part.length(),"Preparando Nexus…")
        // Promote immediately; don't wait for network, disk, or SHA verification.
        try {
            if(Build.VERSION.SDK_INT>=29)startForeground(NOTIFICATION_ID,n,ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
            else startForeground(NOTIFICATION_ID,n)
        }catch(_:RuntimeException){
            inProcess=false
            publish(STATE_ERROR,part.length(),"No se pudo iniciar la descarga desde aquí. Abre Nexus e inténtalo.")
            stopSelf()
            return START_NOT_STICKY
        }
        publish(STATE_DOWNLOADING,part.length(),"Preparando Nexus…")
        job=scope.launch {
            try{
                transferMutex.withLock {withContext(Dispatchers.IO){prepareModel()}}
                if(!paused)publish(STATE_COMPLETE,ModelCatalog.SIZE,"Nexus está listo. Ya puedes usarlo sin Internet.")
            }catch(_:CancellationException){
                if(!paused)publish(STATE_PAUSED,part.length(),"Descarga interrumpida. Puedes continuar.")
            }catch(_:IntegrityFailure){
                // A bad full staging file must never be reused.
                part.delete()
                if(!paused)publish(STATE_ERROR,0L,"No pasó la comprobación de integridad. Inténtalo otra vez.")
            }catch(_:StorageFailure){
                if(!paused)publish(STATE_ERROR,part.length(),"Falta espacio disponible. Libera almacenamiento y continúa.")
            }catch(_:Throwable){
                if(!paused)publish(STATE_ERROR,part.length(),"No se completó la descarga. Puedes continuar cuando quieras.")
            }finally{
                if(!paused) {
                    inProcess=false
                    stopForeground(STOP_FOREGROUND_DETACH)
                    stopSelf()
                }
            }
        }
        return START_REDELIVER_INTENT
    }

    /** Android 15 enforce a time budget for dataSync foreground services. Keep staging bytes. */
    override fun onTimeout(startId:Int,fgsType:Int){
        paused=true
        connection?.disconnect()
        job?.cancel()
        publish(STATE_PAUSED,part.length(),"Android pausó la descarga. Abre Nexus para continuar.")
        stopForeground(STOP_FOREGROUND_DETACH)
        stopSelf()
    }

    override fun onDestroy(){
        paused=true; connection?.disconnect(); scope.cancel()
        inProcess=false
        val last=prefs.getString("state",STATE_IDLE)
        if(last in setOf(STATE_DOWNLOADING,STATE_WAITING_WIFI,STATE_VERIFYING))
            publish(STATE_PAUSED,part.length(),"Descarga interrumpida. Puedes continuar.")
        super.onDestroy()
    }

    /** Require a validated, unmetered Wi-Fi/Ethernet network unless the user allowed data. */
    private fun allowedNetwork():Network? {
        val net=connectivity.activeNetwork ?: return null
        val caps=connectivity.getNetworkCapabilities(net) ?: return null
        if(!caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) ||
            !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED))return null
        if(allowMetered)return net
        return if(caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED) &&
            (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)||caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)))net else null
    }

    private suspend fun prepareModel(){
        if(model.isFile&&model.length()==ModelCatalog.SIZE){
            publish(STATE_VERIFYING,ModelCatalog.SIZE,"Comprobando preparación…")
            if(markers.getString("primary","")==ModelCatalog.SHA || digest(model)==ModelCatalog.SHA) {
                markers.edit().putString("primary",ModelCatalog.SHA).commit()
                return
            }
        }
        if(part.length()>ModelCatalog.SIZE)part.delete()
        var retries=0
        while(part.length()<ModelCatalog.SIZE){
            coroutineContext.ensureActive()
            if(paused)throw CancellationException()
            val net=allowedNetwork()
            if(net==null){
                publish(STATE_WAITING_WIFI,part.length(),if(allowMetered)"Esperando conexión…" else "Esperando Wi-Fi…")
                delay(3000)
                continue
            }
            if(dir.usableSpace < (ModelCatalog.SIZE-part.length())+300_000_000L)throw StorageFailure()
            try{
                transfer(net)
                retries=0
            }catch(c:CancellationException){throw c}
            catch(e:StorageFailure){throw e}
            catch(e:IOException){
                if(paused)throw CancellationException()
                if(allowedNetwork()==null){retries=0;continue}
                if(++retries>3)throw e
                publish(STATE_DOWNLOADING,part.length(),"Reconectando…")
                delay(2000L*retries)
            }
        }
        coroutineContext.ensureActive()
        if(paused)throw CancellationException()
        publish(STATE_VERIFYING,ModelCatalog.SIZE,"Verificando el archivo…")
        if(digest(part)!=ModelCatalog.SHA)throw IntegrityFailure()
        coroutineContext.ensureActive()
        if(paused)throw CancellationException()
        // Both files use the same directory. Atomic replacement never removes the former file
        // unless the fully downloaded, verified replacement can be published.
        Files.move(part.toPath(),model.toPath(),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING)
        markers.edit().putString("primary",ModelCatalog.SHA).commit()
        listOf("Qwen3-0.6B_dynamic_wi4b32_afp32.litertlm","Qwen3-1.7B_dynamic_wi4b32_afp32.litertlm").forEach{File(dir,it).delete()}
    }

    private suspend fun transfer(network:Network){
        val offset=part.length()
        val conn=(network.openConnection(URL(ModelCatalog.SOURCE)) as HttpURLConnection).apply{
            connectTimeout=20000;readTimeout=30000;instanceFollowRedirects=true
            setRequestProperty("Accept-Encoding","identity")
            if(offset>0L)setRequestProperty("Range","bytes=$offset-")
        }
        connection=conn
        try{
            val code=conn.responseCode
            if(conn.url.protocol!="https")throw IOException("Insecure redirect")
            val restart=offset>0L&&code==200
            if(code!=200&&code!=206)throw IOException("HTTP $code")
            if(code==206&&!DownloadPolicy.rangeMatches(conn.getHeaderField("Content-Range"),offset,ModelCatalog.SIZE))
                throw IOException("Invalid response range")
            val length=conn.contentLengthLong
            val expectedEnd=if(code==206)conn.getHeaderField("Content-Range").substringBefore("/").substringAfter("-").toLong()+1 else ModelCatalog.SIZE
            if(code==200&&length>=0L&&length!=ModelCatalog.SIZE)throw IOException("Unexpected size")
            var total=if(restart)0L else offset
            if(restart&&dir.usableSpace+offset<ModelCatalog.SIZE+300_000_000L)throw StorageFailure()
            var lastPercent=-1
            conn.inputStream.use{input->
                RandomAccessFile(part,"rw").use{out->
                    if(restart)out.setLength(0L)
                    out.seek(total)
                    val b=ByteArray(262144)
                    while(true){
                        coroutineContext.ensureActive()
                        if(paused)throw CancellationException()
                        // Re-check the previously bound network before accepting each chunk.
                        // A change from Wi-Fi to mobile stops the request, retaining the partial file.
                        if(allowedNetwork()!=network)throw IOException("Network changed")
                        val n=input.read(b)
                        if(n<0)break
                        if(n==0)continue
                        if(total+n>expectedEnd)throw IOException("File larger than expected")
                        out.write(b,0,n);total+=n
                        val p=DownloadPolicy.percent(total,ModelCatalog.SIZE)
                        if(p!=lastPercent){lastPercent=p;publish(STATE_DOWNLOADING,total,"Preparando Nexus… $p %")}
                    }
                    out.fd.sync()
                }
            }
            if(total!=expectedEnd)throw IOException("Incomplete transfer")
        }finally{
            connection=null;conn.disconnect()
        }
    }

    private suspend fun digest(file:File):String{
        val sha=MessageDigest.getInstance("SHA-256")
        file.inputStream().use{input->
            val buffer=ByteArray(262144)
            while(true){
                coroutineContext.ensureActive()
                if(paused)throw CancellationException()
                val n=input.read(buffer);if(n<0)break
                sha.update(buffer,0,n)
            }
        }
        return sha.digest().joinToString(""){"%02x".format(it)}
    }

    private fun publish(state:String,bytes:Long,message:String){
        if(prefs.getString("state",STATE_IDLE)==state&&prefs.getLong("bytes",-1L)==bytes&&prefs.getString("message","")==message)return
        prefs.edit().putString("state",state).putLong("bytes",bytes.coerceIn(0L,ModelCatalog.SIZE))
            .putString("message",message).putBoolean(EXTRA_ALLOW_METERED,allowMetered).apply()
        // Notifications may be denied by Android 13+; foreground service/task-manager still work.
        runCatching{manager.notify(NOTIFICATION_ID,notification(state,bytes,message))}
    }

    private fun notification(state:String,bytes:Long,message:String):Notification{
        val pending=PendingIntent.getActivity(this,4102,Intent(this,MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val active=state in setOf(STATE_DOWNLOADING,STATE_WAITING_WIFI,STATE_VERIFYING)
        val icon=when(state){
            STATE_COMPLETE -> android.R.drawable.stat_sys_download_done
            STATE_ERROR -> android.R.drawable.stat_notify_error
            else -> android.R.drawable.stat_sys_download
        }
        val builder=Notification.Builder(this,CHANNEL)
            .setSmallIcon(icon).setContentTitle(if(state==STATE_COMPLETE)"Nexus está listo" else "Nexus Offline")
            .setContentText(message).setStyle(Notification.BigTextStyle().bigText(message))
            .setOnlyAlertOnce(true).setOngoing(active).setAutoCancel(!active).setContentIntent(pending)
        if(active){
            builder.setProgress(100,DownloadPolicy.percent(bytes,ModelCatalog.SIZE),state==STATE_WAITING_WIFI||state==STATE_VERIFYING)
            val pauseIntent=PendingIntent.getService(this,4103,Intent(this,ModelDownloadService::class.java).setAction(ACTION_PAUSE),PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            builder.addAction(Notification.Action.Builder(null,"Pausar",pauseIntent).build())
        }else if(state==STATE_PAUSED||state==STATE_ERROR){
            val restart=PendingIntent.getForegroundService(this,4104,Intent(this,ModelDownloadService::class.java)
                .setAction(ACTION_START).putExtra(EXTRA_ALLOW_METERED,allowMetered),PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            builder.addAction(Notification.Action.Builder(null,"Continuar",restart).build())
        }
        return builder.build()
    }

    private class IntegrityFailure:IOException()
    private class StorageFailure:IOException()
}
