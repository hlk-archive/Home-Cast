/* Home Cast MS-MICE Wi-Fi discovery publication (2026). SPDX-License-Identifier: GPL-3.0-only. */
package io.github.litecast.tv

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.net.wifi.ScanResult
import android.net.wifi.p2p.WifiP2pManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import java.io.Closeable

/**
 * Attempts application-authored WFD + MS-MICE vendor IEs only through the documented
 * API and only when already authorized by the OS. No native Miracast receiver invoked.
 */
@SuppressLint("MissingPermission")
internal class WindowsDiscovery(private val context:Context,private val identity:MiceIdentity,
                                private val state:(String)->Unit):Closeable {
    private val handler=Handler(Looper.getMainLooper())
    private var manager:WifiP2pManager?=null
    private var channel:WifiP2pManager.Channel?=null
    private var closed=false
    private var pending=false
    var configured=false
        private set

    fun start() {
        if(closed||pending||configured)return
        if(Build.VERSION.SDK_INT<33) { state("api");return }
        if(!context.packageManager.hasSystemFeature(PackageManager.FEATURE_WIFI_DIRECT)) { state("hardware");return }
        // This is a privileged permission, never pretend that declaring it grants access.
        if(context.checkSelfPermission("android.permission.OVERRIDE_WIFI_CONFIG")!=PackageManager.PERMISSION_GRANTED) {
            state("privilege");return
        }
        if(context.checkSelfPermission(Manifest.permission.NEARBY_WIFI_DEVICES)!=PackageManager.PERMISSION_GRANTED) {
            state("nearby");return
        }
        try {
            val wifi=context.getSystemService(WifiP2pManager::class.java) ?: error("Wi-Fi Direct")
            if(!wifi.isSetVendorElementsSupported) { state("unsupported");return }
            val ch=wifi.initialize(context,Looper.getMainLooper()) { if(!closed) fail("channel") } ?: error("Channel")
            manager=wifi;channel=ch;pending=true
            val elements=listOf(ScanResult.InformationElement(221,0,identity.wfdIe()),
                ScanResult.InformationElement(221,0,identity.microsoftIe()))
            wifi.setVendorElements(ch,elements,listener {
                wifi.discoverPeers(ch,listener {
                    pending=false;configured=true;state("configured");refresh()
                })
            })
        } catch(_:SecurityException) { fail("privilege") }
        catch(_:Exception) { fail("unsupported") }
    }

    private fun listener(ok:()->Unit)=object:WifiP2pManager.ActionListener {
        override fun onSuccess() { if(!closed) runCatching(ok).onFailure { fail("driver") } }
        override fun onFailure(reason:Int) { if(!closed)fail("driver:$reason") }
    }
    private fun refresh() {
        handler.postDelayed({
            if(configured&&!closed)runCatching { manager?.discoverPeers(channel!!,listener { refresh() }) }
                .onFailure { fail("driver") }
        },90_000)
    }
    private fun fail(reason:String) {
        pending=false;configured=false;state(reason)
        release()
    }
    private fun release() {
        handler.removeCallbacksAndMessages(null)
        val ch=channel ?: return
        channel=null
        runCatching { manager?.stopPeerDiscovery(ch,null) }
        if(Build.VERSION.SDK_INT>=33)runCatching { manager?.setVendorElements(ch,emptyList(),null) }
        if(Build.VERSION.SDK_INT>=27)runCatching { ch.close() }
    }
    override fun close() { closed=true;configured=false;pending=false;release() }
}
