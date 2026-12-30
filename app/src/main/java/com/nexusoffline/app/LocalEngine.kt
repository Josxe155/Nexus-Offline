package com.nexusoffline.app
import android.content.Context
import com.google.ai.edge.litertlm.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

object ModelCatalog { const val NAME="Qwen3-0.6B_dynamic_wi4b32_afp32.litertlm"; const val SIZE=343490560L; const val SHA="bf1aba9ce8d963124407353c6aa4cbf72eba78db21ae133de983eac672ce83e0"; const val SOURCE="https://huggingface.co/litert-community/Qwen3-0.6B/resolve/8d42ab5f1db14cad987fac57aeb17d070f9e180d/$NAME" }
class LocalEngine(private val context:Context){
 private val dir=File(context.filesDir,"models").apply{mkdirs()};private val path=File(dir,ModelCatalog.NAME);private var engine:Engine?=null;private var loadedGpu=false;@Volatile private var conversation:Conversation?=null;@Volatile private var downloadCancelled=false
 fun installed()=path.exists()&&path.length()==ModelCatalog.SIZE
 fun cancelDownload(){downloadCancelled=true}
 suspend fun download(progress:(Int)->Unit)=withContext(Dispatchers.IO){if(installed())return@withContext;require(dir.usableSpace>ModelCatalog.SIZE+100_000_000){"No hay suficiente espacio. Libera al menos 450 MB."};downloadCancelled=false;val tmp=File(dir,"$NAME_PART");if(tmp.exists())tmp.delete();val digest=MessageDigest.getInstance("SHA-256");val conn=URL(ModelCatalog.SOURCE).openConnection() as HttpURLConnection;conn.connectTimeout=20000;conn.readTimeout=30000;conn.instanceFollowRedirects=true;try{check(conn.responseCode==200){"No se pudo descargar el modelo (HTTP ${conn.responseCode})."};conn.inputStream.use{input->tmp.outputStream().use{output->val buffer=ByteArray(262144);var total=0L;var last=-1;while(true){if(downloadCancelled)throw InterruptedException("Descarga cancelada.");val n=input.read(buffer);if(n<0)break;total+=n;require(total<=ModelCatalog.SIZE){"Archivo inesperado."};digest.update(buffer,0,n);output.write(buffer,0,n);val p=(total*100/ModelCatalog.SIZE).toInt();if(p!=last){progress(p);last=p}};require(total==ModelCatalog.SIZE){"Descarga incompleta."}}};val hash=digest.digest().joinToString(""){"%02x".format(it)};require(hash==ModelCatalog.SHA){"La integridad del modelo no coincide."};check(tmp.renameTo(path)){"No se pudo guardar el modelo."}}finally{conn.disconnect();tmp.delete()}}
 suspend fun answer(history:List<Turn>,gpu:Boolean,eco:Boolean,onChunk:(String)->Unit):String=withContext(Dispatchers.IO){require(installed()){ "Descarga el modelo antes del apagón." };if(engine==null||loadedGpu!=gpu){engine?.close();engine=null;val e=Engine(EngineConfig(modelPath=path.absolutePath,backend=if(gpu)Backend.GPU() else Backend.CPU(threadCount=2),maxNumTokens=1024,cacheDir=context.cacheDir.absolutePath));try{e.initialize();engine=e;loadedGpu=gpu}catch(t:Throwable){e.close();throw t}};val last=history.last();val prior=history.dropLast(1).takeLast(4).let{if(it.firstOrNull()?.role=="assistant")it.drop(1) else it}.map{if(it.role=="user")Message.user(it.text.take(450)) else Message.model(it.text.take(450))};val cfg=ConversationConfig(systemInstruction=Contents.of("Eres Nexus Offline, asistente amable y honesto. Responde en español o en el idioma del usuario. Sé breve. Si no sabes algo, dilo."),initialMessages=prior,samplerConfig=SamplerConfig(topK=20,topP=0.9,temperature=0.65),automaticToolCalling=false,maxOutputToken=if(eco)128 else 240,thinkingConfig=ThinkingConfig(enableThinking=false));val output=StringBuilder();engine!!.createConversation(cfg).use { c->conversation=c;try{c.sendMessageAsync(last.text.take(1500)).collect{chunk->val text=chunk.toString();if(text.isNotEmpty()){output.append(text);onChunk(output.toString())}}}finally{conversation=null}};output.toString().trim().ifBlank{error("El modelo no devolvió texto.")}}
 fun stop(){runCatching{conversation?.cancelProcess()}}
 fun close(){stop();runCatching{engine?.close()};engine=null}
 companion object{private const val NAME_PART="model-download.part"}
}
