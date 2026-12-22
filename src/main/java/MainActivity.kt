package jp.local.pocketstudio

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.*
import android.view.*
import android.widget.*
import androidx.core.content.FileProvider
import java.io.File
import java.net.URL
import java.security.KeyStore
import java.security.cert.CertificateFactory
import java.util.concurrent.Executors
import javax.net.ssl.*
import org.json.JSONObject

class MainActivity : Activity() {
    val ink=Color.rgb(24,48,45)
    val green=Color.rgb(12,105,83)
    val bg=Color.rgb(245,248,246)
    val pool=Executors.newSingleThreadExecutor()
    val handler=Handler(Looper.getMainLooper())
    lateinit var status:TextView
    lateinit var input:EditText
    lateinit var send:TextView
    lateinit var install:TextView
    lateinit var chat:LinearLayout
    lateinit var scroll:ScrollView
    var last="!"
    var pending=false
    var active=false
    fun dp(n:Int)=(n*resources.displayMetrics.density).toInt()
    fun shape(c:Int)=GradientDrawable().apply{setColor(c);cornerRadius=dp(16).toFloat()}
    fun linear(vertical:Boolean=true)=LinearLayout(this).apply{orientation=if(vertical)1 else 0}
    fun View.pad(x:Int,y:Int)=setPadding(dp(x),dp(y),dp(x),dp(y))
    fun label(s:String,size:Int,c:Int=ink,bold:Boolean=false)=TextView(this).apply{
        text=s;textSize=size.toFloat();setTextColor(c)
        if(bold) setTypeface(typeface,1)
    }
    fun button(s:String,action:()->Unit)=label(s,15,Color.WHITE,true).apply{
        gravity=Gravity.CENTER;background=shape(green);pad(18,12);minHeight=dp(48)
        setOnClickListener{action()}
    }
    var id=""
    var pkg=""
    var versions=listOf<Int>()
    var generation=0
    lateinit var header:TextView
    lateinit var add:TextView
    lateinit var back:TextView
    lateinit var row:LinearLayout
    lateinit var actions:LinearLayout
    lateinit var history:TextView
    val poll=Runnable{request("state")}
    override fun onCreate(b:Bundle?){
        super.onCreate(b)
        window.statusBarColor=bg;window.navigationBarColor=bg
        window.decorView.systemUiVisibility=View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
        val root=linear()
        root.setBackgroundColor(bg);root.pad(16,12)
        val top=linear(false);top.gravity=Gravity.CENTER_VERTICAL
        back=label("‹  一覧",15,green,true).apply{pad(6,12);setOnClickListener{open("")}}
        top.addView(back)
        header=label("",22,ink,true).apply{maxLines=2;ellipsize=android.text.TextUtils.TruncateAt.END}
        top.addView(header,LinearLayout.LayoutParams(0,-2,1f))
        add=button("＋ 新規"){create()}
        top.addView(add)
        root.addView(top)
        status=label("接続中…",13,green,true);status.pad(0,8);root.addView(status)
        chat=linear();scroll=ScrollView(this);scroll.addView(chat)
        root.addView(scroll,LinearLayout.LayoutParams(-1,0,1f))
        actions=linear(false);actions.pad(0,8)
        install=button("インストール"){versions.lastOrNull()?.let{request("apk",it.toString())}}
        actions.addView(install,LinearLayout.LayoutParams(0,-2,1f))
        history=button("履歴"){
            val v=versions.reversed()
            android.app.AlertDialog.Builder(this).setTitle("インストールするビルド")
                .setItems(v.map{"v$it"}.toTypedArray()){_,i->request("apk",v[i].toString())}
                .setNegativeButton("閉じる",null).show()
        }
        val launch=button("開く"){
            try{startActivity(Intent(Intent.ACTION_MAIN).setClassName(pkg,pkg+".MainActivity"))}
            catch(e:Exception){toast("先にアプリをインストールしてください")}
        }
        for(v in listOf(history,launch)) actions.addView(v,LinearLayout.LayoutParams(-2,-2).apply{leftMargin=dp(6)})
        root.addView(actions)
        row=linear(false);row.gravity=Gravity.BOTTOM
        input=EditText(this).apply{
            hint="作成・修正を依頼";textSize=16f;setTextColor(ink);setHintTextColor(Color.GRAY)
            background=shape(Color.WHITE);pad(14,12);maxLines=5;minHeight=dp(48)
        }
        row.addView(input,LinearLayout.LayoutParams(0,-2,1f))
        send=button("送信"){if(input.text.isNotBlank())request("send",input.text.toString())}
        row.addView(send,LinearLayout.LayoutParams(-2,-2).apply{leftMargin=dp(8)})
        root.addView(row)
        setContentView(root)
        open(b?.getString("id")?:"")
    }
    fun toast(text:String)=Toast.makeText(this,text,Toast.LENGTH_SHORT).show()
    fun create(){
        val field=EditText(this).apply{
            hint="例　買い物メモ";setSingleLine()
            filters=arrayOf(android.text.InputFilter.LengthFilter(40))
        }
        val frame=linear().apply{pad(24,10);addView(field)}
        android.app.AlertDialog.Builder(this).setTitle("新しいアプリ").setView(frame)
            .setPositiveButton("作成"){_,_->
                val title=field.text.toString().trim()
                if(title.isNotEmpty())request("new",title) else toast("名前を入力してください")
            }.setNegativeButton("キャンセル",null).show()
    }
    fun draft()=if(id=="counter")"draft" else "draft_"+id
    fun saveDraft(){
        if(id.isNotEmpty())getPreferences(0).edit().putString(draft(),input.text.toString()).apply()
    }
    fun open(next:String){
        saveDraft()
        generation++;id=next;last="!";pending=false
        handler.removeCallbacks(poll)
        chat.removeAllViews();scroll.scrollTo(0,0)
        input.setText(getPreferences(0).getString(draft(),""))
        input.clearFocus()
        getSystemService(android.view.inputmethod.InputMethodManager::class.java).hideSoftInputFromWindow(input.windowToken,0)
        actions.visibility=View.GONE
        val home=id.isEmpty()
        header.text=if(home)"Pocket Studio" else "読み込み中…"
        add.visibility=if(home)View.VISIBLE else View.GONE
        back.visibility=if(home)View.GONE else View.VISIBLE
        row.visibility=back.visibility
        send.isEnabled=false
        status.text="接続中…"
        if(active)request("state")
    }
    override fun onBackPressed(){if(id.isNotEmpty())open("") else super.onBackPressed()}
    override fun onSaveInstanceState(out:Bundle){out.putString("id",id);super.onSaveInstanceState(out)}
    override fun onResume(){super.onResume();active=true;request("state")}
    override fun onPause(){active=false;handler.removeCallbacks(poll);saveDraft();super.onPause()}
    override fun onDestroy(){pool.shutdown();super.onDestroy()}
    val tls by lazy {
        val ks=KeyStore.getInstance(KeyStore.getDefaultType()).apply{load(null)}
        resources.openRawResource(R.raw.bridge).use{
            ks.setCertificateEntry("studio",CertificateFactory.getInstance("X.509").generateCertificate(it))
        }
        val tm=TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm()).apply{init(ks)}
        SSLContext.getInstance("TLS").apply{init(null,tm.trustManagers,null)}.socketFactory
    }
    fun post(path:String,msg:String):ByteArray{
        val conn=URL("https://127.0.0.1:18762"+path).openConnection() as HttpsURLConnection
        try{
            conn.sslSocketFactory=tls;conn.instanceFollowRedirects=false
            conn.connectTimeout=3000;conn.readTimeout=8000
            conn.setRequestProperty("Authorization","Bearer "+File(filesDir,"token").readText().trim())
            conn.requestMethod="POST"
            if(msg.isNotEmpty()){conn.doOutput=true;conn.outputStream.use{it.write(msg.toByteArray())}}
            return conn.inputStream.use{it.readBytes()}
        }finally{conn.disconnect()}
    }
    fun request(op:String,msg:String=""){
        if(pending && op=="state")return
        if(msg.toByteArray().size>24000){toast("メッセージを短くしてください");return}
        handler.removeCallbacks(poll)
        val path=if(op=="new" || op=="delete")"/$op" else if(id.isEmpty())"/list" else "/$id/$op"
        val ticket=++generation
        val project=id
        pending=true
        if(op!="state"){send.isEnabled=false;install.isEnabled=false;add.isEnabled=false;status.text="通信中…"}
        pool.execute{
            val result=runCatching{
                val data=post(path,msg)
                if(op=="apk"){
                    val f=File(cacheDir,"packages/$project-$msg.apk")
                    f.parentFile!!.mkdirs();f.writeBytes(data)
                    FileProvider.getUriForFile(this,packageName+".apk",f)
                }else JSONObject(String(data,Charsets.UTF_8))
            }
            runOnUiThread{
                if(isDestroyed || generation!=ticket)return@runOnUiThread
                pending=false;install.isEnabled=true;add.isEnabled=true
                var delay=4000L
                try{
                    val obj=result.getOrThrow()
                    if(obj is JSONObject){
                        if(op=="new"){open(obj.getString("id"));return@runOnUiThread}
                        if(op=="delete"){
                            if(obj.has("error")){
                                toast(if(obj.getString("error")=="busy") "処理が終わってから削除してください" else "すでに削除されています")
                                request("state")
                                return@runOnUiThread
                            }
                            toast("チャットを削除しました")
                        }
                        if(id.isEmpty())showList(obj)
                        else{
                            if(op=="send" && input.text.toString()==msg){input.setText("");saveDraft()}
                            val busy=obj.getBoolean("busy")
                            header.text=obj.getString("name")
                            pkg=obj.getString("package")
                            status.text="●  Debian   /   "+obj.getString("status")
                            if(busy)delay=1400
                            send.isEnabled=!busy;send.alpha=if(busy)0.5f else 1f
                            val builds=obj.getJSONArray("builds")
                            versions=List(builds.length()){builds.getInt(it)}
                            actions.visibility=if(versions.isEmpty()||busy)View.GONE else View.VISIBLE
                            install.text="インストール  v"+versions.lastOrNull()
                            render(obj)
                        }
                    }else if(active){
                        startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(obj as android.net.Uri,"application/vnd.android.package-archive").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
                    }
                }catch(e:Exception){
                    status.text="接続を確認してください · Termux で ~/start-studio"
                    android.util.Log.w("PocketStudio","Request failed",e)
                    send.isEnabled=false
                }
                if(active)handler.postDelayed(poll,delay)
            }
        }
    }
    private var closeSwipe:(()->Unit)?=null
    private fun swipeRow(box:View,p:JSONObject):View{
        val frame=FrameLayout(this)
        val width=dp(90)
        val red=Color.rgb(183,43,54)
        fun confirm(){
            closeSwipe?.invoke()
            if(p.getBoolean("busy")){toast("処理が終わってから削除してください");return}
            val dialog=android.app.AlertDialog.Builder(this)
                .setTitle("「"+p.getString("name")+"」を削除しますか？")
                .setMessage("チャットを一覧から削除し、会話・コード・APK を Debian に退避します。インストール済みのアプリは残ります。")
                .setNegativeButton("キャンセル",null)
                .setPositiveButton("削除"){_,_->request("delete",p.getString("id"))}
                .show()
            dialog.getButton(-1).setTextColor(red)
        }
        val remove=button("削除"){confirm()}.apply{
            background=shape(red)
            visibility=View.INVISIBLE
            contentDescription=p.getString("name")+" のチャットを削除"
        }
        frame.addView(remove,FrameLayout.LayoutParams(width-dp(6),-1,Gravity.END))
        frame.addView(box,FrameLayout.LayoutParams(-1,-2))
        val slop=ViewConfiguration.get(this).scaledTouchSlop
        var startX=0f
        var startY=0f
        var offset=0f
        var dragging=false
        var expanded=false
        fun settle(show:Boolean){
            expanded=show
            if(show)remove.visibility=View.VISIBLE
            box.animate().translationX(if(show)-width.toFloat() else 0f).setDuration(150)
                .withEndAction{if(!expanded)remove.visibility=View.INVISIBLE}.start()
            closeSwipe=if(show) ({settle(false)}) else null
        }
        box.setOnClickListener{
            if(closeSwipe!=null)closeSwipe?.invoke() else open(p.getString("id"))
        }
        box.setOnTouchListener{v,e->
            val dx=e.rawX-startX
            val dy=e.rawY-startY
            when(e.actionMasked){
                MotionEvent.ACTION_DOWN->{
                    if(!expanded)closeSwipe?.invoke()
                    v.animate().cancel()
                    startX=e.rawX;startY=e.rawY;offset=v.translationX;dragging=false
                }
                MotionEvent.ACTION_MOVE->{
                    if(!dragging && Math.abs(dx)>slop && Math.abs(dx)>Math.abs(dy)){
                        dragging=true
                        remove.visibility=View.VISIBLE
                        v.parent.requestDisallowInterceptTouchEvent(true)
                    }
                    if(dragging)v.translationX=(offset+dx).coerceIn(-width.toFloat(),0f)
                }
                MotionEvent.ACTION_UP->{
                    if(dragging)settle(v.translationX < -width*0.38f)
                    else if(Math.abs(dx)<=slop && Math.abs(dy)<=slop)v.performClick()
                }
                MotionEvent.ACTION_CANCEL->settle(expanded)
            }
            true
        }
        return frame
    }
    fun showList(state:JSONObject){
        val list=state.getJSONArray("projects")
        status.text="●  Debian  接続中     /     "+list.length()+" アプリ"
        if(last==list.toString())return
        last=list.toString();chat.removeAllViews()
        closeSwipe=null
        chat.addView(label("マイアプリ",18,ink,true).apply{pad(0,8)})
        chat.addView(label(if(list.length()==0)"「＋ 新規」からアプリを作成できます" else "左にスワイプしてチャットを削除",13,Color.DKGRAY).apply{pad(0,8)})
        for(i in 0 until list.length()){
            val p=list.getJSONObject(i)
            val box=linear();box.pad(16,16);box.background=shape(Color.WHITE)
            val title=linear(false);title.gravity=Gravity.CENTER_VERTICAL
            title.addView(label(p.getString("name"),18,ink,true),LinearLayout.LayoutParams(0,-2,1f))
            val stamp=java.text.SimpleDateFormat("M/d HH:mm",java.util.Locale.JAPAN).format(java.util.Date(p.getLong("updated")))
            title.addView(label(stamp,12,Color.DKGRAY))
            box.addView(title)
            box.addView(label(p.getString("preview").ifEmpty{"最初のメッセージを送る"},15,Color.DKGRAY).apply{
                pad(0,9);maxLines=2;ellipsize=android.text.TextUtils.TruncateAt.END})
            val v=p.getJSONArray("builds")
            val badge=if(p.getBoolean("busy"))p.getString("status") else if(v.length()==0)"未ビルド" else "APK  v"+v.getInt(v.length()-1)
            box.addView(label("$badge    ·    チャットを開く  ›",13,green,true))
            chat.addView(swipeRow(box,p),LinearLayout.LayoutParams(-1,-2).apply{bottomMargin=dp(12)})
        }
    }
    fun render(state:JSONObject){
        val list=state.getJSONArray("messages")
        if(last==list.toString())return
        last=list.toString();chat.removeAllViews()
        if(list.length()==0){
            chat.addView(label("何を作りますか？",22,ink,true).apply{pad(0,20)})
            chat.addView(label("1画面の Android アプリを作成します。\n例をタップして、内容を編集できます。",15))
            for(s in listOf("タップで数字が増えるカウンターを作って","背景を紺色にしてリセットボタンを追加して")){
                chat.addView(label(s,15,green,true).apply{
                    pad(14,16);background=shape(Color.WHITE);setOnClickListener{input.setText(s);input.setSelection(s.length)}
                },LinearLayout.LayoutParams(-1,-2).apply{topMargin=dp(14)})
            }
        }
        for(i in 0 until list.length()){
            val m=list.getJSONObject(i);val role=m.getString("role");val me=role=="You"
            val box=linear();box.pad(15,12);box.background=shape(if(me)Color.rgb(214,243,229) else Color.WHITE)
            box.addView(label(if(me)"あなた" else role,13,green,true))
            box.addView(label(m.getString("text"),16).apply{setTextIsSelectable(true);setLineSpacing(dp(3).toFloat(),1f)})
            chat.addView(box,LinearLayout.LayoutParams(-1,-2).apply{
                if(me)leftMargin=dp(26) else rightMargin=dp(18)
                topMargin=dp(10);bottomMargin=dp(3)
            })
        }
        scroll.post{scroll.fullScroll(View.FOCUS_DOWN)}
    }
}
