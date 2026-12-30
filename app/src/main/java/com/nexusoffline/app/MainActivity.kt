package com.nexusoffline.app

import android.Manifest
import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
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
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.core.content.ContextCompat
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
    private val bgColor = Color.rgb(0, 0, 0)
    private val surface = Color.rgb(30, 30, 30)
    private val surfaceHigh = Color.rgb(45, 45, 45)
    private val border = Color.rgb(65, 65, 65)
    private val textColor = Color.rgb(248, 248, 248)
    private val muted = Color.rgb(174, 174, 174)
    private val accent = Color.rgb(248, 248, 248)
    private val darkAccent = Color.rgb(12, 12, 12)
    private val danger = Color.rgb(255, 137, 145)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private lateinit var local: LocalEngine
    private lateinit var store: ChatStore
    private lateinit var cloud: FirebaseSync
    private lateinit var prefs: SharedPreferences
    private var account: String? = null
    private var email: String? = null
    private var chats = mutableListOf<Chat>()
    private var active = ""
    private var busy = false
    private var currentJob: Job? = null
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var recorder: LocalRecorder? = null
    private var imageBytes: ByteArray? = null
    private var recording = false
    private var imagePending = false
    private var partial = ""
    private var typingAnimation: ObjectAnimator? = null
    private var lastScroll = 0L
    private var pendingUpdate: File? = null
    private var checkingUpdate = false
    private lateinit var downloadBanner:LinearLayout
    private lateinit var downloadLabel:TextView
    private lateinit var downloadProgress:ProgressBar
    private lateinit var downloadAction:TextView
    private var visible=false
    private var wakeReply=false
    private var waking=false
    private var speaking=false
    private var firstPreparationDialog:AlertDialog?=null
    private var updateInProgress=false
    private var receiverRegistered=false
    private var lastDownloaded=false
    private var pendingWakePermission=false
    private val downloadListener=SharedPreferences.OnSharedPreferenceChangeListener{_,key->
        if(key=="state"||key=="bytes"||key=="message")runOnUiThread{refreshDownloadBanner()}
    }
    private val wakeReceiver=object:BroadcastReceiver(){
        override fun onReceive(context:Context?,intent:Intent?){if(intent?.action==WakeWordService.ACTION_ACTIVATED&&visible)handleWake()}
    }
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
    private fun keyScope() = account ?: "guest"
    private fun current(): Chat = chats.firstOrNull{it.id==active&&!it.deleted} ?: Chat().also{chats.add(0,it);active=it.id}
    private fun save(c:Chat?=null){if(c!=null){chats.removeAll{it.id==c.id};chats.add(0,c)};runCatching{store.save(keyScope(),chats)}.onFailure{toast("No se pudo guardar la conversación.")}}

    private fun loadChats(){chats=store.load(keyScope()).toMutableList();active=chats.firstOrNull{!it.deleted}?.id?:Chat().also{chats.add(it)}.id;save()}

    override fun onCreate(state: Bundle?) {
        super.onCreate(state); WindowCompat.setDecorFitsSystemWindows(window,false); window.statusBarColor=bgColor; window.navigationBarColor=bgColor
        local=LocalEngine(this);store=ChatStore(this);prefs=getSharedPreferences("settings",MODE_PRIVATE);getSharedPreferences("provider_vault",MODE_PRIVATE).edit().clear().apply()
        cloud=FirebaseSync(this);account=cloud.auth?.currentUser?.uid;email=cloud.auth?.currentUser?.email;loadChats()
        state?.getString("active")?.takeIf{id->chats.any{it.id==id&&!it.deleted}}?.let{active=it};build(state?.getString("draft").orEmpty())
        cloud.observe{uid,mail-> if(uid!=account){if(busy){local.stop();currentJob?.cancel()};account=uid;email=mail;loadChats();render()}else email=mail}
        tts=TextToSpeech(this){code->ttsReady=code==TextToSpeech.SUCCESS}
        tts?.setOnUtteranceProgressListener(object:UtteranceProgressListener(){
            override fun onStart(id:String?){}
            override fun onDone(id:String?){runOnUiThread{speaking=false;rearmWake()}}
            @Deprecated("Deprecated in Java") override fun onError(id:String?){runOnUiThread{speaking=false;rearmWake()}}
        })
        getSharedPreferences(ModelDownloadService.PREFS,MODE_PRIVATE).registerOnSharedPreferenceChangeListener(downloadListener)
        val filter=IntentFilter().apply{addAction(WakeWordService.ACTION_ACTIVATED);addAction(WakeWordService.ACTION_STATE_CHANGED)}
        ContextCompat.registerReceiver(this,wakeReceiver,filter,ContextCompat.RECEIVER_NOT_EXPORTED);receiverRegistered=true

    }
    override fun onSaveInstanceState(out:Bundle){out.putString("active",active);if(::input.isInitialized)out.putString("draft",input.text.toString());super.onSaveInstanceState(out)}
    override fun onConfigurationChanged(newConfig:Configuration){super.onConfigurationChanged(newConfig);val draftText=if(::input.isInitialized)input.text.toString()else"";drawer?.dismiss();build(draftText)}
    override fun onResume(){
        super.onResume();visible=true;UpdateUiState.visible=true
        refreshDownloadBanner()
        if(prefs.getBoolean("await_install_permission",false)&&packageManager.canRequestPackageInstalls()){
            prefs.edit().remove("await_install_permission").apply()
            val file=File(cacheDir,"updates/nexus-offline.apk")
            if(file.isFile)beginInstall(file)
        }
        getSharedPreferences(UpdateInstallReceiver.PREFS,MODE_PRIVATE).let{p->
            p.getString("status",null)?.let{status->if(status!="Preparando la instalación…"){toast(status);p.edit().remove("status").apply()}}
        }
        if(!local.installed()&&!prefs.getBoolean("first_preparation_seen_v5",false)&&!ModelDownloadService.snapshot(this).active){
            root.post{if(visible&&!local.installed())prepareDialog(true)}
        }else if(local.installed()&&online()&&System.currentTimeMillis()-prefs.getLong("last_update_check",0)>86400000L){
            prefs.edit().putLong("last_update_check",System.currentTimeMillis()).apply();checkUpdates(true)
        }
        if(!handleWake())rearmWake()
    }
    override fun onPause(){visible=false;UpdateUiState.visible=false;super.onPause()}
    override fun onNewIntent(intent:Intent){super.onNewIntent(intent);setIntent(intent);if(visible)handleWake()}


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

        val titles=col();topTitle=label("Nexus",21f,textColor,true).apply{maxLines=1;ellipsize=TextUtils.TruncateAt.END};titles.addView(topTitle);header.addView(titles,LinearLayout.LayoutParams(0,-2,1f))
        header.addView(icon(R.drawable.ic_plus,"Nueva conversación"){newConversation()},lp(dp(48),dp(48)));gap(header,5);header.addView(icon(R.drawable.ic_more,"Más opciones"){toolMenu()},lp(dp(48),dp(48)));page.addView(header);gap(page,10)
        downloadBanner=col().apply{background=shape(surface,20,border);setPadding(dp(13),dp(10),dp(13),dp(10))}
        downloadLabel=label("",14f,textColor,true);downloadProgress=ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal).apply{max=100;progressTintList=ColorStateList.valueOf(accent)}
        downloadBanner.addView(downloadLabel);gap(downloadBanner,7);downloadBanner.addView(downloadProgress,lp(-1,dp(6)));gap(downloadBanner,7)
        downloadAction=action("Preparar Nexus"){prepareDialog()};downloadBanner.addView(downloadAction,lp());page.addView(downloadBanner,lp())
        transcript=ScrollView(this).apply{setFillViewport(true);isVerticalScrollBarEnabled=false;clipToPadding=false};messages=col().apply{setPadding(dp(3),dp(6),dp(3),dp(14));clipToPadding=false};transcript.addView(messages,ViewGroup.LayoutParams(-1,-2));page.addView(transcript,LinearLayout.LayoutParams(-1,0,1f))
        val box=row().apply{background=shape(surface,26,border);setPadding(dp(5),dp(4),dp(5),dp(4));gravity=Gravity.BOTTOM}
        box.addView(icon(R.drawable.ic_plus,"Adjuntar imagen",background=false){attachImage()},lp(dp(44),dp(48)))
        input=EditText(this).apply{hint="Pregunta a Nexus";setHintTextColor(muted);setTextColor(textColor);textSize=16f;background=null;setPadding(dp(5),dp(10),dp(5),dp(10));maxLines=6;minimumHeight=dp(48);inputType=InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE;imeOptions=EditorInfo.IME_ACTION_SEND;setText(draftText);setOnEditorActionListener{_,id,_->if(id==EditorInfo.IME_ACTION_SEND&&!busy){sendMessage();true}else false}}
        box.addView(input,LinearLayout.LayoutParams(0,-2,1f));box.addView(icon(R.drawable.ic_mic,"Dictar mensaje",background=false){dictate()},lp(dp(44),dp(48)));send=icon(if(busy)R.drawable.ic_stop else R.drawable.ic_send,if(busy)"Detener respuesta" else "Enviar mensaje",true){if(busy){local.stop();currentJob?.cancel()}else sendMessage()};box.addView(send,lp(dp(48),dp(48)));page.addView(box);render(false);refreshDownloadBanner()
    }
    private fun welcome():View=col().apply{
        gravity=Gravity.CENTER_HORIZONTAL;setPadding(dp(10),dp(10),dp(10),dp(20))
        addView(label("¿En qué puedo ayudarte?",27f,textColor,true).apply{gravity=Gravity.CENTER});gap(this,12)
        if(!local.installed()){addView(label("Prepara Nexus para empezar",15f,muted).apply{gravity=Gravity.CENTER})}
        else addView(label("Lo que tú necesites.",15f,muted).apply{gravity=Gravity.CENTER})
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

    private fun sendMessage(){if(busy||recording)return;val prompt=input.text.toString().trim().ifBlank{if(imagePending)"Describe esta imagen." else ""};if(prompt.isBlank())return;if(!local.installed()){prepareDialog();return};val old=current();val next=old.copy(title=if(old.turns.isEmpty())prompt.take(54)else old.title,turns=old.turns+Turn("user",if(imagePending)"🖼 "+prompt else prompt),updatedAt=System.currentTimeMillis());save(next);input.text.clear();hideKeyboard();val image=imageBytes;imageBytes=null;imagePending=false;input.hint="Pregunta a Nexus";answer(next,image)}
    private fun regenerate(){if(busy)return;val c=current();if(c.turns.lastOrNull()?.role!="assistant")return;val n=c.copy(turns=c.turns.dropLast(1),updatedAt=System.currentTimeMillis());if(n.turns.lastOrNull()?.role!="user")return;if(!local.installed()){prepareDialog();return};save(n);answer(n)}
    private fun answer(next:Chat,image:ByteArray?=null){busy=true;partial="";WakeWordService.pauseForConversation(this);render(true);val origin=keyScope();val voiced=wakeReply;wakeReply=false;var spoken:String?=null;currentJob=scope.launch{try{
        delay(300);val result=local.answer(next.turns,image){chunk->scope.launch{if(active==next.id&&keyScope()==origin&&busy)updatePartial(chunk)}}
        if(keyScope()==origin){save(next.copy(turns=next.turns+Turn("assistant",result),updatedAt=System.currentTimeMillis()));if(voiced)spoken=result;if(!visible)notifyResponseReady()}
    }catch(_:CancellationException){if(keyScope()==origin&&partial.isNotBlank())save(next.copy(turns=next.turns+Turn("assistant",partial),updatedAt=System.currentTimeMillis()))}
    catch(e:Exception){toast(e.message?.takeIf{it.startsWith("Nexus necesita")} ?: "No pude completar la respuesta. Libera memoria o inténtalo de nuevo.")}
    finally{busy=false;partial="";render(true);if(spoken!=null&&visible)speak(spoken!!)else rearmWake()}}}

    private fun newConversation(){if(busy||recording){toast("Detén la respuesta antes de cambiar de conversación.");return};imageBytes=null;imagePending=false;input.hint="Pregunta a Nexus";val c=Chat();chats.add(0,c);active=c.id;save();drawer?.dismiss();render(true)}
    private fun selectChat(id:String, dialog:Dialog?){if(busy||recording){toast("Termina la respuesta primero.");return};imageBytes=null;imagePending=false;input.hint="Pregunta a Nexus";active=id;dialog?.dismiss();render(false)}
    private fun showDrawer(){drawer?.dismiss();val dialog=Dialog(this);drawer=dialog;dialog.setContentView(historyPanel(dialog,false));dialog.window?.apply{setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT));setGravity(Gravity.START or Gravity.TOP);addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);setDimAmount(.55f)};dialog.show();dialog.window?.setLayout(minOf(dp(330),resources.displayMetrics.widthPixels-dp(48)),-1);dialog.window?.decorView?.let{it.translationX=-dp(100).toFloat();it.animate().translationX(0f).setDuration(180).start()};dialog.setOnDismissListener{if(drawer===dialog)drawer=null}}
    private fun historyPanel(dialog:Dialog?,persistent:Boolean):View=col().apply{setBackgroundColor(surface);setPadding(dp(15),dp(18),dp(15),dp(12));val header=row();header.addView(ImageView(this@MainActivity).apply{setImageResource(R.drawable.nexus_mark)},lp(dp(40),dp(40)));gap(header,9);header.addView(label("Nexus",21f,textColor,true),LinearLayout.LayoutParams(0,-2,1f));if(!persistent)header.addView(icon(R.drawable.ic_close,"Cerrar menú",background=false){dialog?.dismiss()},lp(dp(48),dp(48)));addView(header);gap(this,18);addView(action("Nueva conversación",true){newConversation();dialog?.dismiss()});gap(this,12);val search=editField("Buscar conversaciones").apply{maxLines=1;setSingleLine(true)};addView(search,lp());gap(this,12);addView(label("Conversaciones",12f,muted,true));gap(this,7);val list=col();val sc=ScrollView(this@MainActivity).apply{addView(list)};addView(sc,LinearLayout.LayoutParams(-1,0,1f));if(persistent)historyList=list;fillHistory(list,"",dialog);search.addTextChangedListener(object:TextWatcher{override fun beforeTextChanged(s:CharSequence?,start:Int,count:Int,after:Int){};override fun onTextChanged(s:CharSequence?,start:Int,before:Int,count:Int){fillHistory(list,s.toString(),dialog)};override fun afterTextChanged(s:Editable?){}});gap(this,8);addView(entry(email?:"Iniciar sesión",null,R.drawable.ic_person){dialog?.dismiss();accountDialog()});gap(this,5);addView(entry("Más opciones",null,R.drawable.ic_more){dialog?.dismiss();toolMenu()});gap(this,5)}
    private fun fillHistory(list:LinearLayout,query:String,dialog:Dialog?=null){list.removeAllViews();chats.filter{!it.deleted&&(query.isBlank()||it.title.contains(query,true)||it.turns.any{t->t.text.contains(query,true)})}.sortedByDescending{it.updatedAt}.forEach{c->val item=row().apply{background=ripple(if(c.id==active)surfaceHigh else surface,15);setPadding(dp(10),dp(3),dp(2),dp(3));minimumHeight=dp(47)};val title=label(c.title,14f).apply{maxLines=1;ellipsize=TextUtils.TruncateAt.END;setOnClickListener{selectChat(c.id,dialog)};isClickable=true;isFocusable=true;setPadding(0,dp(12),0,dp(12))};item.addView(title,LinearLayout.LayoutParams(0,-2,1f));item.addView(icon(R.drawable.ic_more,"Opciones de conversación",background=false){chatOptions(c,dialog)},lp(dp(40),dp(44)));item.setOnClickListener{selectChat(c.id,dialog)};list.addView(item);gap(list,3)}}
    private fun chatOptions(c:Chat,dialog:Dialog?){AlertDialog.Builder(this).setTitle(c.title).setItems(arrayOf("Cambiar nombre","Compartir conversación","Eliminar conversación")){_,i->when(i){0->{if(busy)return@setItems;val edit=editField("Nombre").apply{setText(c.title)};AlertDialog.Builder(this).setTitle("Cambiar nombre").setView(edit).setNegativeButton("Cancelar",null).setPositiveButton("Guardar"){_,_->val name=edit.text.toString().trim().take(120);if(name.isNotBlank()){save(c.copy(title=name,updatedAt=System.currentTimeMillis()));dialog?.dismiss();render()}}.show()};1->share(c.turns.joinToString("\n\n"){(if(it.role=="user")"Tú"else "Nexus")+": "+it.text});2->{if(busy)return@setItems;AlertDialog.Builder(this).setMessage("¿Eliminar esta conversación?").setNegativeButton("Cancelar",null).setPositiveButton("Eliminar"){_,_->save(c.copy(deleted=true,turns=emptyList(),updatedAt=System.currentTimeMillis()));if(active==c.id)newConversation()else{dialog?.dismiss();render()}}.show()}}}.show()}

    private fun refreshDownloadBanner(){
        if(!::downloadBanner.isInitialized)return
        val installed=local.installed();val state=ModelDownloadService.snapshot(this)
        downloadBanner.visibility=if(installed)View.GONE else View.VISIBLE
        if(!installed){
            downloadLabel.text=when(state.state){
                ModelDownloadService.STATE_DOWNLOADING->"Preparando Nexus · ${state.percent}%"
                ModelDownloadService.STATE_WAITING_WIFI->"Esperando una conexión Wi-Fi"
                ModelDownloadService.STATE_VERIFYING->"Comprobando la descarga…"
                ModelDownloadService.STATE_PAUSED->"Descarga pausada · ${state.percent}%"
                ModelDownloadService.STATE_ERROR->state.message.ifBlank{"No se completó la descarga"}
                else->"Prepara Nexus una sola vez"
            }
            downloadProgress.progress=state.percent
            downloadProgress.visibility=if(state.bytes>0||state.active)View.VISIBLE else View.GONE
            downloadAction.text=if(state.active)"Ver descarga" else if(state.bytes>0)"Continuar descarga" else "Comenzar"
        }
        if(installed&&!lastDownloaded){lastDownloaded=true;if(::messages.isInitialized&&!busy)render()}
        if(!installed)lastDownloaded=false
    }
    private fun prepareDialog(first:Boolean=false){
        if(firstPreparationDialog?.isShowing==true)return
        if(local.installed()){toast("Nexus ya está preparado.");return}
        val state=ModelDownloadService.snapshot(this)
        if(state.active){
            AlertDialog.Builder(this).setTitle("Preparando Nexus").setMessage("${state.message}\n${state.percent}% · puedes seguir usando tu teléfono.")
                .setNegativeButton("Cerrar",null).setPositiveButton("Pausar"){_,_->ModelDownloadService.pause(this);refreshDownloadBanner()}.show();return
        }
        val remaining=((state.total-state.bytes).coerceAtLeast(0)/1_000_000)
        val message="Nexus necesita preparar su inteligencia una sola vez. Faltan ${remaining} MB. Puedes cerrar la aplicación mientras se descarga; el progreso se conservará."
        firstPreparationDialog=AlertDialog.Builder(this).setTitle(if(first)"Bienvenido a Nexus" else "Prepara Nexus")
          .setMessage(message)
          .setNeutralButton("También con datos"){_,_->consentDownload(true)}
          .setNegativeButton("Ahora no"){_,_->prefs.edit().putBoolean("first_preparation_seen_v5",true).apply()}
          .setPositiveButton("Descargar por Wi-Fi"){_,_->consentDownload(false)}.create()
        firstPreparationDialog?.setOnDismissListener{firstPreparationDialog=null}
        firstPreparationDialog?.show()
    }
    private fun consentDownload(metered:Boolean){
        prefs.edit().putBoolean("first_preparation_seen_v5",true).apply()
        if(metered){AlertDialog.Builder(this).setTitle("¿Usar datos móviles?").setMessage("La descarga puede consumir hasta 2,48 GB de tu plan.").setNegativeButton("Cancelar",null).setPositiveButton("Permitir"){_,_->startPreparation(true)}.show()}
        else startPreparation(false)
    }
    private fun startPreparation(metered:Boolean){
        runCatching{ModelDownloadService.start(this,metered)}.onFailure{toast("No se pudo iniciar la descarga. Vuelve a intentarlo.")}
        refreshDownloadBanner()
        if(Build.VERSION.SDK_INT>=33&&checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED&&!prefs.getBoolean("notifications_explained",false)){
            prefs.edit().putBoolean("notifications_explained",true).apply();requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS),45)
        }
    }
    private fun toolMenu(){
        val wake=if(WakeWordService.isEnabled(this))"Desactivar Hey Nexus" else "Activar Hey Nexus"
        AlertDialog.Builder(this).setTitle("Nexus").setItems(arrayOf("Actualizar",wake,"Notificaciones","Mi cuenta","Preparación de Nexus")){_,idx->
            when(idx){
                0->checkUpdates()
                1->toggleWake()
                2->{val i=Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE,packageName);startActivity(i)}
                3->accountDialog()
                4->prepareDialog()
            }
        }.show()
    }
    private fun toggleWake(){
        if(WakeWordService.isEnabled(this)){WakeWordService.stop(this);toast("Escucha desactivada.");return}
        if(!local.installed()){prepareDialog();return}
        AlertDialog.Builder(this).setTitle("Hey Nexus").setMessage("Activa la escucha local de «Hey Nexus» u «OK Nexus». El micrófono seguirá escuchando mientras esté activo; no se guardan ni envían grabaciones. Puedes desactivar la escucha desde Nexus o su notificación. Requiere una preparación de voz adicional de aproximadamente 41 MB por Wi-Fi.")
            .setNegativeButton("Cancelar",null).setPositiveButton("Activar"){_,_->pendingWakePermission=true;requestWakePermission()}.show()
    }
    private fun requestWakePermission(){
        if(!pendingWakePermission)return
        if(Build.VERSION.SDK_INT>=33&&checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED){requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS),43);return}
        if(checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED){requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO),44);return}
        pendingWakePermission=false
        if(visible&&WakeWordService.start(this))toast("Preparando Hey Nexus…")else toast("No se pudo iniciar la escucha.")
    }
    private fun rearmWake(){
        if(visible&&!busy&&!recording&&!speaking&&!waking&&local.installed()&&WakeWordService.isEnabled(this)&&!WakeWordService.isActive()&&!WakeWordService.hasPendingActivation(this)){
            runCatching{WakeWordService.start(this)}
        }
    }
    private fun handleWake():Boolean{
        if(!visible||busy||recording||speaking||!WakeWordService.hasPendingActivation(this))return false
        if(!WakeWordService.consumeActivation(this))return false
        if(!local.installed()){prepareDialog();return true}
        waking=true
        root.postDelayed({waking=false;if(visible&&!busy&&!recording)dictate(true)},400)
        return true
    }
    private fun notifyResponseReady(){
        if(Build.VERSION.SDK_INT>=33&&checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED)return
        val manager=getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel("nexus_responses","Respuestas de Nexus",NotificationManager.IMPORTANCE_DEFAULT))
        val open=PendingIntent.getActivity(this,615,Intent(this,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP),PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        runCatching{manager.notify(615,Notification.Builder(this,"nexus_responses").setSmallIcon(R.drawable.nexus_mark).setContentTitle("Nexus").setContentText("Tu respuesta está lista.").setContentIntent(open).setAutoCancel(true).build())}
    }
    private fun accountDialog(){
        if(busy||recording){toast("Espera a que termine la respuesta.");return}
        val d=Dialog(this);val body=col().apply{setBackgroundColor(bgColor);setPadding(dp(24),dp(18),dp(24),dp(24));gravity=Gravity.CENTER_HORIZONTAL}
        val back=row();back.addView(icon(R.drawable.ic_back,"Volver",background=false){d.dismiss()},lp(dp(48),dp(48)));body.addView(back,lp())
        val middle=col().apply{gravity=Gravity.CENTER;addView(ImageView(this@MainActivity).apply{setImageResource(R.drawable.nexus_mark)},lp(dp(82),dp(82)));gap(this,22);addView(label(if(account==null)"Nexus" else email?:"Mi cuenta",28f,textColor,true).apply{gravity=Gravity.CENTER});gap(this,14);addView(label(if(account==null)"Inicia sesión o continúa sin cuenta." else "Tus conversaciones permanecen en este dispositivo.",16f,muted).apply{gravity=Gravity.CENTER})}
        body.addView(middle,LinearLayout.LayoutParams(-1,0,1f))
        if(account==null){
            body.addView(action("Continuar con Google",true){if(!online()){toast("Necesitas conexión para iniciar sesión.");return@action};scope.launch{cloud.google(this@MainActivity){err->if(err==null){d.dismiss();toast("Sesión iniciada")}else toast(err)}}},lp());gap(body,10)
            body.addView(action("Continuar con correo"){d.dismiss();emailDialog()},lp());gap(body,10)
            body.addView(action("Continuar sin cuenta"){d.dismiss()},lp())
        }else{
            body.addView(action("Cerrar sesión"){scope.launch{cloud.logout(this@MainActivity);d.dismiss()}},lp());gap(body,10);body.addView(action("Volver a chat"){d.dismiss()},lp())
        }
        d.setContentView(body);d.window?.setBackgroundDrawable(ColorDrawable(bgColor));d.show();d.window?.setLayout(minOf(resources.displayMetrics.widthPixels,dp(530)),minOf(resources.displayMetrics.heightPixels,dp(850)))
    }
    private fun emailDialog(){
        if(!online()){toast("Necesitas conexión para iniciar sesión.");return}
        val body=col().apply{setPadding(dp(16),dp(8),dp(16),dp(8))}
        val mail=editField("Correo electrónico").apply{inputType=InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS}
        val pass=editField("Contraseña",true);body.addView(mail);gap(body,9);body.addView(pass)
        fun auth(register:Boolean){if(mail.text.isBlank()||pass.text.isBlank()){toast("Completa el correo y la contraseña.");return};cloud.login(mail.text.toString().trim(),pass.text.toString(),register){err->toast(if(err==null)"Sesión iniciada"else"No se pudo acceder. Revisa tus datos.")}}
        AlertDialog.Builder(this).setTitle("Tu cuenta Nexus").setView(body).setNeutralButton("Crear cuenta"){_,_->auth(true)}.setPositiveButton("Iniciar sesión"){_,_->auth(false)}.setNegativeButton("Cancelar",null).show()
    }
    private fun attachImage(){
        if(busy||recording)return
        if(!local.installed()){prepareDialog();return}
        startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).setType("image/*").addCategory(Intent.CATEGORY_OPENABLE),23)
    }
    override fun onActivityResult(requestCode:Int,resultCode:Int,data:Intent?){super.onActivityResult(requestCode,resultCode,data)
        if(requestCode==23&&resultCode==RESULT_OK){val uri=data?.data?:return
            scope.launch{try{val bytes=withContext(Dispatchers.IO){
                val opts=android.graphics.BitmapFactory.Options().apply{inJustDecodeBounds=true}
                contentResolver.openInputStream(uri)?.use{android.graphics.BitmapFactory.decodeStream(it,null,opts)}
                var sample=1;while(maxOf(opts.outWidth,opts.outHeight)/sample>768)sample*=2
                val bm=contentResolver.openInputStream(uri)?.use{android.graphics.BitmapFactory.decodeStream(it,null,android.graphics.BitmapFactory.Options().apply{inSampleSize=sample})}?:error("Imagen no disponible")
                java.io.ByteArrayOutputStream().use{out->bm.compress(android.graphics.Bitmap.CompressFormat.PNG,100,out);bm.recycle();out.toByteArray()}
            };imageBytes=bytes;imagePending=true;input.hint="Imagen adjunta · pregunta sobre ella"}
            catch(_:Exception){toast("No se pudo abrir la imagen.")}}
        }
    }
    private fun dictate(fromWake:Boolean=false){
        if(busy)return;if(recording){recorder?.stop();return}
        if(!local.installed()){prepareDialog();return}
        if(checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED){requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO),12);return}
        WakeWordService.pauseForConversation(this)
        recording=true;val r=LocalRecorder();recorder=r
        val d=AlertDialog.Builder(this).setTitle(if(fromWake)"¡Hola! Te escucho"else"Escuchando…").setMessage("Habla de forma natural. Hasta 15 segundos.").setPositiveButton("Listo"){_,_->r.stop()}.setNegativeButton("Cancelar"){_,_->r.stop();recording=false}.setCancelable(false).create()
        d.show();currentJob=scope.launch{var autoSend=false;try{
            delay(350);if(!recording)return@launch
            val wav=withContext(Dispatchers.IO){r.record{}}
            d.dismiss();if(!recording)return@launch
            if(!local.ready()){toast("Cierra otras aplicaciones para liberar memoria.");return@launch}
            toast("Preparando tu mensaje…");val words=local.transcribe(wav)
            if(words.isNotBlank()){input.append(words);autoSend=fromWake&&visible}else toast("No pude entender el audio. Inténtalo de nuevo.")
        }catch(_:Exception){toast("No pude entender el audio. Inténtalo de nuevo.")}
        finally{recording=false;recorder=null;d.dismiss();if(autoSend){wakeReply=true;sendMessage();if(!busy){wakeReply=false;rearmWake()}}else rearmWake()}}
    }
    override fun onRequestPermissionsResult(requestCode:Int,permissions:Array<out String>,grantResults:IntArray){
        super.onRequestPermissionsResult(requestCode,permissions,grantResults)
        val granted=grantResults.firstOrNull()==PackageManager.PERMISSION_GRANTED
        when(requestCode){12->if(granted)dictate();43,44->if(granted)requestWakePermission()else{pendingWakePermission=false;toast("La escucha requiere estos permisos.")}}
    }
    private fun speak(s:String){
        if(!ttsReady){toast("La voz todavía no está disponible.");rearmWake();return}
        val voice=tts?.voices?.firstOrNull{!it.isNetworkConnectionRequired&&it.locale.language=="es"}
        if(voice==null){toast("Instala una voz en español en los ajustes del dispositivo.");rearmWake();return}
        WakeWordService.pauseForConversation(this);speaking=true;tts?.voice=voice
        if(tts?.speak(s.take(3800),TextToSpeech.QUEUE_FLUSH,null,"nexus-reply")!=TextToSpeech.SUCCESS){speaking=false;rearmWake()}
    }
    private fun checkUpdates(quiet:Boolean=false){
        if(checkingUpdate||updateInProgress)return
        if(!online()){if(!quiet)toast("Conéctate para buscar actualizaciones.");return}
        checkingUpdate=true;scope.launch{try{
            val update=withContext(Dispatchers.IO){Updates(this@MainActivity).check()}
            if(update==null){if(!quiet)toast("Tu aplicación está actualizada.");return@launch}
            AlertDialog.Builder(this@MainActivity).setTitle("Nexus V${update.version} está disponible")
                .setMessage("Instala la nueva versión sin borrar tus conversaciones ni volver a descargar el contenido.")
                .setNegativeButton("Más tarde",null).setPositiveButton("Actualizar"){_,_->performUpdate(update)}.show()
        }catch(e:Exception){if(!quiet)toast(e.message?:"No se pudo comprobar la actualización.")}
        finally{checkingUpdate=false}}
    }
    private fun performUpdate(update:Release){
        if(updateInProgress)return
        updateInProgress=true
        val body=col().apply{setPadding(dp(20),dp(18),dp(20),dp(18))}
        val progress=ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal).apply{max=100};val text=label("Descargando actualización… 0%",15f)
        body.addView(text);gap(body,10);body.addView(progress)
        val dialog=AlertDialog.Builder(this).setTitle("Actualizando Nexus").setView(body).setCancelable(false).create()
        dialog.show()
        scope.launch{try{
            val file=withContext(Dispatchers.IO){Updates(this@MainActivity).download(update){p->runOnUiThread{progress.progress=p;text.text="Descargando actualización… $p%"}}}
            dialog.dismiss()
            if(!packageManager.canRequestPackageInstalls()){
                prefs.edit().putBoolean("await_install_permission",true).apply()
                startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,Uri.parse("package:$packageName")))
                toast("Permite las actualizaciones de Nexus y vuelve a la aplicación.")
            }else beginInstall(file)
        }catch(e:Exception){toast(e.message?:"No se pudo descargar la actualización.")}
        finally{updateInProgress=false;dialog.dismiss()}}
    }
    private fun beginInstall(file:File){
        scope.launch{try{WakeWordService.pauseForConversation(this@MainActivity);withContext(Dispatchers.IO){Updates(this@MainActivity).install(file)}}
            catch(e:Exception){toast(e.message?:"No se pudo iniciar la instalación.");rearmWake()}}
    }
    override fun onStop(){super.onStop();recorder?.stop()}
    override fun onDestroy(){typingAnimation?.cancel();recorder?.stop();tts?.shutdown();if(receiverRegistered)unregisterReceiver(wakeReceiver);getSharedPreferences(ModelDownloadService.PREFS,MODE_PRIVATE).unregisterOnSharedPreferenceChangeListener(downloadListener);local.stop();val job=currentJob;scope.cancel();if(job?.isActive==true)job.invokeOnCompletion{local.close()}else local.close();cloud.stopWatch();super.onDestroy()}
}
