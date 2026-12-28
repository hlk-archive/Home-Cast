/*
 * Home Cast (2026).
 * SPDX-License-Identifier: GPL-3.0-only
 */
package io.github.litecast.tv

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.pm.PackageManager
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Bundle
import android.view.*
import android.widget.*
import androidx.media3.common.*
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.extractor.ts.TsExtractor
import io.github.jqssun.airplay.Prefs
import io.github.jqssun.airplay.get
import io.github.litecast.AppLanguage
import io.github.litecast.diagnostics.LanIpSelector
import java.net.Inet4Address
import java.net.InetAddress
import java.util.UUID
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/** Unified application-side Windows receiver, alive only while this page is open. */
internal class WindowsCast:Activity() {
    private lateinit var label:TextView
    private lateinit var screen:SurfaceView
    private val zh by lazy { AppLanguage.current(this)=="zh" }
    private fun tr(a:String,b:String)=if(zh)a else b
    @Volatile private var closed=false
    @Volatile private var lan:LanWindows?=null
    @Volatile private var mdns:MiceMdns?=null
    @Volatile private var wfd:WfdSession?=null
    private var discovery:WindowsDiscovery?=null
    private var player:ExoPlayer?=null
    private var dialog:AlertDialog?=null
    private var multicast:WifiManager.MulticastLock?=null
    private var nsd:NsdManager?=null
    private var registration:NsdManager.RegistrationListener?=null
    private var identity:MiceIdentity?=null
    private var pendingPermission=false
    private var dnsState="starting"
    private var wifiState="starting"
    private var sessionState="waiting"
    private var videoVisible=false
    override fun attachBaseContext(base:Context)=super.attachBaseContext(AppLanguage.wrap(base))
    private fun ui(block:()->Unit)=runOnUiThread { if(!closed)block() }

    override fun onCreate(savedInstanceState:Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        screen=SurfaceView(this)
        label=TextView(this).apply {
            gravity=Gravity.CENTER;textSize=20f;setTextColor(-1);setPadding(40,20,40,20)
        }
        setContentView(FrameLayout(this).apply {
            setBackgroundColor(0xff0a1322.toInt());addView(screen);addView(label)
        })
        val prefs=getSharedPreferences(Prefs.NAME,Context.MODE_PRIVATE)
        val name=prefs[Prefs.SERVER_NAME]
        val id=runCatching { UUID.fromString(prefs.getString("homecast_mice_container_id",null)) }.getOrElse {
            UUID.randomUUID().also { prefs.edit().putString("homecast_mice_container_id",it.toString()).apply() }
        }
        multicast=runCatching {
            (applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager)
                .createMulticastLock("HomeCast-MS-MICE").apply { setReferenceCounted(false);acquire() }
        }.getOrNull()
        refresh()
        thread(name="HomeCast-MS-MICE-listener") {
            try {
                val addr=InetAddress.getByName(LanIpSelector.findLanIpv4(this) ?: error("LAN")) as Inet4Address
                val who=MiceIdentity(name,id,addr)
                val server=LanWindows(addr)
                lan=server
                if(closed) { server.close();return@thread }
                val responder=runCatching { MiceMdns(who) }.getOrNull()
                mdns=responder
                if(closed){responder?.close();server.close();return@thread}
                ui {
                    identity=who
                    if(responder!=null) {
                        dnsState="published";startDiscovery(who)
                    } else {
                        dnsState="fallback";wifiState="dns";registerNsd(who)
                    }
                    refresh()
                }
                server.use { receiver ->
                    receiver.listen(::approve,{ peer,port ->
                        val stream=WfdSession(peer,port)
                        wfd=stream
                        object:LanWindows.Projection {
                            override fun run()=stream.run { data -> ui { play(data) } }
                            override fun close(){stream.close()}
                        }
                    },{ state ->
                        ui {
                            sessionState=state
                            if(state!="negotiating") {
                                videoVisible=false
                                player?.release();player=null;wfd=null
                            }
                            refresh()
                        }
                    })
                }
            } catch(_:Exception) {
                ui { sessionState="unavailable";refresh() }
            }
        }
    }

    private fun startDiscovery(who:MiceIdentity) {
        if(Build.VERSION.SDK_INT>=33 &&
            checkSelfPermission("android.permission.OVERRIDE_WIFI_CONFIG")==PackageManager.PERMISSION_GRANTED &&
            checkSelfPermission(Manifest.permission.NEARBY_WIFI_DEVICES)!=PackageManager.PERMISSION_GRANTED) {
            pendingPermission=true
            requestPermissions(arrayOf(Manifest.permission.NEARBY_WIFI_DEVICES),100)
            return
        }
        discovery=WindowsDiscovery(this,who) { wifiState=it;refresh() }.also { it.start() }
    }

    override fun onRequestPermissionsResult(code:Int,permissions:Array<out String>,results:IntArray) {
        super.onRequestPermissionsResult(code,permissions,results)
        if(code==100) {
            pendingPermission=false
            if(results.firstOrNull()==PackageManager.PERMISSION_GRANTED)identity?.let(::startDiscovery)
            else { wifiState="nearby";refresh() }
        }
    }

    /** Public Android DNS-SD fallback if the OS already owns UDP 5353. */
    private fun registerNsd(who:MiceIdentity) {
        runCatching {
            val manager=getSystemService(Context.NSD_SERVICE) as NsdManager
            nsd=manager
            val info=NsdServiceInfo().apply {
                serviceName=who.friendlyName
                serviceType="_display._tcp."
                port=7250
                setAttribute("container_id",who.container)
            }
            val listener=object:NsdManager.RegistrationListener {
                override fun onServiceRegistered(serviceInfo:NsdServiceInfo) { ui { dnsState="published-nsd";refresh() } }
                override fun onRegistrationFailed(serviceInfo:NsdServiceInfo,errorCode:Int) { ui { dnsState="failed:$errorCode";refresh() } }
                override fun onServiceUnregistered(serviceInfo:NsdServiceInfo) {}
                override fun onUnregistrationFailed(serviceInfo:NsdServiceInfo,errorCode:Int) {}
            }
            registration=listener
            manager.registerService(info,NsdManager.PROTOCOL_DNS_SD,listener)
        }.onFailure { dnsState="failed";refresh() }
    }

    private fun refresh() {
        if(closed||videoVisible)return
        val who=identity
        val dns=when(dnsState) {
            "published" -> tr("已发布 · _display._tcp.local","Published · _display._tcp.local")
            "published-nsd" -> tr("已发布 · Android DNS-SD","Published · Android DNS-SD")
            "starting","fallback" -> tr("启动中","Starting")
            else -> tr("发布失败 ($dnsState)","Publication failed ($dnsState)")
        }
        val wifi=when(wifiState) {
            "configured" -> tr("发现报文已交给无线驱动，等待 Windows 搜索","Discovery IEs submitted to Wi-Fi driver")
            "api" -> tr("此 Fire OS 版本无应用报文接口","This Fire OS lacks the vendor IE API")
            "hardware" -> tr("无线驱动未声明 Wi-Fi Direct 支持","Wi-Fi Direct feature unavailable")
            "privilege" -> tr("系统未授予底层无线发现权限","Firmware has not granted Wi-Fi discovery permission")
            "nearby" -> tr("缺少附近设备权限","Nearby devices permission missing")
            "unsupported","dns" -> tr("无法配置发现报文","Vendor IE publication unavailable")
            "starting" -> tr("正在检查","Checking")
            else -> tr("驱动拒绝或发现已停止 ($wifiState)","Driver rejected or discovery stopped ($wifiState)")
        }
        val session=when(sessionState) {
            "negotiating" -> tr("正在协商 RTSP 视频…","Negotiating RTSP video…")
            "denied" -> tr("已拒绝连接","Connection declined")
            "security" -> tr("电脑要求加密或 PIN，本版仅支持未加密会话","PC requires encryption or PIN; only baseline sessions supported")
            "ended" -> tr("投屏已结束，可重新连接","Projection ended; ready for another connection")
            "failed" -> tr("连接或协议协商失败，可重新尝试","Connection or negotiation failed; retry")
            "unavailable" -> tr("无法监听 TCP 7250，请检查局域网或端口","Unable to listen on TCP 7250; check LAN or port")
            else -> tr("等待 Windows 发起连接","Waiting for a Windows projection request")
        }
        val advice=if(wifiState=="configured") tr("在电脑按 Win + K，选择电视。连接时在电视确认。","Press Win + K on your PC and choose the TV. Approve on the TV.")
            else tr("如果 Win + K 搜不到电视，当前固件可能禁止无线发现。局域网广告已就绪时仍监听连接。","If Win + K cannot find this TV, the firmware may block wireless discovery. The LAN receiver still listens when available.")
        label.visibility=View.VISIBLE
        label.text="Home Cast  ·  Windows\n\n"+(who?.friendlyName ?: "")+"   "+(who?.ip?.hostAddress ?: "")+"\n\n"+
            tr("微软 MS-MICE：","MS-MICE: ")+(if(who!=null)tr("TCP 7250 已监听","TCP 7250 listening") else tr("未就绪","Not ready"))+"\n"+
            tr("局域网发现：","LAN discovery: ")+dns+"\n"+
            tr("Wi-Fi 发现：","Wi-Fi discovery: ")+wifi+"\n\n"+session+"\n"+advice+"\n"+
            tr("仅可信局域网 · 返回键停止","Trusted LAN only · Back stops reception")
    }

    private fun approve(name:String,address:InetAddress):Boolean {
        val result=ArrayBlockingQueue<Boolean>(1)
        ui {
            dialog=AlertDialog.Builder(this)
                .setMessage(tr("允许 ${name.ifBlank { "Windows" }} (${address.hostAddress}) 投屏？","Allow ${name.ifBlank { "Windows" }} (${address.hostAddress}) to project?"))
                .setPositiveButton(android.R.string.ok){_,_->result.offer(true)}
                .setNegativeButton(android.R.string.cancel){_,_->result.offer(false)}
                .setOnCancelListener { result.offer(false) }.show()
        }
        val ok=result.poll(15,TimeUnit.SECONDS)==true
        ui { dialog?.dismiss();dialog=null }
        return ok&&!closed
    }

    private fun play(data:RtpStream) {
        player?.release()
        val source=ProgressiveMediaSource.Factory({data},DefaultExtractorsFactory().setTsExtractorMode(TsExtractor.MODE_SINGLE_PMT))
            .createMediaSource(MediaItem.fromUri("wfd://local/stream.ts"))
        player=ExoPlayer.Builder(this).build().also { p ->
            p.addListener(object:Player.Listener {
                override fun onRenderedFirstFrame(){ videoVisible=true;label.visibility=View.GONE }
                override fun onPlayerError(error:PlaybackException){runCatching { wfd?.close() }}
            })
            p.setVideoSurfaceView(screen)
            p.setMediaSource(source);p.prepare();p.play()
        }
    }

    private fun shutdown() {
        if(closed)return
        closed=true;dialog?.dismiss();discovery?.close()
        registration?.let { runCatching { nsd?.unregisterService(it) } }
        registration=null
        // Stop network I/O off the UI thread; a socket write could block briefly.
        val receiver=lan;val responder=mdns;val stream=wfd
        thread(name="HomeCast-Windows-stop") {
            runCatching { receiver?.close() };runCatching { responder?.close() };runCatching { stream?.close() }
        }
        runCatching { multicast?.release() }
        player?.release();player=null
    }

    override fun onStop() {
        super.onStop()
        if(!pendingPermission){shutdown();finish()}
    }
    override fun onDestroy(){shutdown();super.onDestroy()}
}
