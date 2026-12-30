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

data class LocalModel(val id: String, val file: String, val size: Long, val sha: String, val source: String, val title: String, val contextTokens: Int)
data class DeviceCapacity(val total: Long, val available: Long, val lowMemory: Boolean, val nativeSupported: Boolean) {
    val compactSupported get() = nativeSupported && total >= 2_400_000_000L
    val expandedSupported get() = nativeSupported && total >= 5_400_000_000L
    val expandedReady get() = expandedSupported && available >= 2_700_000_000L && !lowMemory
    val compactReady get() = compactSupported && available >= 850_000_000L && !lowMemory
}
object ModelCatalog {
    const val NAME = "Qwen3-0.6B_dynamic_wi4b32_afp32.litertlm"
    const val SIZE = 343490560L
    const val SHA = "bf1aba9ce8d963124407353c6aa4cbf72eba78db21ae133de983eac672ce83e0"
    const val SOURCE = "https://huggingface.co/litert-community/Qwen3-0.6B/resolve/8d42ab5f1db14cad987fac57aeb17d070f9e180d/$NAME"
    val compact = LocalModel("compact", NAME, SIZE, SHA, SOURCE, "Recomendado", 768)
    val expanded = LocalModel("expanded", "Qwen3-1.7B_dynamic_wi4b32_afp32.litertlm", 977184032L,
        "2a72330b504a6596d53a2c00923c57173b10f1b83e6a541213ffec08d1fc5de8",
        "https://huggingface.co/litert-community/Qwen3-1.7B/resolve/3e71fdc616e563401dead2e0992fbf39c79390f6/Qwen3-1.7B_dynamic_wi4b32_afp32.litertlm",
        "Mayor capacidad", 1536)
    val all = listOf(compact, expanded)
    fun best(device: DeviceCapacity, installed: Set<String>): LocalModel? = when {
        expanded.id in installed && device.expandedReady -> expanded
        compact.id in installed && device.compactReady -> compact
        else -> null
    }
}
class LocalEngine(private val context: Context) {
    private val dir = File(context.filesDir, "models").apply { mkdirs() }
    private val markers = context.getSharedPreferences("model_integrity", Context.MODE_PRIVATE)
    private var engine: Engine? = null
    private var loadedId = ""
    private var loadedGpu = false
    @Volatile private var conversation: Conversation? = null
    @Volatile private var downloadCancelled = false
    @Volatile private var activeConnection: HttpURLConnection? = null
    fun capacity(): DeviceCapacity {
        val info = ActivityManager.MemoryInfo()
        (context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).getMemoryInfo(info)
        return DeviceCapacity(info.totalMem, info.availMem, info.lowMemory, Build.SUPPORTED_64_BIT_ABIS.any { it == "arm64-v8a" || it == "x86_64" })
    }
    private fun file(model: LocalModel) = File(dir, model.file)
    fun installed(model: LocalModel): Boolean = file(model).isFile && file(model).length() == model.size
    fun installedIds(): Set<String> = ModelCatalog.all.filter { installed(it) }.map { it.id }.toSet()
    fun best(): LocalModel? {
        val cap = capacity()
        val loaded = ModelCatalog.all.firstOrNull { it.id == loadedId && installed(it) }
        if (engine != null && loaded != null && !cap.lowMemory) return loaded
        return ModelCatalog.best(cap, installedIds())
    }
    fun installed(): Boolean = installedIds().isNotEmpty()
    fun freeBytes() = dir.usableSpace
    fun cancelDownload() { downloadCancelled = true; activeConnection?.disconnect() }
    private fun digest(file: File): String {
        val sha = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input -> val buffer = ByteArray(262144); while (true) { val n = input.read(buffer); if (n < 0) break; sha.update(buffer, 0, n) } }
        return sha.digest().joinToString("") { "%02x".format(it) }
    }
    suspend fun download(model: LocalModel, progress: (Int) -> Unit) = withContext(Dispatchers.IO) {
        val target = file(model)
        if (installed(model)) { if (markers.getString(model.id, "") == model.sha || digest(target) == model.sha) { markers.edit().putString(model.id, model.sha).apply(); return@withContext }; target.delete() }
        require(dir.usableSpace > model.size + 200_000_000L) { "Libera espacio antes de continuar." }
        downloadCancelled = false
        val temp = File(dir, "${model.id}.part")
        temp.delete()
        val shaDigest = MessageDigest.getInstance("SHA-256")
        val conn = (URL(model.source).openConnection() as HttpURLConnection).apply { connectTimeout = 20_000; readTimeout = 30_000; instanceFollowRedirects = true }
        activeConnection = conn
        try {
            check(conn.responseCode == 200) { "No se pudo completar la descarga. Inténtalo de nuevo." }
            conn.inputStream.use { input -> temp.outputStream().use { output ->
                val buffer = ByteArray(262144); var total = 0L; var previous = -1
                while (true) { ensureActive(); if (downloadCancelled) throw InterruptedException("Descarga cancelada."); val n = input.read(buffer); if (n < 0) break; total += n; require(total <= model.size); shaDigest.update(buffer, 0, n); output.write(buffer,0,n); val p = (total*100/model.size).toInt(); if (p != previous) { previous=p; progress(p) } }
                require(total == model.size) { "La descarga está incompleta." }
            } }
            require(shaDigest.digest().joinToString(""){"%02x".format(it)} == model.sha) { "No se pudo verificar la descarga." }
            target.delete(); check(temp.renameTo(target)) { "No se pudo guardar la descarga." }; markers.edit().putString(model.id, model.sha).apply()
        } finally { activeConnection = null; conn.disconnect(); temp.delete() }
    }
    fun delete(model: LocalModel) { if (loadedId == model.id) close(); file(model).delete(); markers.edit().remove(model.id).apply() }
    private fun ensureEngine(model:LocalModel,gpu:Boolean) {
        val path = file(model)
        if(markers.getString(model.id, "") != model.sha) { require(digest(path) == model.sha) { "La descarga necesita repararse." }; markers.edit().putString(model.id,model.sha).apply() }
        if (engine != null && loadedId == model.id && loadedGpu == gpu) return
        engine?.close(); engine = null
        val e = Engine(EngineConfig(modelPath = path.absolutePath, backend = if (gpu) Backend.GPU() else Backend.CPU(threadCount = 2), maxNumTokens = model.contextTokens, cacheDir = context.cacheDir.absolutePath))
        try { e.initialize(); engine = e; loadedId = model.id; loadedGpu = gpu } catch (t: Throwable) { runCatching { e.close() }; throw t }
    }
    suspend fun answer(history: List<Turn>, gpu: Boolean, eco: Boolean, onChunk: (String) -> Unit): String = withContext(Dispatchers.IO) {
        val model = best() ?: error(if (installed()) "No hay suficiente memoria disponible. Cierra otras aplicaciones e inténtalo de nuevo." else "Prepara Nexus una vez cuando tengas conexión.")
        try { ensureEngine(model,gpu) } catch (failure: Throwable) { if (!gpu) throw failure; ensureEngine(model,false) }
        val last = history.last()
        val count = if(model.id == ModelCatalog.expanded.id) 6 else 4
        val trimmed = history.dropLast(1).takeLast(count).dropWhile { it.role == "assistant" }.map { if(it.role=="user") Message.user(it.text.take(320)) else Message.model(it.text.take(320)) }
        val cfg = ConversationConfig(systemInstruction = Contents.of("Eres Nexus, un asistente amable, útil y honesto. Responde en el idioma del usuario. Si no sabes algo, dilo."), initialMessages = trimmed, samplerConfig = SamplerConfig(topK=20,topP=0.9,temperature=0.6), automaticToolCalling=false,maxOutputToken=if(eco)128 else if(model.id==ModelCatalog.expanded.id)384 else 180,thinkingConfig=ThinkingConfig(enableThinking=false))
        val result = StringBuilder()
        engine!!.createConversation(cfg).use { c -> conversation=c; try { c.sendMessageAsync(last.text.take(1300)).collect { chunk -> ensureActive(); val text=chunk.toString(); if(text.isNotEmpty()){result.append(text);onChunk(result.toString())} } } finally { conversation=null } }
        result.toString().trim().ifBlank { error("No pude completar la respuesta.") }
    }
    fun stop() { runCatching { conversation?.cancelProcess() } }
    fun close() { stop(); runCatching { engine?.close() }; engine = null; loadedId = "" }
}
