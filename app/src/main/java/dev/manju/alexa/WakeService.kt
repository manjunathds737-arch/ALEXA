package dev.manju.alexa

import android.app.*
import android.content.Intent
import android.media.*
import android.os.*
import android.speech.tts.TextToSpeech
import android.widget.Toast
import org.json.JSONObject
import org.vosk.Model
import org.vosk.Recognizer
import java.io.File
import java.util.Locale
import java.util.Date
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class WakeService : Service() {
    companion object {
        private const val MODEL="vosk-model-small-en-us-0.15"
        private const val CHANNEL="handsfree"
        private const val READY="Listening for Alexa"
        var foreground:MainActivity?=null
        @Volatile var active=false
            private set
        private var request:String?=null
        private var expires=0L
        @Synchronized private fun queue(value:String){
            request=value
            expires=SystemClock.elapsedRealtime()+60000
        }
        @Synchronized fun takeRequest():String? {
            val text=request
            request=null
            return if(SystemClock.elapsedRealtime()<expires) text else null
        }
    }
    private val main=Handler(Looper.getMainLooper())
    private val init=CountDownLatch(1)
    private var speaker:TextToSpeech?=null
    private var thread:Thread?=null
    private var lock:PowerManager.WakeLock?=null
    private val notifications by lazy { getSystemService(NotificationManager::class.java)!! }
    @Volatile private var running=false
    @Volatile private var ready=false

    override fun onBind(intent:Intent?) = null
    private fun notification(status:String):Notification {
        val open=PendingIntent.getActivity(this,1,
            Intent(this,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE)
        val stop=PendingIntent.getService(this,2,Intent(this,WakeService::class.java).setAction("STOP"),PendingIntent.FLAG_IMMUTABLE)
        return Notification.Builder(this,CHANNEL).setContentTitle("ALEXA · Hands-free")
            .setContentText(status).setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setVisibility(Notification.VISIBILITY_PUBLIC).setContentIntent(open)
            .setOngoing(true).setOnlyAlertOnce(true)
            .addAction(Notification.Action.Builder(android.R.drawable.ic_delete,"Stop",stop).build()).build()
    }
    private fun status(msg:String){
        main.post { if(running) notifications.notify(17,notification(msg)) }
    }
    override fun onStartCommand(intent:Intent?, flags:Int, id:Int):Int {
        if(intent?.action=="STOP"){
            running=false
            stopSelf()
            return START_NOT_STICKY
        }
        if(thread!=null) return START_NOT_STICKY
        notifications.createNotificationChannel(NotificationChannel(CHANNEL,"Voice listening",NotificationManager.IMPORTANCE_LOW))
        if(!notifications.areNotificationsEnabled() || notifications.getNotificationChannel(CHANNEL)?.importance==NotificationManager.IMPORTANCE_NONE){
            Toast.makeText(this,"Enable hands-free notifications first",Toast.LENGTH_LONG).show()
            stopSelf()
            return START_NOT_STICKY
        }
        try {
            startForeground(17,notification("Preparing offline speech…"))
            running=true
            active=true
            lock=getSystemService(PowerManager::class.java)!!.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK,"Alexa:Voice")
            lock?.acquire()
            speaker=TextToSpeech(this){ ready=it==TextToSpeech.SUCCESS;init.countDown() }
            thread=Thread({
                try {
                    init.await(10,TimeUnit.SECONDS)
                    check(ready)
                    val tts=checkNotNull(speaker)
                    val voice=tts.voices?.filter{it.locale.language=="en" && !it.isNetworkConnectionRequired}
                        ?.maxByOrNull{if(it.locale.country=="IN") 2 else if(it.locale.country=="US") 1 else 0}
                    check(voice!=null && tts.setVoice(voice)==TextToSpeech.SUCCESS)
                    val dir=installModel()
                    if(running) Model(dir.absolutePath).use { model ->
                        Recognizer(model,16000f).use { recognizer -> listen(recognizer,tts) }
                    }
                } catch(e:Throwable){
                    if(running) main.post {Toast.makeText(applicationContext,
                        "Voice stopped. Check offline English voice, microphone and storage.",Toast.LENGTH_LONG).show()}
                } finally { stopSelf() }
            },"AlexaVoice").also { it.start() }
        } catch(e:Exception){
            Toast.makeText(this,"Cannot start microphone. Check permissions.",Toast.LENGTH_LONG).show()
            stopSelf()
        }
        return START_NOT_STICKY
    }

    private fun installModel():File = synchronized(WakeService::class.java) {
        val target=File(filesDir,MODEL)
        val marker=File(target,".complete")
        if(!marker.exists()){
            fun copy(path:String,out:File){
                check(running)
                val entries=assets.list(path) ?: error("Missing model")
                if(entries.isEmpty()) assets.open(path).use { input -> out.outputStream().use { input.copyTo(it) } }
                else {
                    out.mkdirs()
                    entries.forEach{copy("$path/$it",File(out,it))}
                }
            }
            copy(MODEL,target)
            marker.createNewFile()
        }
        target
    }

    @Suppress("MissingPermission")
    private fun listen(rec:Recognizer,tts:TextToSpeech){
        val min=AudioRecord.getMinBufferSize(16000,AudioFormat.CHANNEL_IN_MONO,AudioFormat.ENCODING_PCM_16BIT)
        require(min>0)
        val mic=AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION,16000,AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,maxOf(16000,min*2))
        val samples=ShortArray(1600)
        var deadline=0L
        var muteUntil=0L
        var reviewUntil=0L
        fun say(text:String){
            check(tts.speak(text,TextToSpeech.QUEUE_FLUSH,null,"voice")==TextToSpeech.SUCCESS)
            muteUntil=SystemClock.elapsedRealtime()+550
            rec.reset()
        }
        try {
            mic.startRecording()
            check(mic.recordingState==AudioRecord.RECORDSTATE_RECORDING)
            status(READY)
            while(running){
                val n=mic.read(samples,0,samples.size)
                check(n>0)
                val now=SystemClock.elapsedRealtime()
                if(!running) break
                if(reviewUntil>0 && now>reviewUntil){
                    takeRequest()
                    reviewUntil=0
                    if(deadline==0L) status(READY)
                }
                if(tts.isSpeaking){muteUntil=now+250;continue}
                if(now<muteUntil) continue
                if(deadline!=0L && now>deadline){
                    deadline=0L
                    rec.reset()
                    status(READY)
                    continue
                }
                if(!rec.acceptWaveForm(samples,n)) continue
                val text=JSONObject(rec.result).optString("text").trim().lowercase(Locale.US)
                if(text.isBlank() || !running) continue
                if(deadline==0L){
                    if(text in setOf("alexa","hey alexa","alex a","hey alex a","hey alex")){
                        status("Listening for your command")
                        say("Yes Manju, how can I help?")
                        deadline=now+14000
                    }
                    continue
                }
                deadline=0L
                val answer=when(text){
                    "stop listening","stop listening now" -> { running=false;break }
                    "cancel","never mind" -> "Cancelled"
                    "time","tell me the time","what is the time","what time is it","what's the time" ->
                        android.text.format.DateFormat.getTimeFormat(this).format(Date())
                    "date","today's date","what is the date","what is today's date" ->
                        android.text.format.DateFormat.getLongDateFormat(this).format(Date())
                    "volume up","volume down" -> {
                        val up=text=="volume up"
                        getSystemService(AudioManager::class.java)!!.adjustStreamVolume(AudioManager.STREAM_MUSIC,
                            if(up) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER,0)
                        if(up) "Volume up" else "Volume down"
                    }
                    else -> {
                        queue(text.take(500))
                        reviewUntil=now+60000
                        main.post {
                            if(running) {
                                val current=foreground
                                if(current!=null) current.review()
                            }
                        }
                        "Open the app to review your request."
                    }
                }
                status(if(reviewUntil>now) "Tap to review · Listening for Alexa" else READY)
                say(answer)
            }
        } finally {
            samples.fill(0)
            runCatching{mic.stop()}
            mic.release()
        }
    }
    override fun onDestroy(){
        running=false
        active=false
        thread?.interrupt()
        takeRequest()
        speaker?.stop()
        speaker?.shutdown()
        if(lock?.isHeld==true) lock?.release()
        stopForeground(STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }
}
