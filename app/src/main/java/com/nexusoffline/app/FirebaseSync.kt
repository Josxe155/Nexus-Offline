package com.nexusoffline.app
import android.app.Activity
import android.content.Context
import androidx.credentials.CredentialManager
import androidx.credentials.GetCredentialRequest
import androidx.credentials.CustomCredential
import androidx.credentials.ClearCredentialStateRequest
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.GoogleAuthProvider
import org.json.JSONObject

/** Authentication only. This class has no database references and cannot upload chats. */
class FirebaseSync(context:Context) {
    private val cfg=runCatching{JSONObject(context.assets.open("firebase-config.json").bufferedReader().use{it.readText()})}.getOrDefault(JSONObject())
    val configured=cfg.has("apiKey")&&cfg.has("applicationId")&&cfg.has("projectId")
    private val clientId=cfg.optString("webClientId")
    val googleConfigured get()=clientId.endsWith(".apps.googleusercontent.com")
    private val app:FirebaseApp?=if(configured)runCatching{FirebaseApp.getInstance()}.getOrElse{FirebaseApp.initializeApp(context,FirebaseOptions.Builder().setApiKey(cfg.getString("apiKey")).setApplicationId(cfg.getString("applicationId")).setProjectId(cfg.getString("projectId")).build())}else null
    val auth:FirebaseAuth?=app?.let{FirebaseAuth.getInstance(it)}
    private var listener:FirebaseAuth.AuthStateListener?=null
    fun observe(cb:(String?,String?)->Unit){val a=auth?:return;listener=FirebaseAuth.AuthStateListener{fb->cb(fb.currentUser?.uid,fb.currentUser?.email)};a.addAuthStateListener(listener!!)}
    fun stopWatch(){listener?.let{auth?.removeAuthStateListener(it)};listener=null}
    fun login(email:String,password:String,register:Boolean,result:(String?)->Unit){val a=auth?:return result("No disponible");(if(register)a.createUserWithEmailAndPassword(email,password)else a.signInWithEmailAndPassword(email,password)).addOnCompleteListener{result(if(it.isSuccessful)null else "No se pudo iniciar sesión")}}
    suspend fun google(activity:Activity,result:(String?)->Unit){
        if(!googleConfigured){result("El acceso con Google aún no está habilitado.");return}
        val a=auth?:return result("No disponible")
        try{
            val option=GetSignInWithGoogleOption.Builder(clientId).build()
            val request=GetCredentialRequest.Builder().addCredentialOption(option).build()
            val credential=CredentialManager.create(activity).getCredential(activity,request).credential
            require(credential is CustomCredential&&credential.type==GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL)
            val token=GoogleIdTokenCredential.createFrom(credential.data).idToken
            a.signInWithCredential(GoogleAuthProvider.getCredential(token,null)).addOnCompleteListener{result(if(it.isSuccessful)null else "No se pudo acceder.")}
        }catch(_:androidx.credentials.exceptions.GetCredentialCancellationException){result("Inicio de sesión cancelado.")}
        catch(_:Exception){result("No se pudo iniciar sesión con Google.")}
    }
    suspend fun logout(activity:Activity){auth?.signOut();runCatching{CredentialManager.create(activity).clearCredentialState(ClearCredentialStateRequest())}}
}
