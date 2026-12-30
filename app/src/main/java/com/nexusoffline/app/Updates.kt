package com.nexusoffline.app
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import androidx.core.content.FileProvider
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

data class Release(val version:String,val url:String,val bytes:Long,val digest:String)
class Updates(private val context:Context){
 private val repo="Josxe155/Nexus-Offline"
 fun check():Release? {val c=URL("https://api.github.com/repos/$repo/releases/latest").openConnection() as HttpURLConnection;c.connectTimeout=12000;c.readTimeout=12000;c.setRequestProperty("Accept","application/vnd.github+json");try{if(c.responseCode==404)return null;require(c.responseCode==200){"GitHub HTTP ${c.responseCode}"};val j=JSONObject(c.inputStream.bufferedReader().use{it.readText()});val version=j.optString("tag_name").removePrefix("v");val current=context.packageManager.getPackageInfo(context.packageName,0).versionName?:"0";if(!newer(version,current))return null;val assets=j.optJSONArray("assets")?:return null;for(i in 0 until assets.length()){val a=assets.getJSONObject(i);val url=a.optString("browser_download_url");if(a.optString("name").endsWith(".apk")&&url.startsWith("https://github.com/$repo/releases/download/")){val digest=a.optString("digest");if(digest.startsWith("sha256:"))return Release(version,url,a.optLong("size"),digest.removePrefix("sha256:"))}};error("No hay APK con SHA-256 en esta versión.")}finally{c.disconnect()}}
 fun download(r:Release):File{val dir=File(context.cacheDir,"updates").apply{mkdirs()};val f=File(dir,"nexus-offline.apk");val hash=MessageDigest.getInstance("SHA-256");val c=URL(r.url).openConnection() as HttpURLConnection;c.connectTimeout=20000;c.readTimeout=30000;try{require(c.responseCode==200);var total=0L;c.inputStream.use{input->f.outputStream().use{out->val b=ByteArray(65536);while(true){val n=input.read(b);if(n<0)break;total+=n;require(total<=r.bytes);hash.update(b,0,n);out.write(b,0,n)}}};require(total==r.bytes&&hash.digest().joinToString(""){"%02x".format(it)}==r.digest){"APK incompleta o modificada."};val pm=context.packageManager;val installed=pm.getPackageInfo(context.packageName,PackageManager.GET_SIGNING_CERTIFICATES);val incoming=pm.getPackageArchiveInfo(f.absolutePath,PackageManager.GET_SIGNING_CERTIFICATES)?:error("APK inválida.");require(incoming.packageName==context.packageName&&incoming.longVersionCode>installed.longVersionCode&&incoming.signingInfo?.apkContentsSigners?.toSet()==installed.signingInfo?.apkContentsSigners?.toSet()){ "La firma, paquete o versión no coincide." };return f}catch(e:Exception){f.delete();throw e}finally{c.disconnect()}}
 fun install(file:File):Intent=Intent(Intent.ACTION_VIEW).setDataAndType(FileProvider.getUriForFile(context,context.packageName+".files",file),"application/vnd.android.package-archive").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
 companion object {fun newer(a:String,b:String):Boolean{val x=a.split('.').map{it.toIntOrNull()?:return false};val y=b.split('.').map{it.toIntOrNull()?:return false};for(i in 0 until maxOf(x.size,y.size)){val diff=(x.getOrElse(i){0}).compareTo(y.getOrElse(i){0});if(diff!=0)return diff>0};return false}}
}
