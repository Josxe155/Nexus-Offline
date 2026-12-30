package com.nexusoffline.app

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import com.google.ai.edge.litertlm.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.ensureActive
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

data class DeviceCapacity(val total: Long, val available: Long, val lowMemory: Boolean, val nativeSupported: Boolean) {
    val supported get() = nativeSupported && total >= 5_000_000_000L
    val ready get() = supported && available >= 2_100_000_000L && !lowMemory
}
object ModelCatalog {
    const val NAME = "gemma-4-E2B-it.litertlm"
    const val SIZE = 2481831936L
    const val SHA = "3bbd6af6e175fec302cf1a0ebbbf13a0dd15a446215e20abec980042d9f27415"
    const val SOURCE = "https://huggingface.co/litert-community/gemma-4-E2B-it-litert-lm/resolve/c6a1202a829ddd234650c1adaebfa7215c935c8b/$NAME"
    const val CONTEXT = 2048
}
class LocalEngine(private val context: Context) {
    private val dir = File(context.filesDir, "models").apply{mkdirs()}
    private val file = File(dir, ModelCatalog.NAME)
    private val markers = context.getSharedPreferences("model_integrity", Context.MODE_PRIVATE)
    private var engine:Engine? = null
    @Volatile private var conversation:Conversation? = null
    @Volatile private var downloadCancelled=false
    @Volatile private var connection:HttpURLConnection?=null
    fun capacity():DeviceCapacity{
        val info=ActivityManager.MemoryInfo()
        (context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).getMemoryInfo(info)
        return DeviceCapacity(info.totalMem,info.availMem,info.lowMemory,Build.SUPPORTED_64_BIT_ABIS.any{it=="arm64-v8a"||it=="x86_64"})
    }
    fun installed()=file.isFile&&file.length()==ModelCatalog.SIZE
    fun ready()=installed()&&((engine!=null&&!capacity().lowMemory)||capacity().ready)
    fun cancelDownload(){downloadCancelled=true;connection?.disconnect()}
    private fun digest(f:File):String{
        val sha=MessageDigest.getInstance("SHA-256");f.inputStream().use{input->val b=ByteArray(262144);while(true){val n=input.read(b);if(n<0)break;sha.update(b,0,n)}}
        return sha.digest().joinToString(""){"%02x".format(it)}
    }
    suspend fun download(progress:(Int)->Unit)=withContext(Dispatchers.IO){
        if(installed()&&(markers.getString("primary","")==ModelCatalog.SHA||digest(file)==ModelCatalog.SHA)){markers.edit().putString("primary",ModelCatalog.SHA).apply();return@withContext}
        require(dir.usableSpace>ModelCatalog.SIZE+300_000_000L){"Libera espacio antes de continuar."}
        val temp=File(dir,"nexus-download.part");temp.delete();downloadCancelled=false
        val sha=MessageDigest.getInstance("SHA-256")
        val conn=(URL(ModelCatalog.SOURCE).openConnection() as HttpURLConnection).apply{connectTimeout=20000;readTimeout=45000;instanceFollowRedirects=true}
        connection=conn
        try{
            require(conn.responseCode==200)
            conn.inputStream.use{input->temp.outputStream().use{out->val b=ByteArray(262144);var total=0L;var prev=-1;while(true){ensureActive();if(downloadCancelled)throw InterruptedException();val n=input.read(b);if(n<0)break;total+=n;require(total<=ModelCatalog.SIZE);sha.update(b,0,n);out.write(b,0,n);val p=(total*100/ModelCatalog.SIZE).toInt();if(p!=prev){prev=p;progress(p)}};require(total==ModelCatalog.SIZE)}}
            require(sha.digest().joinToString(""){"%02x".format(it)}==ModelCatalog.SHA)
            file.delete();check(temp.renameTo(file));markers.edit().putString("primary",ModelCatalog.SHA).apply()
            // Only after the replacement has been downloaded and verified, reclaim obsolete weights.
            listOf("Qwen3-0.6B_dynamic_wi4b32_afp32.litertlm","Qwen3-1.7B_dynamic_wi4b32_afp32.litertlm").forEach{File(dir,it).delete()}
        } finally{connection=null;conn.disconnect();temp.delete()}
    }
    private fun ensureEngine(){
        if(engine!=null)return
        require(ready()){"Nexus necesita más memoria disponible."}
        if(markers.getString("primary","")!=ModelCatalog.SHA){require(digest(file)==ModelCatalog.SHA);markers.edit().putString("primary",ModelCatalog.SHA).apply()}
        val e=Engine(EngineConfig(modelPath=file.absolutePath,backend=Backend.CPU(threadCount=3),audioBackend=Backend.CPU(threadCount=2),visionBackend=Backend.CPU(threadCount=2),maxNumTokens=ModelCatalog.CONTEXT,cacheDir=context.cacheDir.absolutePath))
        try{e.initialize();engine=e}catch(t:Throwable){runCatching{e.close()};throw t}
    }
    private fun earlier(history:List<Turn>):List<Message>{
        val grouped=mutableListOf<Turn>()
        history.dropLast(1).takeLast(6).dropWhile{it.role=="assistant"}.forEach{t->
            if(grouped.lastOrNull()?.role==t.role){val last=grouped.removeAt(grouped.lastIndex);grouped.add(last.copy(text=(last.text+"\n"+t.text).takeLast(420)))}
            else grouped.add(t.copy(text=t.text.take(420)))
        }
        if(grouped.lastOrNull()?.role=="user")grouped.removeAt(grouped.lastIndex)
        return grouped.map{if(it.role=="user")Message.user(it.text) else Message.model(it.text)}
    }
    private val instruction="Eres Nexus, un asistente personal. Responde directamente a la pregunta, con información fiable y en el idioma del usuario. Sé natural, claro, respetuoso y útil. Si no conoces un dato, reconoce la incertidumbre. Para una pregunta breve, responde de manera breve. No inventes datos personales ni explicaciones. Si no puedes realizar una acción externa, dilo."
    suspend fun answer(history:List<Turn>, image:ByteArray?=null, onChunk:(String)->Unit):String=withContext(Dispatchers.IO){
        ensureEngine();val last=history.last()
        val prompt=if(image==null)Contents.of(last.text.take(2400))else Contents.of(Content.ImageBytes(image),Content.Text(last.text.take(2000)))
        val cfg=ConversationConfig(systemInstruction=Contents.of(instruction),initialMessages=earlier(history),samplerConfig=SamplerConfig(topK=40,topP=0.92,temperature=0.5),automaticToolCalling=false,maxOutputToken=384,thinkingConfig=ThinkingConfig(enableThinking=false))
        val result=StringBuilder()
        engine!!.createConversation(cfg).use{c->conversation=c;try{c.sendMessageAsync(prompt).collect{chunk->ensureActive();val t=chunk.contents.contents.filterIsInstance<Content.Text>().joinToString(""){it.text};if(t.isNotEmpty()){result.append(t);onChunk(result.toString())}}}finally{conversation=null}}
        result.toString().trim().ifBlank{error("No pude completar la respuesta.")}
    }
    suspend fun transcribe(wav:ByteArray):String=withContext(Dispatchers.IO){
        ensureEngine()
        val cfg=ConversationConfig(systemInstruction=Contents.of("Transcribe fielmente el audio. Devuelve únicamente las palabras escuchadas, sin introducción ni comentarios. Si no es inteligible, devuelve vacío."),samplerConfig=SamplerConfig(topK=10,topP=0.8,temperature=0.1),automaticToolCalling=false,maxOutputToken=180,thinkingConfig=ThinkingConfig(enableThinking=false))
        val result=StringBuilder()
        engine!!.createConversation(cfg).use{c->conversation=c;try{c.sendMessageAsync(Contents.of(Content.AudioBytes(wav),Content.Text("Transcribe este audio en su idioma original."))).collect{chunk->ensureActive();result.append(chunk.contents.contents.filterIsInstance<Content.Text>().joinToString(""){it.text})}}finally{conversation=null}}
        result.toString().trim()
    }
    fun stop(){runCatching{conversation?.cancelProcess()}}
    fun close(){stop();runCatching{engine?.close()};engine=null}
}
