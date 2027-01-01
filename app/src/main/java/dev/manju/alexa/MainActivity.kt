package dev.manju.alexa

import android.app.Activity
import android.content.*
import android.content.pm.PackageManager
import android.hardware.camera2.*
import android.media.AudioManager
import android.net.Uri
import android.os.Bundle
import android.provider.*
import android.speech.RecognizerIntent
import android.speech.tts.TextToSpeech
import android.webkit.*
import org.json.JSONObject
import java.util.Locale

class MainActivity : Activity() {
    private lateinit var web: WebView
    private var voice: TextToSpeech? = null
    private var light = false
    private var pending = "on"
    private var speechLanguage = "en-IN"

    private fun startSpeech(language: String) {
        speechLanguage = language.ifBlank { "en-IN" }
        if (WakeService.active) { emit("Stop hands-free mode in Settings before tapping the microphone."); return }
        if (checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(android.Manifest.permission.RECORD_AUDIO), 9); return
        }
        voice?.stop()
        try {
            startActivityForResult(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE, speechLanguage)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, speechLanguage)
                .putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, false)
                .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1), 4)
        } catch (e: ActivityNotFoundException) { emit("Speech recognition unavailable. Update the Google app and Speech Services.") }
    }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        web = WebView(this)
        setContentView(web)
        web.setOnApplyWindowInsetsListener { view, i ->
            view.setPadding(i.systemWindowInsetLeft,i.systemWindowInsetTop,i.systemWindowInsetRight,i.systemWindowInsetBottom)
            i.consumeSystemWindowInsets()
        }
        web.requestApplyInsets()
        voice = TextToSpeech(this) {}
        web.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            allowFileAccess = false
            allowContentAccess = false
        }
        web.webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView, url: String) {
                loaded = true
                review()
            }
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest) = true
        }
        web.webChromeClient = WebChromeClient()
        web.addJavascriptInterface(Phone(),"Phone")
        web.loadDataWithBaseURL("https://appassets.androidplatform.net/", assets.open("index.html").bufferedReader().use { it.readText() }, "text/html","UTF-8",null)
    }

    private var loaded=false
    internal fun review(){
        if(!loaded || getSystemService(android.app.KeyguardManager::class.java)!!.isDeviceLocked) return
        WakeService.takeRequest()?.let { emit(it,"heard") }
    }
    override fun onResume(){
        super.onResume()
        WakeService.foreground=this
        review()
    }
    override fun onPause(){
        if(WakeService.foreground===this) WakeService.foreground=null
        super.onPause()
    }
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        review()
    }
    private fun enableVoice(ask:Boolean){
        val permissions=mutableListOf(android.Manifest.permission.RECORD_AUDIO)
        if(android.os.Build.VERSION.SDK_INT>=33) permissions.add(android.Manifest.permission.POST_NOTIFICATIONS)
        val missing=permissions.filter{checkSelfPermission(it)!=PackageManager.PERMISSION_GRANTED}
        if(missing.isNotEmpty()){
            if(ask) requestPermissions(missing.toTypedArray(),8)
            else emit("Allow microphone and notifications in app permissions to start.")
            return
        }
        try {
            voice?.stop()
            startForegroundService(Intent(this,WakeService::class.java))
            emit("Starting. Wait for the listening notification.")
        }catch(e:Exception){emit("Open the app and try again.")}
    }

    private fun emit(message:String, fn:String="notice") {
        web.evaluateJavascript("window.$fn("+JSONObject.quote(message)+")",null)
    }
    private fun torch(value:String) {
        if(checkSelfPermission(android.Manifest.permission.CAMERA)!=PackageManager.PERMISSION_GRANTED){
            pending=value
            requestPermissions(arrayOf(android.Manifest.permission.CAMERA),5)
            return
        }
        val manager=getSystemService(CameraManager::class.java)!!
        val id=manager.cameraIdList.first { manager.getCameraCharacteristics(it)[CameraCharacteristics.FLASH_INFO_AVAILABLE]==true }
        val enable=if(value=="toggle") !light else value=="on"
        manager.setTorchMode(id,enable)
        light=enable
        emit(if(light) "Flashlight on" else "Flashlight off")
    }
    inner class Phone {
        @JavascriptInterface fun action(key:String,arg:String) {
            runOnUiThread {
                try {
                    when(key) {
                        "start" -> enableVoice(true)
                        "end" -> {
                            stopService(Intent(this@MainActivity,WakeService::class.java))
                            emit("Listening stopped")
                        }
                        "voice" -> startSpeech(arg)
                        "say" -> {
                            voice?.language=Locale.forLanguageTag(arg.substringBefore('|'))
                            voice?.speak(arg.substringAfter('|').take(3500),TextToSpeech.QUEUE_FLUSH,null,"reply")
                        }
                        "stop" -> voice?.stop()
                        "camera" -> startActivity(Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA))
                        "settings" -> startActivity(Intent(Settings.ACTION_SETTINGS))
                        "call" -> startActivity(Intent(Intent.ACTION_DIAL,Uri.fromParts("tel",arg.filter { it.isDigit() || it=='+' },null)))
                        "alarm" -> startActivity(Intent(AlarmClock.ACTION_SET_ALARM)
                            .putExtra(AlarmClock.EXTRA_HOUR,arg.substringBefore(':').toInt())
                            .putExtra(AlarmClock.EXTRA_MINUTES,arg.substringAfter(':').take(2).toInt())
                            .putExtra(AlarmClock.EXTRA_MESSAGE,arg.drop(6).ifBlank { "ALEXA" })
                            .putExtra(AlarmClock.EXTRA_SKIP_UI,false))
                        "timer" -> startActivity(Intent(AlarmClock.ACTION_SET_TIMER)
                            .putExtra(AlarmClock.EXTRA_LENGTH,arg.toInt().coerceIn(1,86400))
                            .putExtra(AlarmClock.EXTRA_SKIP_UI,false))
                        "volume" -> getSystemService(AudioManager::class.java)!!.adjustStreamVolume(AudioManager.STREAM_MUSIC,
                            if(arg=="up") AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER,AudioManager.FLAG_SHOW_UI)
                        "torch" -> torch(arg)
                        "open" -> {
                            val launcher=Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                            val app=packageManager.queryIntentActivities(launcher,0).firstOrNull {
                                it.loadLabel(packageManager).toString().equals(arg,true)
                            }
                            val launch=app?.let { packageManager.getLaunchIntentForPackage(it.activityInfo.packageName) }
                            if(launch==null) emit("Can't find that app. Use its full home screen name.") else startActivity(launch)
                        }
                    }
                } catch(e:Exception){emit("Unavailable. Check the phone app and permissions.")}
            }
        }
    }
    override fun onRequestPermissionsResult(code:Int,names:Array<out String>,results:IntArray) {
        super.onRequestPermissionsResult(code,names,results)
        if(code==9){
            if(results.firstOrNull()==PackageManager.PERMISSION_GRANTED) startSpeech(speechLanguage)
            else emit("Microphone permission denied. Allow it in Android Settings.")
            return
        }
        if(code==8){enableVoice(false);return}
        if(code==5 && results.firstOrNull()==PackageManager.PERMISSION_GRANTED) {
            try { torch(pending) } catch(e:Exception){emit("Flashlight unavailable")}
        } else emit("Camera permission denied")
    }
    override fun onActivityResult(code:Int,result:Int,data:Intent?) {
        super.onActivityResult(code,result,data)
        if(code==4) {
            val words = if(result==RESULT_OK) data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull() else null
            if(!words.isNullOrBlank()) emit(words,"heard")
            else emit("No speech received. Check Google voice search, internet and the language in ALEXA Settings, then retry.")
        }
    }
    override fun onBackPressed() {
        web.evaluateJavascript("window.backHome && window.backHome()") { if(it!="true") finish() }
    }
    override fun onDestroy() {
        voice?.shutdown()
        web.destroy()
        super.onDestroy()
    }
}
