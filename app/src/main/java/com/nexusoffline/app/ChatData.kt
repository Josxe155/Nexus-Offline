package com.nexusoffline.app
import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

data class Turn(val role:String,val text:String,val source:String="")
data class Chat(val id:String=UUID.randomUUID().toString(),val title:String="Nueva conversación",val turns:List<Turn> = emptyList(),val updatedAt:Long=System.currentTimeMillis(),val deleted:Boolean=false){
    fun json()=JSONObject().put("id",id).put("title",title).put("messages",JSONArray().apply{turns.forEach{put(JSONObject().put("role",it.role).put("text",it.text).put("source",it.source))}}).put("updatedAt",updatedAt).put("deleted",deleted)
    fun map()=mapOf("id" to id,"title" to title,"messages" to turns.map{mapOf("role" to it.role,"text" to it.text,"source" to it.source)},"updatedAt" to updatedAt,"deleted" to deleted)
    companion object { fun read(j:JSONObject):Chat {val messages=j.optJSONArray("messages")?:JSONArray(); return Chat(j.getString("id"),j.optString("title","Nueva conversación"),(0 until messages.length()).mapNotNull{val m=messages.optJSONObject(it)?:return@mapNotNull null; val role=m.optString("role"); if(role !in listOf("user","assistant"))null else Turn(role,m.optString("text"),m.optString("source"))},j.optLong("updatedAt"),j.optBoolean("deleted"))} }
}
class ChatStore(context:Context){
    private val prefs=context.getSharedPreferences("chat_store",Context.MODE_PRIVATE)
    private val encrypted=EncryptedChats(context)
    fun load(scope:String):List<Chat>{
        val oldKey="chats_$scope"
        val old=prefs.getString(oldKey,null)
        val raw=encrypted.read(oldKey)?:old?:"[]"
        if(old!=null&&encrypted.write(oldKey,raw))prefs.edit().remove(oldKey).commit()
        return runCatching{val a=JSONArray(raw);(0 until a.length()).map{Chat.read(a.getJSONObject(it))}}.getOrDefault(emptyList())
    }
    fun save(scope:String,chats:List<Chat>){
        val raw=JSONArray().apply{chats.forEach{put(it.json())}}.toString()
        val key="chats_$scope"
        check(encrypted.write(key,raw)){"No se pudo guardar la conversación de forma privada."}
        prefs.edit().remove(key).commit()
    }
}

fun mergeChats(local:List<Chat>,remote:List<Chat>):List<Chat>{val map=local.associateBy{it.id}.toMutableMap();remote.forEach{val old=map[it.id];if(old==null||it.updatedAt>old.updatedAt||(it.updatedAt==old.updatedAt&&it.deleted))map[it.id]=it};return map.values.sortedByDescending{it.updatedAt}}
