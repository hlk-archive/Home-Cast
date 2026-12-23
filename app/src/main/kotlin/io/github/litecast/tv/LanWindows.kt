package io.github.litecast.tv

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.graphics.BitmapFactory
import android.os.Bundle
import android.view.*
import android.widget.*
import androidx.media3.common.*
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.extractor.ts.TsExtractor
import io.github.litecast.AppLanguage
import io.github.litecast.diagnostics.LanIpSelector
import java.io.*
import java.net.*
import java.util.concurrent.*
import kotlin.concurrent.thread

/** A foreground-only, explicitly approved connection on the selected LAN interface. */
internal class LanWindows: Activity() {
    private lateinit var label:TextView
    private lateinit var screen:SurfaceView
    private lateinit var picture:ImageView
    private val zh by lazy { AppLanguage.current(this)=="zh" }
    private fun tr(a:String,b:String)=if(zh) a else b
    @Volatile private var closed=false
    @Volatile private var server:ServerSocket?=null
    @Volatile private var client:Socket?=null
    @Volatile private var wfd:WfdSession?=null
    private var player:ExoPlayer?=null
    private var dialog:AlertDialog?=null
    override fun attachBaseContext(base:Context)=super.attachBaseContext(AppLanguage.wrap(base))
    private fun ui(block:()->Unit)=runOnUiThread { if (!closed) block() }
    override fun onCreate(state:Bundle?) {
        super.onCreate(state)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        screen=SurfaceView(this)
        picture=ImageView(this).apply { scaleType=ImageView.ScaleType.FIT_CENTER }
        label=TextView(this).apply { gravity=Gravity.CENTER; textSize=20f; setTextColor(-1); setPadding(40,20,40,20) }
        setContentView(FrameLayout(this).apply { setBackgroundColor(0xff0a1322.toInt());addView(screen);addView(picture);addView(label) })
        thread(name="HomeCast-MS-MICE") {
            try { listen() } catch (_:Exception) {
                ui { label.text=tr("局域网不可用或 7250 端口已占用，请返回重试。","LAN unavailable or port 7250 busy. Go back and retry.") }
            }
        }
    }
    private fun listen() {
        val ip=LanIpSelector.findLanIpv4(this) ?: error("LAN")
        val random=java.security.SecureRandom()
        ServerSocket().use { listener ->
            server=listener
            listener.reuseAddress=true
            listener.bind(InetSocketAddress(ip,7250),3)
            var note=""
            while(!closed) {
                val pin=(100000+random.nextInt(900000)).toString()
                val title=note+tr("Windows 局域网投屏","Windows LAN projection")+"\n\n$ip     ·     "+tr("连接码 ","Code ")+pin+
                    tr("\n\n在电脑打开 Home Cast Windows 发送端，输入上面的地址和连接码。\n仅限可信局域网，直连仅传画面。返回键停止。\nMS-MICE 就绪 · 此模式不会让 Win + K 自动发现电视。",
                       "\n\nEnter this IP and code in the Home Cast Windows sender.\nTrusted networks only. Direct mode shares video only. Back stops sharing.\nMS-MICE ready. This mode does not advertise to Win + K.")
                ui { label.visibility=View.VISIBLE; label.text=title; picture.setImageDrawable(null) }
                val socket=listener.accept()
                client=socket
                if(closed) { socket.close(); return }
                try {
                    socket.use {
                        require(it.inetAddress.isSiteLocalAddress && it.inetAddress!=it.localAddress)
                        it.soTimeout=6000
                        it.tcpNoDelay=true
                        val raw=BufferedInputStream(it.getInputStream())
                        val input=DataInputStream(raw)
                        raw.mark(4)
                        val magic=input.readInt()
                        raw.reset()
                        val addr=it.inetAddress.hostAddress ?: error("IP")
                        if(magic==0x48434a31) {
                            input.readInt()
                            val key=ByteArray(6)
                            input.readFully(key)
                            if (String(key,Charsets.US_ASCII)!=pin) { Thread.sleep(500);continue }
                            if(!approve(addr)) continue
                            it.getOutputStream().write(1)
                            direct(input,it.getOutputStream())
                        } else {
                            val first=Mice.read(input)
                            val ready=if(first.command==4) Mice.read(input) else first
                            require(ready.command==1 && ready.source.contentEquals(first.source))
                            if(!approve(addr)) continue
                            val stream=WfdSession(it.inetAddress,ready.port)
                            wfd=stream
                            if(closed) { stream.close();return }
                            it.soTimeout=0
                            thread(name="MS-MICE stop",isDaemon=true) {
                                try {
                                    val end=Mice.read(input)
                                    if(end.command==2 && end.source.contentEquals(ready.source)) stream.close()
                                } catch (_:Exception) { /* RTSP can outlive the control connection */ }
                            }
                            stream.use { s -> s.run { data -> ui { play(data) } } }
                        }
                    }
                    note=tr("连接已结束\n","Disconnected\n")
                } catch (_:Exception) {
                    note=tr("连接已结束或格式不支持\n","Disconnected or format unsupported\n")
                } finally {
                    client=null
                    wfd=null
                    ui { player?.release();player=null }
                }
            }
        }
    }
    private fun approve(addr:String):Boolean {
        val result=ArrayBlockingQueue<Boolean>(1)
        ui {
            dialog=AlertDialog.Builder(this).setMessage(tr("允许来自 $addr 的投屏？","Allow projection from $addr?"))
                .setPositiveButton(android.R.string.ok) { _,_->result.offer(true) }
                .setNegativeButton(android.R.string.cancel) { _,_->result.offer(false) }
                .setOnCancelListener { result.offer(false) }.show()
        }
        val ok=result.poll(25,TimeUnit.SECONDS)==true
        ui { dialog?.dismiss();dialog=null }
        return ok && !closed
    }
    private fun direct(input:DataInputStream,out:OutputStream) {
        val buffer=ByteArray(1500000)
        while(!closed) {
            val size=input.readInt()
            if(size==0) return
            require(size in 4..buffer.size)
            input.readFully(buffer,0,size)
            val bounds=BitmapFactory.Options().apply { inJustDecodeBounds=true }
            BitmapFactory.decodeByteArray(buffer,0,size,bounds)
            require(bounds.outMimeType=="image/jpeg" && bounds.outWidth in 1..1280 && bounds.outHeight in 1..720)
            val frame=BitmapFactory.decodeByteArray(buffer,0,size) ?: error("JPEG")
            val displayed=CountDownLatch(1)
            ui { label.visibility=View.GONE; picture.setImageBitmap(frame); displayed.countDown() }
            if(!displayed.await(2,TimeUnit.SECONDS)) return
            out.write(1)
        }
    }
    private fun play(data:RtpStream) {
        val source=ProgressiveMediaSource.Factory({ data },
            DefaultExtractorsFactory().setTsExtractorMode(TsExtractor.MODE_SINGLE_PMT))
            .createMediaSource(MediaItem.fromUri("wfd://local/stream.ts"))
        player=ExoPlayer.Builder(this).build().also { p ->
            p.addListener(object:Player.Listener {
                override fun onRenderedFirstFrame() { label.visibility=View.GONE }
                override fun onPlayerError(error:PlaybackException) { runCatching { wfd?.close() } }
            })
            p.setVideoSurfaceView(screen)
            p.setMediaSource(source)
            p.prepare()
            p.play()
        }
    }
    override fun onStop() {
        closed=true
        dialog?.dismiss()
        runCatching { server?.close() }
        runCatching { client?.close() }
        runCatching { wfd?.close() }
        player?.release()
        super.onStop()
        finish()
    }
}
