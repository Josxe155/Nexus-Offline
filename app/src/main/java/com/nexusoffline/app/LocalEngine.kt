package com.nexusoffline.app

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import com.google.ai.edge.litertlm.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.ensureActive
import java.io.File
import java.security.MessageDigest

data class DeviceCapacity(val total: Long, val available: Long, val lowMemory: Boolean, val nativeSupported: Boolean) {
    // Android reports usable physical RAM, usually below the advertised capacity.
    val supported get() = nativeSupported && total >= 2_900_000_000L
    val compact get() = total < 5_500_000_000L
    val contextTokens get() = if(compact) 1024 else 2048
    val responseTokens get() = if(compact) 160 else 384
    val ready get() = supported && available >= (if(compact) 1_350_000_000L else 1_800_000_000L) && !lowMemory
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
    private var engineMode = ""
    @Volatile private var conversation:Conversation? = null
    fun capacity():DeviceCapacity{
        val info=ActivityManager.MemoryInfo()
        (context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).getMemoryInfo(info)
        return DeviceCapacity(info.totalMem,info.availMem,info.lowMemory,Build.SUPPORTED_64_BIT_ABIS.any{it=="arm64-v8a"||it=="x86_64"})
    }
    fun installed()=file.isFile&&file.length()==ModelCatalog.SIZE
    fun ready()=installed()&&((engine!=null&&!capacity().lowMemory)||capacity().ready)
    private fun digest(f:File):String{
        val sha=MessageDigest.getInstance("SHA-256");f.inputStream().use{input->val b=ByteArray(262144);while(true){val n=input.read(b);if(n<0)break;sha.update(b,0,n)}}
        return sha.digest().joinToString(""){"%02x".format(it)}
    }
    private fun ensureEngine(mode:String="text"){
        if(engine!=null && engineMode==mode)return
        if(engine!=null)close()
        val cap=capacity()
        require(installed()&&cap.ready){"Nexus necesita más memoria disponible. Cierra otras aplicaciones e inténtalo."}
        if(markers.getString("primary","")!=ModelCatalog.SHA){require(digest(file)==ModelCatalog.SHA);markers.edit().putString("primary",ModelCatalog.SHA).apply()}
        // Only initialize the encoders needed for this request; text never loads audio or vision.
        val e=Engine(EngineConfig(modelPath=file.absolutePath,backend=Backend.CPU(threadCount=if(cap.compact)2 else 3),
            audioBackend=if(mode=="audio")Backend.CPU(threadCount=2) else null,
            visionBackend=if(mode=="image")Backend.CPU(threadCount=2) else null,
            maxNumTokens=cap.contextTokens,cacheDir=context.cacheDir.absolutePath))
        try{e.initialize();engine=e;engineMode=mode}catch(t:Throwable){runCatching{e.close()};throw t}
    }
    private fun earlier(history:List<Turn>):List<Message>{
        val grouped=mutableListOf<Turn>()
        history.dropLast(1).takeLast(if(capacity().compact)2 else 6).dropWhile{it.role=="assistant"}.forEach{t->
            if(grouped.lastOrNull()?.role==t.role){val last=grouped.removeAt(grouped.lastIndex);grouped.add(last.copy(text=(last.text+"\n"+t.text).takeLast(if(capacity().compact)220 else 420)))}
            else grouped.add(t.copy(text=t.text.take(if(capacity().compact)220 else 420)))
        }
        if(grouped.lastOrNull()?.role=="user")grouped.removeAt(grouped.lastIndex)
        return grouped.map{if(it.role=="user")Message.user(it.text) else Message.model(it.text)}
    }
    private val instruction="Eres Nexus, un asistente personal. Responde directamente a la pregunta, con información fiable y en el idioma del usuario. Sé natural, claro, respetuoso y útil. Si no conoces un dato, reconoce la incertidumbre. Para una pregunta breve, responde de manera breve. No inventes datos personales ni explicaciones. Si no puedes realizar una acción externa, dilo."
    suspend fun answer(history:List<Turn>, image:ByteArray?=null, onChunk:(String)->Unit):String=withContext(Dispatchers.IO){
        val cap=capacity()
        try {
        ensureEngine(if(image==null)"text" else "image");val last=history.last()
        val prompt=if(image==null)Contents.of(last.text.take(if(cap.compact)1100 else 2400))else Contents.of(Content.ImageBytes(image),Content.Text(last.text.take(if(cap.compact)600 else 2000)))
        val cfg=ConversationConfig(systemInstruction=Contents.of(instruction),initialMessages=earlier(history),samplerConfig=SamplerConfig(topK=40,topP=0.92,temperature=0.5),automaticToolCalling=false,maxOutputToken=cap.responseTokens,thinkingConfig=ThinkingConfig(enableThinking=false))
        val result=StringBuilder()
        engine!!.createConversation(cfg).use{c->conversation=c;try{c.sendMessageAsync(prompt).collect{chunk->ensureActive();val t=chunk.contents.contents.filterIsInstance<Content.Text>().joinToString(""){it.text};if(t.isNotEmpty()){result.append(t);onChunk(result.toString())}}}finally{conversation=null}}
        val text=result.toString().trim()
        text.ifBlank{error("No pude completar la respuesta.")}
        } finally { if(cap.compact)close() }
    }
    suspend fun transcribe(wav:ByteArray):String=withContext(Dispatchers.IO){
        val compact=capacity().compact
        try {
        ensureEngine("audio")
        val cfg=ConversationConfig(systemInstruction=Contents.of("Transcribe fielmente el audio. Devuelve únicamente las palabras escuchadas, sin introducción ni comentarios. Si no es inteligible, devuelve vacío."),samplerConfig=SamplerConfig(topK=10,topP=0.8,temperature=0.1),automaticToolCalling=false,maxOutputToken=180,thinkingConfig=ThinkingConfig(enableThinking=false))
        val result=StringBuilder()
        engine!!.createConversation(cfg).use{c->conversation=c;try{c.sendMessageAsync(Contents.of(Content.AudioBytes(wav),Content.Text("Transcribe este audio en su idioma original."))).collect{chunk->ensureActive();result.append(chunk.contents.contents.filterIsInstance<Content.Text>().joinToString(""){it.text})}}finally{conversation=null}}
        val text=result.toString().trim()
        text
        } finally { if(compact)close() }
    }
    fun stop(){runCatching{conversation?.cancelProcess()}}
    fun close(){stop();runCatching{engine?.close()};engine=null;engineMode=""}
}
