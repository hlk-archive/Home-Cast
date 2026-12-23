package io.github.litecast.tv

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.pm.PackageManager
import android.net.wifi.p2p.*
import android.os.*
import android.view.*
import android.widget.*
import androidx.media3.common.*
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.extractor.ts.TsExtractor
import io.github.jqssun.airplay.R
import io.github.litecast.AppLanguage
import kotlin.concurrent.thread

@android.annotation.TargetApi(34)
@SuppressLint("MissingPermission")
internal class WindowsCast : Activity() {
    private lateinit var status: TextView
    private lateinit var screen: SurfaceView
    private val handler = Handler(Looper.getMainLooper())
    private var channel:WifiP2pManager.Channel?=null
    private val wifi by lazy { getSystemService(WifiP2pManager::class.java) }
    private var player:ExoPlayer?=null
    private var session:WfdSession?=null
    private var stopped=false
    override fun attachBaseContext(base:Context) = super.attachBaseContext(AppLanguage.wrap(base))
    override fun onCreate(state:Bundle?) {
        super.onCreate(state)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        screen=SurfaceView(this)
        status=TextView(this).apply {
            gravity=Gravity.CENTER
            textSize=21f
            setTextColor(-1)
            setPadding(60,30,60,30)
            setText(R.string.win_connect)
        }
        setContentView(FrameLayout(this).apply { addView(screen); addView(status) })
        when {
            wifi==null -> status.setText(R.string.win_wifi)
            checkSelfPermission(Manifest.permission.CONFIGURE_WIFI_DISPLAY)!=PackageManager.PERMISSION_GRANTED ->
                status.setText(R.string.win_denied)
            checkSelfPermission(Manifest.permission.NEARBY_WIFI_DEVICES)!=PackageManager.PERMISSION_GRANTED ->
                requestPermissions(arrayOf(Manifest.permission.NEARBY_WIFI_DEVICES),1)
            else -> startSink()
        }
    }
    override fun onRequestPermissionsResult(code:Int,permissions:Array<out String>,results:IntArray) {
        super.onRequestPermissionsResult(code,permissions,results)
        if (!stopped && results.firstOrNull()==PackageManager.PERMISSION_GRANTED) startSink()
        else status.setText(R.string.win_wifi)
    }
    private fun action(block:()->Unit)=object:WifiP2pManager.ActionListener {
        override fun onSuccess() {
            if (!stopped) runCatching(block).onFailure { end(R.string.win_wifi) }
        }
        override fun onFailure(reason:Int) = end(R.string.win_wifi)
    }
    private fun startSink() {
        runCatching {
            val manager=wifi!!
            val ch=manager.initialize(this,mainLooper) { end(R.string.win_wifi) } ?: error("Wi-Fi Direct")
            channel=ch
            manager.setWfdInfo(ch,WifiP2pWfdInfo().apply {
                setEnabled(true)
                setDeviceType(WifiP2pWfdInfo.DEVICE_TYPE_PRIMARY_SINK)
                setSessionAvailable(true)
                setMaxThroughput(50)
                setControlPort(7236)
            },action {
                manager.discoverPeers(ch,action {
                    status.setText(R.string.win_wait)
                    poll()
                })
            })
        }.onFailure { end(R.string.win_wifi) }
    }
    private fun poll() {
        val ch=channel ?: return
        runCatching {
            wifi!!.requestGroupInfo(ch) { group ->
                if (stopped || session!=null) return@requestGroupInfo
                val peer=if (group?.isGroupOwner==true) group.clientList.firstOrNull {
                    it.wfdInfo?.deviceType in listOf(0,3)
                } else group?.owner
                if (peer?.wfdInfo?.deviceType !in listOf(0,3)) {
                    handler.postDelayed({ poll() },1000)
                } else runCatching {
                    wifi!!.requestConnectionInfo(ch) { info ->
                        if (stopped || session!=null) return@requestConnectionInfo
                        val ip=if (!info.isGroupOwner) info.groupOwnerAddress
                            else if (Build.VERSION.SDK_INT>=35) peer?.ipAddress else return@requestConnectionInfo end(R.string.win_wifi)
                        if (ip==null) handler.postDelayed({ poll() },1000)
                        else runCatching {
                            val s=WfdSession(ip,peer?.wfdInfo?.controlPort?.takeIf { it>0 } ?: 7236)
                            session=s
                            status.setText(R.string.win_connect)
                            thread(name="Miracast-RTSP") {
                                try {
                                    s.run { input -> handler.post { if (!stopped) play(input) } }
                                } catch (_:Exception) {
                                    // A disconnect or unsupported negotiation ends this foreground session.
                                } finally { handler.post { end(R.string.win_end) } }
                            }
                        }.onFailure { end(R.string.win_end) }
                    }
                }.onFailure { end(R.string.win_wifi) }
            }
        }.onFailure { end(R.string.win_wifi) }
    }
    private fun play(input:RtpStream) {
        val source=ProgressiveMediaSource.Factory({ input },
            DefaultExtractorsFactory().setTsExtractorMode(TsExtractor.MODE_SINGLE_PMT))
            .createMediaSource(MediaItem.fromUri("wfd://local/stream.ts"))
        player=ExoPlayer.Builder(this).build().also { p ->
            p.addListener(object:Player.Listener {
                override fun onRenderedFirstFrame() { status.visibility=View.GONE }
                override fun onPlayerError(error:PlaybackException) { handler.post { end(R.string.win_end) } }
            })
            p.setVideoSurfaceView(screen)
            p.setMediaSource(source)
            p.prepare()
            p.play()
        }
    }
    private fun end(message:Int) {
        if (stopped) return
        stopped=true
        handler.removeCallbacksAndMessages(null)
        status.visibility=View.VISIBLE
        status.setText(message)
        runCatching { session?.close() }
        player?.release()
        channel?.let { ch ->
            runCatching { wifi?.stopPeerDiscovery(ch,null) }
            runCatching { wifi?.setWfdInfo(ch,WifiP2pWfdInfo().apply { setEnabled(false) },null) }
            ch.close()
        }
        channel=null
    }
    override fun onStop() {
        end(R.string.win_end)
        super.onStop()
        finish()
    }
}
