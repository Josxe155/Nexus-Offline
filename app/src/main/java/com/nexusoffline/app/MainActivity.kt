package com.nexusoffline.app

import android.Manifest
import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.app.Activity
import android.app.AlertDialog
import android.app.Dialog
import android.content.*
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.*
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import kotlinx.coroutines.*
import java.io.File

class MainActivity : Activity() {
    private val bgColor = Color.rgb(11, 15, 22)
    private val surface = Color.rgb(20, 28, 40)
    private val surfaceHigh = Color.rgb(29, 40, 55)
    private val border = Color.rgb(42, 56, 73)
    private val textColor = Color.rgb(242, 246, 251)
    private val muted = Color.rgb(163, 174, 190)
    private val accent = Color.rgb(130, 180, 255)
    private val darkAccent = Color.rgb(15, 28, 48)
    private val danger = Color.rgb(255, 137, 145)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private lateinit var local: LocalEngine
    private lateinit var vault: SecretVault
    private lateinit var store: ChatStore
    private lateinit var cloud: FirebaseSync
    private lateinit var prefs: SharedPreferences
    private var account: String? = null
    private var email: String? = null
    private var chats = mutableListOf<Chat>()
    private var active = ""
    private var busy = false
    private var downloading = false
    private var eco = true
    private var turbo = false
    private var sync = false
    private var allowConnections = false
    private var currentJob: Job? = null
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var recognizer: SpeechRecognizer? = null
    private var partial = ""
    private var typingAnimation: ObjectAnimator? = null
    private var lastScroll = 0L
    private var pendingUpdate: File? = null
    private var checkingUpdate = false
    private var progressPercent = 0
    private var progressLabel: TextView? = null
    private var partialText: TextView? = null
    private var historyList: LinearLayout? = null
    private lateinit var root: LinearLayout
    private lateinit var messages: LinearLayout
    private lateinit var transcript: ScrollView
    private lateinit var input: EditText
    private lateinit var send: ImageButton
    private lateinit var topTitle: TextView
    private var drawer: Dialog? = null

    private fun dp(n: Int) = (n * resources.displayMetrics.density + .5f).toInt()
    private fun shape(c: Int, radius: Int = 22, outline: Int? = null) = GradientDrawable().apply { setColor(c); cornerRadius = dp(radius).toFloat(); outline?.let { setStroke(dp(1), it) } }
    private fun ripple(c: Int, radius: Int = 22, outline: Int? = null) = RippleDrawable(ColorStateList.valueOf(Color.argb(32, 255, 255, 255)), shape(c, radius, outline), shape(Color.WHITE, radius))
    private fun label(s: String, size: Float = 16f, c: Int = textColor, bold: Boolean = false) = TextView(this).apply { text = s; textSize = size; setTextColor(c); setLineSpacing(dp(3).toFloat(), 1f); if (bold) setTypeface(null, Typeface.BOLD) }
    private fun col() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    private fun row() = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
    private fun lp(w: Int = -1, h: Int = -2) = LinearLayout.LayoutParams(w, h)
    private fun gap(parent: LinearLayout, n: Int) { parent.addView(View(this), lp(if (parent.orientation == LinearLayout.VERTICAL) 1 else dp(n), if (parent.orientation == LinearLayout.VERTICAL) dp(n) else 1)) }
    private fun icon(id: Int, title: String, colored: Boolean = false, background: Boolean = true, click: () -> Unit) = ImageButton(this).apply {
        setImageResource(id); imageTintList = ColorStateList.valueOf(if (colored) darkAccent else textColor)
        setPadding(dp(12), dp(12), dp(12), dp(12)); scaleType = ImageView.ScaleType.CENTER_INSIDE
        setBackground(if (background) ripple(if (colored) accent else surface, 20, if (colored) null else border) else ripple(Color.TRANSPARENT, 18))
        contentDescription = title; tooltipText = title; minimumWidth = dp(48); minimumHeight = dp(48); setOnClickListener { click() }
    }
    private fun action(s: String, primary: Boolean = false, click: () -> Unit) = TextView(this).apply {
        text = s; textSize = 15f; setTypeface(null, Typeface.BOLD); gravity = Gravity.CENTER; setTextColor(if (primary) darkAccent else textColor)
        setPadding(dp(15), dp(13), dp(15), dp(13)); minimumHeight = dp(48); background = ripple(if (primary) accent else surfaceHigh, 19, if (primary) null else border); isClickable = true; isFocusable = true; setOnClickListener { click() }
    }
    private fun entry(title: String, subtitle: String? = null, iconId: Int? = null, color: Int = textColor, click: () -> Unit): View = row().apply {
        background = ripple(surface, 17); setPadding(dp(14), dp(12), dp(12), dp(12)); minimumHeight = dp(58)
        if (iconId != null) { addView(ImageView(this@MainActivity).apply { setImageResource(iconId); imageTintList = ColorStateList.valueOf(color) }, lp(dp(24), dp(24))); gap(this, 12) }
        val words = col(); words.addView(label(title, 16f, color)); subtitle?.let { words.addView(label(it, 12f, muted)) }; addView(words, LinearLayout.LayoutParams(0, -2, 1f))
        addView(ImageView(this@MainActivity).apply { setImageResource(R.drawable.ic_chevron); imageTintList = ColorStateList.valueOf(muted) }, lp(dp(20), dp(20))); isClickable=true; isFocusable=true; setOnClickListener { click() }
    }
    private fun editField(hint: String, secret: Boolean = false) = EditText(this).apply { this.hint=hint; setTextColor(textColor); setHintTextColor(muted); textSize=16f; setPadding(dp(14),dp(12),dp(14),dp(12)); background=shape(surfaceHigh,16,border); inputType=if(secret)InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD else InputType.TYPE_CLASS_TEXT }
    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()
    private fun online(): Boolean { val cm=getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager; val caps=cm.getNetworkCapabilities(cm.activeNetwork)?:return false; return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)&&caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) }
    private fun configured() = IntelligenceRouter.onlineOrder.filter { !vault.read(it.name).isNullOrBlank() }.toSet()
    private fun keyScope() = account ?: "guest"
    private fun current(): Chat = chats.firstOrNull{it.id==active&&!it.deleted} ?: Chat().also{chats.add(0,it);active=it.id}
    private fun save(c: Chat? = null) { if(c!=null){chats.removeAll{it.id==c.id};chats.add(0,c); if(sync&&account!=null)cloud.write(account!!,c){toast("No se pudo sincronizar. Tu conversación sigue guardada.")}};store.save(keyScope(),chats) }
    private fun loadChats(){chats=store.load(keyScope()).toMutableList();active=chats.firstOrNull{!it.deleted}?.id?:Chat().also{chats.add(it)}.id;save()}

    override fun onCreate(state: Bundle?) {
        super.onCreate(state); WindowCompat.setDecorFitsSystemWindows(window,false); window.statusBarColor=bgColor; window.navigationBarColor=bgColor
        local=LocalEngine(this);vault=SecretVault(this);store=ChatStore(this);prefs=getSharedPreferences("settings",MODE_PRIVATE)
        eco=prefs.getBoolean("eco",true);turbo=prefs.getBoolean("gpu",false);sync=prefs.getBoolean("sync",false);allowConnections=prefs.getBoolean("allow_connections",false)
        cloud=FirebaseSync(this);account=cloud.auth?.currentUser?.uid;email=cloud.auth?.currentUser?.email;loadChats()
        state?.getString("active")?.takeIf{id->chats.any{it.id==id&&!it.deleted}}?.let{active=it};build(state?.getString("draft").orEmpty())
        cloud.observe{uid,mail-> if(uid!=account){if(busy){local.stop();currentJob?.cancel()};cloud.stopWatch();account=uid;email=mail;loadChats();render();if(sync&&uid!=null)startSync()}else email=mail}
        if(sync&&account!=null)startSync();tts=TextToSpeech(this){code->ttsReady=code==TextToSpeech.SUCCESS}
    }
    override fun onSaveInstanceState(out:Bundle){out.putString("active",active);if(::input.isInitialized)out.putString("draft",input.text.toString());super.onSaveInstanceState(out)}
    override fun onConfigurationChanged(newConfig:Configuration){super.onConfigurationChanged(newConfig);val draftText=if(::input.isInitialized)input.text.toString()else"";drawer?.dismiss();build(draftText)}
    override fun onResume(){super.onResume();val file=pendingUpdate;if(file!=null&&packageManager.canRequestPackageInstalls()){pendingUpdate=null;startActivity(Updates(this).install(file));return};if(online()&&::prefs.isInitialized&&System.currentTimeMillis()-prefs.getLong("last_update_check",0)>86400000L){prefs.edit().putLong("last_update_check",System.currentTimeMillis()).apply();checkUpdates(true)}}

    private fun build(draftText:String="") {
        typingAnimation?.cancel();historyList=null
        root=row().apply{setBackgroundColor(bgColor);gravity=Gravity.TOP};setContentView(root)
        ViewCompat.setOnApplyWindowInsetsListener(root){v,insets->val b=insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout());val ime=insets.getInsets(WindowInsetsCompat.Type.ime());v.setPadding(b.left,b.top,b.right,maxOf(b.bottom,ime.bottom));insets};ViewCompat.requestApplyInsets(root)
        val wide=resources.configuration.screenWidthDp>=720
        if(wide){root.addView(historyPanel(null,true),lp(dp(250),-1));root.addView(View(this).apply{setBackgroundColor(border)},lp(dp(1),-1))}
        val content=FrameLayout(this);root.addView(content,LinearLayout.LayoutParams(0,-1,1f))
        val page=col().apply{setPadding(dp(12),dp(7),dp(12),dp(10))}
        val widthDp=resources.configuration.screenWidthDp-(if(wide)250 else 0)
        content.addView(page,FrameLayout.LayoutParams(if(widthDp>820)dp(820)else -1,-1,Gravity.CENTER_HORIZONTAL))
        val header=row();if(!wide){header.addView(icon(R.drawable.ic_menu,"Conversaciones"){showDrawer()},lp(dp(48),dp(48)));gap(header,8)}
        val logo=ImageView(this).apply{setImageResource(R.drawable.nexus_mark);contentDescription="Nexus"};header.addView(logo,lp(dp(38),dp(38)));gap(header,9)
        val titles=col();topTitle=label("Nexus",21f,textColor,true).apply{maxLines=1;ellipsize=TextUtils.TruncateAt.END};titles.addView(topTitle);header.addView(titles,LinearLayout.LayoutParams(0,-2,1f))
        header.addView(icon(R.drawable.ic_plus,"Nueva conversación"){newConversation()},lp(dp(48),dp(48)));gap(header,5);header.addView(icon(R.drawable.ic_settings,"Configuración"){settings()},lp(dp(48),dp(48)));page.addView(header);gap(page,10)
        transcript=ScrollView(this).apply{setFillViewport(true);isVerticalScrollBarEnabled=false;clipToPadding=false};messages=col().apply{setPadding(dp(3),dp(6),dp(3),dp(14));clipToPadding=false};transcript.addView(messages,ViewGroup.LayoutParams(-1,-2));page.addView(transcript,LinearLayout.LayoutParams(-1,0,1f))
        val box=row().apply{background=shape(surface,26,border);setPadding(dp(5),dp(4),dp(5),dp(4));gravity=Gravity.BOTTOM}
        box.addView(icon(R.drawable.ic_mic,"Dictar mensaje",background=false){dictate()},lp(dp(48),dp(48)))
        input=EditText(this).apply{hint="Escribe lo que necesites…";setHintTextColor(muted);setTextColor(textColor);textSize=16f;background=null;setPadding(dp(5),dp(10),dp(5),dp(10));maxLines=6;minimumHeight=dp(48);inputType=InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE;imeOptions=EditorInfo.IME_ACTION_SEND;setText(draftText);setOnEditorActionListener{_,id,_->if(id==EditorInfo.IME_ACTION_SEND&&!busy){sendMessage();true}else false}}
        box.addView(input,LinearLayout.LayoutParams(0,-2,1f));send=icon(if(busy)R.drawable.ic_stop else R.drawable.ic_send,if(busy)"Detener respuesta" else "Enviar mensaje",true){if(busy){local.stop();currentJob?.cancel()}else sendMessage()};box.addView(send,lp(dp(48),dp(48)));page.addView(box);render(false)
    }
    private fun welcome():View=col().apply{
        gravity=Gravity.CENTER_HORIZONTAL;setPadding(dp(8),dp(12),dp(8),dp(14));val mark=ImageView(this@MainActivity).apply{setImageResource(R.drawable.nexus_mark);contentDescription="Logotipo de Nexus"};addView(mark,lp(dp(88),dp(88)));gap(this,18)
        addView(label("¿En qué te ayudo?",28f,textColor,true).apply{gravity=Gravity.CENTER});gap(this,8);addView(label("Ideas, preguntas y conversaciones.",15f,muted).apply{gravity=Gravity.CENTER});gap(this,24)
        if(!IntelligenceRouter.ready(online(),allowConnections,configured(),local.best()!=null)) {addView(action("Preparar Nexus",true){prepareDialog()},lp());gap(this,12)}
        listOf("Explícame un tema" to "Explícame un tema de ciencia de forma sencilla.","Ayúdame a escribir" to "Ayúdame a escribir un mensaje claro y amable.","Dame algunas ideas" to "Dame ideas interesantes para aprender algo nuevo.").forEach{(title,prompt)->addView(entry(title,null,R.drawable.ic_plus){input.setText(prompt);input.setSelection(input.text.length);input.requestFocus()});gap(this,7)}
    }
    private fun render(animate:Boolean=false){if(!::messages.isInitialized)return;typingAnimation?.cancel();partialText=null;messages.removeAllViews();val c=current();topTitle.text="Nexus";if(c.turns.isEmpty()&&!busy){messages.gravity=Gravity.CENTER_VERTICAL;messages.addView(welcome(),lp())}else{messages.gravity=Gravity.TOP;c.turns.forEachIndexed{i,t->addBubble(t,i==c.turns.lastIndex,animate&&i==c.turns.lastIndex)};if(busy)addTyping()};send.setImageResource(if(busy)R.drawable.ic_stop else R.drawable.ic_send);send.contentDescription=if(busy)"Detener respuesta" else "Enviar mensaje";historyList?.let{fillHistory(it,"")};scrollEnd()}
    private fun scrollEnd(){transcript.post{transcript.fullScroll(View.FOCUS_DOWN)}}
    private fun animateIn(v:View){v.alpha=0f;v.translationY=dp(7).toFloat();v.animate().alpha(1f).translationY(0f).setDuration(170).start()}
    private fun addBubble(t:Turn,last:Boolean,animate:Boolean){val fromUser=t.role=="user";val block=col();val params=lp().apply{setMargins(if(fromUser)dp(32)else dp(2),dp(4),if(fromUser)0 else dp(8),dp(12))};if(fromUser){block.background=shape(surfaceHigh,24);block.setPadding(dp(15),dp(11),dp(14),dp(11))}else{val heading=row();heading.addView(ImageView(this).apply{setImageResource(R.drawable.nexus_mark)},lp(dp(25),dp(25)));gap(heading,8);heading.addView(label("Nexus",13f,muted,true));block.addView(heading);gap(block,9);block.setPadding(dp(2),dp(3),dp(2),dp(3))};val body=label(t.text,16f).apply{setTextIsSelectable(true)};block.addView(body,lp());if(!fromUser&&!busy){gap(block,7);val bar=row();bar.addView(icon(R.drawable.ic_copy,"Copiar respuesta",background=false){copy(t.text)},lp(dp(44),dp(44)));bar.addView(icon(R.drawable.ic_speaker,"Escuchar respuesta",background=false){speak(t.text)},lp(dp(44),dp(44)));if(last)bar.addView(icon(R.drawable.ic_refresh,"Volver a responder",background=false){regenerate()},lp(dp(44),dp(44)));bar.addView(icon(R.drawable.ic_share,"Compartir respuesta",background=false){share(t.text)},lp(dp(44),dp(44)));block.addView(bar)};block.setOnLongClickListener{copy(t.text);true};messages.addView(block,params);if(animate)animateIn(block)}
    private fun addTyping(){val block=col().apply{setPadding(dp(4),dp(9),dp(4),dp(13))};val heading=row();heading.addView(ImageView(this).apply{setImageResource(R.drawable.nexus_mark)},lp(dp(26),dp(26)));gap(heading,8);heading.addView(label("Nexus",13f,muted,true));block.addView(heading);gap(block,9);val body=label(partial.ifBlank{"●   ●   ●"},16f,if(partial.isBlank())muted else textColor);block.addView(body);partialText=body;messages.addView(block);if(partial.isBlank()){typingAnimation=ObjectAnimator.ofFloat(body,"alpha",.35f,1f).apply{duration=650;repeatCount=ValueAnimator.INFINITE;repeatMode=ValueAnimator.REVERSE;start()}}}
    private fun updatePartial(s:String){if(!busy)return;partial=s;typingAnimation?.cancel();partialText?.apply{alpha=1f;setTextColor(textColor);text=s};if(System.currentTimeMillis()-lastScroll>120){lastScroll=System.currentTimeMillis();scrollEnd()}}
    private fun copy(s:String){(getSystemService(CLIPBOARD_SERVICE) as android.content.ClipboardManager).setPrimaryClip(ClipData.newPlainText("Nexus",s));toast("Copiado")}
    private fun share(s:String){startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT,s),"Compartir"))}
    private fun hideKeyboard(){(getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager).hideSoftInputFromWindow(input.windowToken,0)}

    private fun sendMessage(){if(busy)return;val prompt=input.text.toString().trim();if(prompt.isBlank())return;if(!IntelligenceRouter.ready(online(),allowConnections,configured(),local.best()!=null)){prepareDialog();return};val old=current();val next=old.copy(title=if(old.turns.isEmpty())prompt.take(54)else old.title,turns=old.turns+Turn("user",prompt),updatedAt=System.currentTimeMillis());save(next);input.text.clear();hideKeyboard();answer(next)}
    private fun regenerate(){if(busy)return;val c=current();if(c.turns.lastOrNull()?.role!="assistant")return;val n=c.copy(turns=c.turns.dropLast(1),updatedAt=System.currentTimeMillis());if(n.turns.lastOrNull()?.role!="user")return;if(!IntelligenceRouter.ready(online(),allowConnections,configured(),local.best()!=null)){prepareDialog();return};save(n);answer(n)}
    private fun answer(next:Chat){busy=true;partial="";render(true);val origin=keyScope();currentJob=scope.launch{try{
        var answer:String?=null;var streamed=false;val plan=IntelligenceRouter.plan(online(),allowConnections,configured(),local.best()!=null)
        for(engine in plan){ensureActive();if(engine!=Provider.LOCAL&&!online())continue;try{if(engine==Provider.LOCAL){answer=local.answer(next.turns,turbo,eco){chunk->scope.launch{if(active==next.id&&keyScope()==origin&&busy)updatePartial(chunk)}};streamed=true}else{val key=vault.read(engine.name)?:continue;answer=withContext(Dispatchers.IO){CloudProviders.request(engine,engine.model,key,next.turns)}};if(!answer.isNullOrBlank())break}catch(cancel:CancellationException){throw cancel}catch(_:Throwable){/* automatic fallback, no service names or errors shown */}}
        val result=answer?:error("No pude completar la respuesta.");if(!streamed){val step=maxOf(7,result.length/65);for(n in step..result.length step step){ensureActive();updatePartial(result.take(n));delay(12)};updatePartial(result)}
        if(keyScope()==origin)save(next.copy(turns=next.turns+Turn("assistant",result,"Nexus"),updatedAt=System.currentTimeMillis()))
    }catch(_:CancellationException){if(keyScope()==origin&&partial.isNotBlank())save(next.copy(turns=next.turns+Turn("assistant",partial,"Nexus"),updatedAt=System.currentTimeMillis()))}catch(_:Throwable){if(keyScope()==origin&&partial.isNotBlank())save(next.copy(turns=next.turns+Turn("assistant",partial,"Nexus"),updatedAt=System.currentTimeMillis()));toast("No pude completar la respuesta. Inténtalo de nuevo.")}finally{busy=false;partial="";render(true)}}}
    private fun newConversation(){if(busy){toast("Detén la respuesta antes de cambiar de conversación.");return};val c=Chat();chats.add(0,c);active=c.id;save();drawer?.dismiss();render(true)}
    private fun selectChat(id:String, dialog:Dialog?){if(busy){toast("Termina la respuesta primero.");return};active=id;dialog?.dismiss();render(false)}
    private fun showDrawer(){drawer?.dismiss();val dialog=Dialog(this);drawer=dialog;dialog.setContentView(historyPanel(dialog,false));dialog.window?.apply{setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT));setGravity(Gravity.START or Gravity.TOP);addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);setDimAmount(.55f)};dialog.show();dialog.window?.setLayout(minOf(dp(330),resources.displayMetrics.widthPixels-dp(48)),-1);dialog.window?.decorView?.let{it.translationX=-dp(100).toFloat();it.animate().translationX(0f).setDuration(180).start()};dialog.setOnDismissListener{if(drawer===dialog)drawer=null}}
    private fun historyPanel(dialog:Dialog?,persistent:Boolean):View=col().apply{setBackgroundColor(surface);setPadding(dp(15),dp(18),dp(15),dp(12));val header=row();header.addView(ImageView(this@MainActivity).apply{setImageResource(R.drawable.nexus_mark)},lp(dp(40),dp(40)));gap(header,9);header.addView(label("Nexus",21f,textColor,true),LinearLayout.LayoutParams(0,-2,1f));if(!persistent)header.addView(icon(R.drawable.ic_close,"Cerrar menú",background=false){dialog?.dismiss()},lp(dp(48),dp(48)));addView(header);gap(this,18);addView(action("Nueva conversación",true){newConversation();dialog?.dismiss()});gap(this,12);val search=editField("Buscar conversaciones").apply{maxLines=1;setSingleLine(true)};addView(search,lp());gap(this,12);addView(label("Conversaciones",12f,muted,true));gap(this,7);val list=col();val sc=ScrollView(this@MainActivity).apply{addView(list)};addView(sc,LinearLayout.LayoutParams(-1,0,1f));if(persistent)historyList=list;fillHistory(list,"",dialog);search.addTextChangedListener(object:TextWatcher{override fun beforeTextChanged(s:CharSequence?,start:Int,count:Int,after:Int){};override fun onTextChanged(s:CharSequence?,start:Int,before:Int,count:Int){fillHistory(list,s.toString(),dialog)};override fun afterTextChanged(s:Editable?){}});gap(this,8);addView(entry("Configuración",null,R.drawable.ic_settings){dialog?.dismiss();settings()});gap(this,5);addView(entry(email?:"Mi cuenta",null,R.drawable.ic_person){dialog?.dismiss();accountDialog()})}
    private fun fillHistory(list:LinearLayout,query:String,dialog:Dialog?=null){list.removeAllViews();chats.filter{!it.deleted&&(query.isBlank()||it.title.contains(query,true)||it.turns.any{t->t.text.contains(query,true)})}.sortedByDescending{it.updatedAt}.forEach{c->val item=row().apply{background=ripple(if(c.id==active)surfaceHigh else surface,15);setPadding(dp(10),dp(3),dp(2),dp(3));minimumHeight=dp(47)};val title=label(c.title,14f).apply{maxLines=1;ellipsize=TextUtils.TruncateAt.END;setOnClickListener{selectChat(c.id,dialog)};isClickable=true;isFocusable=true;setPadding(0,dp(12),0,dp(12))};item.addView(title,LinearLayout.LayoutParams(0,-2,1f));item.addView(icon(R.drawable.ic_more,"Opciones de conversación",background=false){chatOptions(c,dialog)},lp(dp(40),dp(44)));item.setOnClickListener{selectChat(c.id,dialog)};list.addView(item);gap(list,3)}}
    private fun chatOptions(c:Chat,dialog:Dialog?){AlertDialog.Builder(this).setTitle(c.title).setItems(arrayOf("Cambiar nombre","Compartir conversación","Eliminar conversación")){_,i->when(i){0->{if(busy)return@setItems;val edit=editField("Nombre").apply{setText(c.title)};AlertDialog.Builder(this).setTitle("Cambiar nombre").setView(edit).setNegativeButton("Cancelar",null).setPositiveButton("Guardar"){_,_->val name=edit.text.toString().trim().take(120);if(name.isNotBlank()){save(c.copy(title=name,updatedAt=System.currentTimeMillis()));dialog?.dismiss();render()}}.show()};1->share(c.turns.joinToString("\n\n"){(if(it.role=="user")"Tú"else "Nexus")+": "+it.text});2->{if(busy)return@setItems;AlertDialog.Builder(this).setMessage("¿Eliminar esta conversación?").setNegativeButton("Cancelar",null).setPositiveButton("Eliminar"){_,_->save(c.copy(deleted=true,turns=emptyList(),updatedAt=System.currentTimeMillis()));if(active==c.id)newConversation()else{dialog?.dismiss();render()}}.show()}}}.show()}

    private fun settings(){val dialog=Dialog(this);val base=col().apply{background=shape(surface,28);setPadding(dp(15),dp(13),dp(15),dp(15))};val head=row();head.addView(icon(R.drawable.ic_back,"Volver",background=false){dialog.dismiss()},lp(dp(48),dp(48)));head.addView(label("Configuración",21f,textColor,true).apply{gravity=Gravity.CENTER},LinearLayout.LayoutParams(0,-2,1f));head.addView(View(this),lp(dp(48),dp(48)));base.addView(head);gap(base,8);val scroll=ScrollView(this);val body=col();scroll.addView(body);base.addView(scroll,LinearLayout.LayoutParams(-1,0,1f))
        fun section(s:String){gap(body,12);body.addView(label(s,12f,muted,true).apply{setPadding(dp(10),0,0,dp(5))})}
        section("CUENTA");body.addView(entry(email?:"Iniciar sesión",if(account==null)"Tu espacio personal" else "Administrar cuenta",R.drawable.ic_person){accountDialog()});gap(body,5);body.addView(toggle("Sincronizar conversaciones",sync,cloud.configured&&account!=null){v->sync=v;prefs.edit().putBoolean("sync",v).apply();if(v&&account!=null)startSync()else cloud.stopWatch()})
        section("PERSONALIZACIÓN");body.addView(toggle("Ahorro de batería",eco,true){v->eco=v;prefs.edit().putBoolean("eco",v).apply()});gap(body,5);body.addView(toggle("Priorizar rendimiento",turbo,true){v->turbo=v;prefs.edit().putBoolean("gpu",v).apply()});gap(body,5);body.addView(entry("Preparar Nexus",if(local.installed())"Contenido disponible" else "Descarga inicial necesaria",R.drawable.ic_download){prepareDialog()});gap(body,5);body.addView(entry("Almacenamiento",null,R.drawable.ic_download){storageDialog()})
        section("PRIVACIDAD");body.addView(toggle("Mejorar respuestas con conexiones",allowConnections,true){v->if(v&&!allowConnections){AlertDialog.Builder(this).setTitle("Conexiones externas").setMessage("Si lo activas, Nexus podrá enviar tu pregunta y contexto de conversación a los servicios que configures. Si una conexión falla, probará otra que hayas configurado. Puedes desactivarlo en cualquier momento.").setNegativeButton("Cancelar"){_,_->dialog.dismiss();settings()}.setPositiveButton("Permitir"){_,_->allowConnections=true;prefs.edit().putBoolean("allow_connections",true).apply()}.show()}else{allowConnections=v;prefs.edit().putBoolean("allow_connections",v).apply()}});gap(body,5);body.addView(entry("Administrar conexiones", "${configured().size} de 3 configuradas",R.drawable.ic_lock){connections()});gap(body,5);body.addView(label("Las claves se guardan cifradas en este dispositivo. Puedes usar Nexus sin configurar conexiones.",12f,muted).apply{setPadding(dp(10),dp(6),dp(10),0)})
        section("APLICACIÓN");body.addView(entry("Buscar actualizaciones",null,R.drawable.ic_refresh){checkUpdates()});gap(body,5);body.addView(entry("Acerca de Nexus", "Versión ${packageManager.getPackageInfo(packageName,0).versionName}",R.drawable.ic_person){about()});gap(body,14)
        dialog.setContentView(base);dialog.window?.apply{setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT));setDimAmount(.6f);addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)};dialog.show();dialog.window?.setLayout(minOf(resources.displayMetrics.widthPixels-dp(26),dp(570)),minOf(resources.displayMetrics.heightPixels-dp(80),dp(720)));base.translationY=dp(25).toFloat();base.alpha=0f;base.animate().translationY(0f).alpha(1f).setDuration(180).start()}
    private fun toggle(title:String,value:Boolean,enabled:Boolean,change:(Boolean)->Unit):View=row().apply{background=shape(surfaceHigh,17);setPadding(dp(14),dp(8),dp(14),dp(8));minimumHeight=dp(58);addView(label(title,15f,if(enabled)textColor else muted),LinearLayout.LayoutParams(0,-2,1f));addView(Switch(this@MainActivity).apply{isChecked=value;isEnabled=enabled;thumbTintList=ColorStateList.valueOf(accent);setOnCheckedChangeListener{_,v->change(v)}})}
    private fun connections(){val body=col().apply{setPadding(dp(16),dp(8),dp(16),dp(8));addView(label("Configura tus conexiones personales. Consulta la guía de Nexus si necesitas saber qué clave corresponde a cada espacio.",14f,muted));gap(this,11);IntelligenceRouter.onlineOrder.forEach{p->addView(entry(p.label,if(vault.read(p.name).isNullOrBlank())"Sin configurar" else "Configurada",R.drawable.ic_lock){connectionKey(p)});gap(this,5)};addView(action("Abrir guía"){startActivity(Intent(Intent.ACTION_VIEW,Uri.parse("https://github.com/Josxe155/Nexus-Offline#conexiones")))})};AlertDialog.Builder(this).setTitle("Conexiones").setView(body).setPositiveButton("Cerrar",null).show()}
    private fun connectionKey(p:Provider){val body=col().apply{setPadding(dp(16),dp(8),dp(16),dp(12))};val key=editField("Clave personal",true);body.addView(label("La clave queda cifrada en este dispositivo. No se harán pagos ni se cambiará tu plan desde la aplicación.",14f,muted));gap(body,8);body.addView(key);AlertDialog.Builder(this).setTitle(p.label).setView(body).setNegativeButton("Cancelar",null).setNeutralButton("Quitar"){_,_->vault.save(p.name,"");toast("Conexión eliminada")}.setPositiveButton("Guardar"){_,_->runCatching{if(key.text.toString().isNotBlank())vault.save(p.name,key.text.toString().trim())}.onSuccess{toast("Guardado");if(!allowConnections)AlertDialog.Builder(this).setTitle("¿Usar tus conexiones?").setMessage("Se enviarán tus preguntas y parte del historial a las conexiones configuradas cuando haya Internet. Puedes desactivarlo cuando quieras.").setNegativeButton("Ahora no",null).setPositiveButton("Permitir"){_,_->allowConnections=true;prefs.edit().putBoolean("allow_connections",true).apply()}.show();render()}.onFailure{toast("No se pudo guardar la configuración.")}}.show()}
    private fun prepareDialog(){if(downloading){AlertDialog.Builder(this).setTitle("Preparando Nexus").setMessage("La descarga está en curso: $progressPercent %").setNegativeButton("Continuar",null).setPositiveButton("Cancelar descarga"){_,_->local.cancelDownload()}.show();return};val cap=local.capacity();val body=col().apply{setPadding(dp(14),dp(7),dp(14),dp(14));addView(label("Prepara Nexus una vez para seguir conversando cuando no haya conexión.",14f,muted));gap(this,12);if(!cap.compactSupported){addView(label("Este dispositivo puede usar las conexiones configuradas. Para preparar el contenido se necesita un equipo de 64 bits con suficiente memoria.",14f,muted))}else{ModelCatalog.all.forEach{m->val supported=m.id==ModelCatalog.compact.id||cap.expandedSupported;val installed=local.installed(m);val sub=if(installed)"Descarga completada"else if(!supported)"Requiere más memoria"else"${m.size/1_000_000} MB · descarga única";addView(entry(m.title,sub,R.drawable.ic_download){if(!supported){toast("Este contenido requiere un equipo con más memoria.")}else if(installed){toast("Nexus está preparado.")}else confirmDownload(m)});gap(this,5)}};addView(action("Configurar conexiones"){connections()});gap(this,5)};AlertDialog.Builder(this).setTitle("Preparar Nexus").setView(body).setPositiveButton("Cerrar",null).show()}
    private fun confirmDownload(m:LocalModel){if(!online()){toast("Necesitas conexión para preparar Nexus por primera vez.");return};AlertDialog.Builder(this).setTitle("Preparar ${m.title.lowercase()}").setMessage("Descarga de ${m.size/1_000_000} MB. Recomendamos usar Wi-Fi. Solo se guardará después de verificar su integridad.").setNegativeButton("Cancelar",null).setPositiveButton("Descargar"){_,_->performDownload(m)}.show()}
    private fun performDownload(m:LocalModel){downloading=true;progressPercent=0;val body=col().apply{setPadding(dp(18),dp(14),dp(18),dp(14))};val info=label("Preparando Nexus… 0 %",14f);val bar=ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal).apply{max=100;progressTintList=ColorStateList.valueOf(accent)};body.addView(info);gap(body,10);body.addView(bar,lp(-1,dp(10)));progressLabel=info;val dialog=AlertDialog.Builder(this).setTitle("Preparando Nexus").setView(body).setNegativeButton("Cancelar"){_,_->local.cancelDownload()}.setCancelable(false).create();dialog.show();scope.launch{try{local.download(m){p->runOnUiThread{progressPercent=p;info.text="Preparando Nexus… $p %";bar.progress=p}};toast("Nexus está preparado.")}catch(_:Throwable){toast(if(progressPercent==100)"No se pudo verificar la descarga." else "Descarga interrumpida. Puedes intentarlo de nuevo.")}finally{downloading=false;progressLabel=null;dialog.dismiss();render()}}}
    private fun storageDialog(){val body=col().apply{setPadding(dp(16),dp(9),dp(16),dp(9));ModelCatalog.all.forEach{m->if(local.installed(m)){addView(entry(m.title,"${m.size/1_000_000} MB",R.drawable.ic_download,danger){if(busy){toast("Detén la respuesta primero.");return@entry};AlertDialog.Builder(this@MainActivity).setMessage("¿Eliminar esta descarga? Podrás descargarla de nuevo.").setNegativeButton("Cancelar",null).setPositiveButton("Eliminar"){_,_->local.delete(m);toast("Descarga eliminada");render()}.show()})}};if(!local.installed())addView(label("Todavía no hay contenido descargado.",14f,muted))};AlertDialog.Builder(this).setTitle("Almacenamiento").setView(body).setPositiveButton("Cerrar",null).show()}
    private fun accountDialog(){if(!cloud.configured){toast("La cuenta no está disponible todavía.");return};if(account!=null){AlertDialog.Builder(this).setTitle(email?:"Mi cuenta").setMessage("Tu sesión se conserva en este dispositivo. Tus conversaciones personales se guardan por separado.").setPositiveButton("Cerrar sesión"){_,_->cloud.logout()}.setNegativeButton("Cerrar",null).show();return};if(!online()){toast("Para iniciar sesión por primera vez necesitas conexión.");return};val body=col().apply{setPadding(dp(16),dp(8),dp(16),dp(8))};val mail=editField("Correo electrónico").apply{inputType=InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS};val pass=editField("Contraseña",true);body.addView(mail);gap(body,9);body.addView(pass);fun auth(register:Boolean){if(mail.text.isBlank()||pass.text.isBlank()){toast("Completa el correo y la contraseña.");return};cloud.login(mail.text.toString().trim(),pass.text.toString(),register){err->toast(if(err==null)"Sesión iniciada"else"No se pudo acceder. Revisa tus datos.")}};AlertDialog.Builder(this).setTitle("Tu cuenta Nexus").setView(body).setNeutralButton("Crear cuenta"){_,_->auth(true)}.setPositiveButton("Iniciar sesión"){_,_->auth(false)}.setNegativeButton("Cancelar",null).show()}
    private fun startSync(){
        val uid=account?:return;var initialServerSnapshot=false
        cloud.watch(uid,{remote,server->if(account==uid&&sync){
            val before=chats.toList();val merged=mergeChats(before,remote)
            if(merged!=before){chats=merged.toMutableList();save();if(!busy)render()}
            if(server&&!initialServerSnapshot){initialServerSnapshot=true;val byId=remote.associateBy{it.id}
                before.filter{c->byId[c.id]?.let{c.updatedAt>it.updatedAt}?:true}.forEach{cloud.write(uid,it){toast("No se pudo sincronizar. Tus conversaciones siguen guardadas.")}}
            }
        }},{toast("Sincronización no disponible por ahora.")})
    }
    private fun about(){val body=col().apply{gravity=Gravity.CENTER_HORIZONTAL;setPadding(dp(16),dp(15),dp(16),dp(20));addView(ImageView(this@MainActivity).apply{setImageResource(R.drawable.nexus_mark)},lp(dp(90),dp(90)));gap(this,12);addView(label("Nexus",26f,textColor,true));gap(this,8);addView(label("Tu asistente personal",15f,muted));gap(this,12);addView(action("Documentación y licencias"){startActivity(Intent(Intent.ACTION_VIEW,Uri.parse("https://github.com/Josxe155/Nexus-Offline")))})};AlertDialog.Builder(this).setView(body).setPositiveButton("Cerrar",null).show()}
    private fun dictate(){if(Build.VERSION.SDK_INT<31){toast("El dictado integrado requiere una versión más reciente de Android. Puedes usar el dictado de tu teclado.");return};if(checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED){requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO),12);return};if(!SpeechRecognizer.isOnDeviceRecognitionAvailable(this)){toast("El dictado del dispositivo no está disponible. Puedes escribir o usar tu teclado.");return};recognizer?.destroy();recognizer=SpeechRecognizer.createOnDeviceSpeechRecognizer(this).apply{setRecognitionListener(object:RecognitionListener{override fun onReadyForSpeech(p:Bundle?){toast("Escuchando…")};override fun onBeginningOfSpeech(){};override fun onRmsChanged(v:Float){};override fun onBufferReceived(b:ByteArray?){};override fun onEndOfSpeech(){};override fun onError(e:Int){toast("No se pudo entender la voz.")};override fun onResults(b:Bundle?){input.append(b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?:"")};override fun onPartialResults(b:Bundle?){};override fun onEvent(e:Int,b:Bundle?){} });startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,RecognizerIntent.LANGUAGE_MODEL_FREE_FORM).putExtra(RecognizerIntent.EXTRA_LANGUAGE,"es-EC").putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE,true))}}
    override fun onRequestPermissionsResult(requestCode:Int,permissions:Array<out String>,grantResults:IntArray){super.onRequestPermissionsResult(requestCode,permissions,grantResults);if(requestCode==12&&grantResults.firstOrNull()==PackageManager.PERMISSION_GRANTED)dictate()}
    private fun speak(s:String){if(!ttsReady){toast("La voz todavía no está disponible.");return};val voice=tts?.voices?.firstOrNull{!it.isNetworkConnectionRequired&&it.locale.language=="es"};if(voice==null){toast("Instala una voz en español en los ajustes del dispositivo.");return};tts?.voice=voice;tts?.speak(s.take(3800),TextToSpeech.QUEUE_FLUSH,null,"nexus-reply")}
    private fun checkUpdates(quiet:Boolean=false){if(checkingUpdate)return;if(!online()){if(!quiet)toast("Conéctate para buscar actualizaciones.");return};checkingUpdate=true;scope.launch{try{val update=withContext(Dispatchers.IO){Updates(this@MainActivity).check()};if(update==null){if(!quiet)toast("Tu aplicación está actualizada.");return@launch};AlertDialog.Builder(this@MainActivity).setTitle("Nueva versión disponible").setMessage("Descarga ${update.bytes/1024/1024} MB. Se verificará antes de que Android confirme instalarla.").setNegativeButton("Más tarde",null).setPositiveButton("Descargar"){_,_->scope.launch{try{val file=withContext(Dispatchers.IO){Updates(this@MainActivity).download(update)};if(!packageManager.canRequestPackageInstalls()){pendingUpdate=file;startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,Uri.parse("package:$packageName")));toast("Autoriza la instalación y vuelve a Nexus.")}else startActivity(Updates(this@MainActivity).install(file))}catch(_:Throwable){toast("No se pudo instalar la actualización.")}}}.show()}catch(_:Throwable){if(!quiet)toast("No se pudo comprobar la actualización.")}finally{checkingUpdate=false}}}
    override fun onDestroy(){typingAnimation?.cancel();recognizer?.destroy();tts?.shutdown();local.cancelDownload();local.stop();val job=currentJob;scope.cancel();if(job?.isActive==true)job.invokeOnCompletion{local.close()}else local.close();cloud.stopWatch();super.onDestroy()}
}
