package com.nexusoffline.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.os.Build
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.zip.ZipFile

data class Release(val version:String,val url:String,val bytes:Long,val digest:String)

object UpdatePolicy {
    fun newer(a:String,b:String):Boolean {
        val x=a.split('.').map{it.toIntOrNull()?.takeIf{n->n>=0}?:return false}
        val y=b.split('.').map{it.toIntOrNull()?.takeIf{n->n>=0}?:return false}
        for(i in 0 until maxOf(x.size,y.size)){val diff=x.getOrElse(i){0}.compareTo(y.getOrElse(i){0});if(diff!=0)return diff>0}
        return false
    }
    fun message(status:Int):String=when(status){
        PackageInstaller.STATUS_SUCCESS->"Nexus se actualizó correctamente."
        PackageInstaller.STATUS_FAILURE_CONFLICT->"La firma de Android no coincide con la aplicación instalada. Conserva tus datos y revisa la versión."
        PackageInstaller.STATUS_FAILURE_STORAGE->"Libera espacio de almacenamiento e inténtalo de nuevo."
        PackageInstaller.STATUS_FAILURE_INCOMPATIBLE->"La nueva versión no es compatible con este dispositivo."
        PackageInstaller.STATUS_FAILURE_INVALID->"El archivo no es una APK válida o está dañado."
        PackageInstaller.STATUS_FAILURE_BLOCKED->"Android bloqueó la instalación. Comprueba los permisos de instalación de aplicaciones."
        PackageInstaller.STATUS_FAILURE_ABORTED->"Actualización cancelada."
        else->"Android no pudo completar la instalación. Inténtalo de nuevo."
    }
}

class Updates(private val context:Context){
    private val repo="Josxe155/Nexus-Offline"
    fun check():Release? {
        val c=URL("https://api.github.com/repos/$repo/releases/latest").openConnection() as HttpURLConnection
        c.connectTimeout=12000;c.readTimeout=12000;c.setRequestProperty("Accept","application/vnd.github+json")
        try{
            if(c.responseCode==404)return null;require(c.responseCode==200){"No se pudo consultar la versión."}
            val j=JSONObject(c.inputStream.bufferedReader().use{it.readText()});val version=j.optString("tag_name").removePrefix("v")
            val current=context.packageManager.getPackageInfo(context.packageName,0).versionName?:"0"
            if(!newer(version,current))return null
            val assets=j.optJSONArray("assets")?:return null
            for(i in 0 until assets.length()){
                val a=assets.getJSONObject(i);val url=a.optString("browser_download_url")
                val digest=a.optString("digest").removePrefix("sha256:")
                if(a.optString("name")=="Nexus-Offline-v$version.apk"&&url.startsWith("https://github.com/$repo/releases/download/")&&digest.matches(Regex("[a-f0-9]{64}"))&&a.optLong("size")>0)
                    return Release(version,url,a.optLong("size"),digest)
            }
            error("La nueva versión todavía no tiene un instalador válido.")
        }finally{c.disconnect()}
    }
    private fun verifiedApk(f:File,expectedVersion:String?=null){
        val pm=context.packageManager
        val installed=pm.getPackageInfo(context.packageName,PackageManager.GET_SIGNING_CERTIFICATES)
        val incoming=pm.getPackageArchiveInfo(f.absolutePath,PackageManager.GET_SIGNING_CERTIFICATES)?:error("APK inválida.")
        require(incoming.packageName==context.packageName){"El paquete no coincide con Nexus."}
        require(incoming.longVersionCode>installed.longVersionCode){"La versión instalada es igual o más reciente."}
        if(expectedVersion!=null)require(incoming.versionName==expectedVersion){"La versión del archivo no coincide."}
        require(incoming.signingInfo?.apkContentsSigners?.isNotEmpty()==true&&incoming.signingInfo?.apkContentsSigners?.toSet()==installed.signingInfo?.apkContentsSigners?.toSet()){"La firma no coincide. No borres la aplicación ni tus conversaciones."}
        require((incoming.applicationInfo?.minSdkVersion?:Int.MAX_VALUE)<=Build.VERSION.SDK_INT){"Esta actualización requiere una versión más reciente de Android."}
        ZipFile(f).use{zip->
            val entries=zip.entries().asSequence().map{it.name}.filter{it.startsWith("lib/")&&it.endsWith(".so")}.map{it.split('/')[1]}.toSet()
            require(entries.isEmpty()||Build.SUPPORTED_ABIS.any{it in entries}){"Esta actualización no es compatible con la arquitectura del dispositivo."}
        }
    }
    fun download(r:Release,progress:(Int)->Unit={}):File {
        val dir=File(context.cacheDir,"updates").apply{mkdirs()}
        require(dir.usableSpace>r.bytes*2+50_000_000L){"Libera espacio antes de actualizar."}
        val f=File(dir,"nexus-offline.apk");val tmp=File(dir,"nexus-offline.part.apk")
        val hash=MessageDigest.getInstance("SHA-256");val c=URL(r.url).openConnection() as HttpURLConnection
        c.connectTimeout=20000;c.readTimeout=30000
        try{
            require(c.responseCode==200){"No se pudo descargar la actualización."}
            var total=0L;var last=-1
            c.inputStream.use{input->tmp.outputStream().use{out->val b=ByteArray(65536);while(true){
                val n=input.read(b);if(n<0)break;total+=n;require(total<=r.bytes){"APK incompleta o modificada."};hash.update(b,0,n);out.write(b,0,n)
                val p=(total*100/r.bytes).toInt();if(p!=last){last=p;progress(p)}
            }}}
            require(total==r.bytes&&hash.digest().joinToString(""){"%02x".format(it)}==r.digest){"La descarga no pasó la verificación de integridad."}
            verifiedApk(tmp,r.version);f.delete();check(tmp.renameTo(f)){"No se pudo guardar la actualización."};return f
        }finally{tmp.delete();c.disconnect()}
    }
    fun install(file:File) {
        verifiedApk(file)
        require(context.packageManager.canRequestPackageInstalls()){"Autoriza a Nexus para instalar actualizaciones."}
        val installer=context.packageManager.packageInstaller
        val params=PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply{
            setAppPackageName(context.packageName);setSize(file.length())
            if(Build.VERSION.SDK_INT>=31)setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_REQUIRED)
        }
        val id=installer.createSession(params)
        try{
            installer.openSession(id).use{session->
                session.openWrite("base.apk",0,file.length()).use{out->file.inputStream().use{it.copyTo(out)};session.fsync(out)}
                val callback=Intent(context,UpdateInstallReceiver::class.java).setAction(UpdateInstallReceiver.ACTION_RESULT)
                val flags=PendingIntent.FLAG_UPDATE_CURRENT or (if(Build.VERSION.SDK_INT>=31)PendingIntent.FLAG_MUTABLE else 0)
                val sender=PendingIntent.getBroadcast(context,id,callback,flags).intentSender
                context.getSharedPreferences(UpdateInstallReceiver.PREFS,Context.MODE_PRIVATE).edit().putString("status","Preparando la instalación…").apply()
                session.commit(sender)
            }
        }catch(e:Exception){runCatching{installer.abandonSession(id)};throw e}
    }
    companion object {fun newer(a:String,b:String)=UpdatePolicy.newer(a,b)}
}

object UpdateUiState { @Volatile var visible=false }
class UpdateInstallReceiver:BroadcastReceiver(){
    override fun onReceive(context:Context,intent:Intent){
        if(intent.action!=ACTION_RESULT)return
        val status=intent.getIntExtra(PackageInstaller.EXTRA_STATUS,PackageInstaller.STATUS_FAILURE)
        val preferences=context.getSharedPreferences(PREFS,Context.MODE_PRIVATE)
        if(status==PackageInstaller.STATUS_PENDING_USER_ACTION){
            preferences.edit().putString("status","Confirma la actualización de Nexus en Android.").apply()
            @Suppress("DEPRECATION") val confirm=intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)?:return
            if(UpdateUiState.visible){runCatching{context.startActivity(confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))}.onSuccess{return}}
            notify(context,"Actualización disponible","Toca para confirmar la instalación.",confirm)
        }else{
            val msg=UpdatePolicy.message(status);preferences.edit().putString("status",msg).apply()
            val open=Intent(context,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            notify(context,"Nexus",msg,open)
            if(status==PackageInstaller.STATUS_SUCCESS)File(context.cacheDir,"updates/nexus-offline.apk").delete()
        }
    }
    private fun notify(context:Context,title:String,message:String,open:Intent){
        val manager=context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel("nexus_updates","Actualizaciones",NotificationManager.IMPORTANCE_DEFAULT))
        val action=PendingIntent.getActivity(context,820,open,PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val n=Notification.Builder(context,"nexus_updates").setSmallIcon(R.drawable.ic_download).setContentTitle(title).setContentText(message).setContentIntent(action).setAutoCancel(true).build()
        runCatching{manager.notify(8021,n)}
    }
    companion object {const val ACTION_RESULT="com.nexusoffline.app.UPDATE_RESULT";const val PREFS="nexus_update_status"}
}
