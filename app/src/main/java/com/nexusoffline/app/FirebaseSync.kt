package com.nexusoffline.app
import android.content.Context
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.MetadataChanges
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.database.ServerValue
import org.json.JSONObject

class FirebaseSync(context:Context){private val cfg=runCatching{JSONObject(context.assets.open("firebase-config.json").bufferedReader().use{it.readText()})}.getOrDefault(JSONObject());val configured=cfg.has("apiKey")&&cfg.has("applicationId")&&cfg.has("projectId");val app:FirebaseApp?=if(configured)runCatching{FirebaseApp.getInstance()}.getOrElse{FirebaseApp.initializeApp(context,FirebaseOptions.Builder().setApiKey(cfg.getString("apiKey")).setApplicationId(cfg.getString("applicationId")).setProjectId(cfg.getString("projectId")).apply{cfg.optString("databaseUrl").takeIf{it.isNotBlank()}?.let{setDatabaseUrl(it)}}.build())}else null;val auth:FirebaseAuth?=app?.let{FirebaseAuth.getInstance(it)};private val db=app?.let{FirebaseFirestore.getInstance(it)};private val rt=if(app!=null&&cfg.optString("databaseUrl").isNotBlank())FirebaseDatabase.getInstance(app,cfg.getString("databaseUrl")) else null;private var listener:ListenerRegistration?=null;private var presenceUid:String?=null;
 fun observe(cb:(String?,String?)->Unit){auth?.addAuthStateListener{a->val u=a.currentUser;cb(u?.uid,u?.email);if(u!=null)presence(u.uid)}}
 fun login(email:String,password:String,register:Boolean,result:(String?)->Unit){val a=auth?:return result("Firebase pendiente de configurar.");(if(register)a.createUserWithEmailAndPassword(email,password)else a.signInWithEmailAndPassword(email,password)).addOnCompleteListener{result(if(it.isSuccessful)null else it.exception?.message?:"No se pudo autenticar.")}}
 fun logout(){listener?.remove();listener=null;presenceUid?.let{rt?.getReference("presence/$it")?.setValue(mapOf("state" to "offline","updatedAt" to ServerValue.TIMESTAMP))};presenceUid=null;auth?.signOut()}
 private fun presence(uid:String){if(presenceUid==uid)return;presenceUid=uid;val ref=rt?.getReference("presence/$uid")?:return;ref.onDisconnect().setValue(mapOf("state" to "offline","updatedAt" to ServerValue.TIMESTAMP));ref.setValue(mapOf("state" to "online","updatedAt" to ServerValue.TIMESTAMP))}
 fun watch(uid:String,callback:(List<Chat>,Boolean)->Unit,error:(String)->Unit){listener?.remove();listener=db?.collection("users")?.document(uid)?.collection("chats")?.addSnapshotListener(MetadataChanges.INCLUDE){snapshot,err->if(err!=null){error("Sincronización no disponible.");return@addSnapshotListener};callback(snapshot?.documents?.mapNotNull{d->runCatching{Chat.read(JSONObject(d.data?:emptyMap<String,Any>()))}.getOrNull()}?:emptyList(),snapshot?.metadata?.isFromCache==false)}}
 fun write(uid:String,chat:Chat,error:(String)->Unit){val safe=chat.copy(turns=chat.turns.takeLast(80).map{it.copy(text=it.text.take(8000))});db?.collection("users")?.document(uid)?.collection("chats")?.document(safe.id)?.set(safe.map())?.addOnFailureListener{error("No se pudo sincronizar; el chat sigue en tu dispositivo.")}}
 fun stopWatch(){listener?.remove();listener=null}
}
