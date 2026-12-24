/*
 * Home Cast adaptation and subsequent modifications (2026).
 * SPDX-License-Identifier: GPL-3.0-only
 * Existing copyright and license notices remain applicable.
 */

package io.github.litecast.tv

import android.app.Activity
import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.MediaController
import android.widget.Toast
import android.widget.VideoView
import io.github.jqssun.airplay.R
import io.github.litecast.AppLanguage
import java.io.File
import java.util.Locale

/** Local files only. Separate from the AirPlay/DLNA player and native receiver. */
class TransferViewerActivity : Activity() {
    private var video: VideoView? = null
    override fun attachBaseContext(newBase: Context) { super.attachBaseContext(AppLanguage.wrap(newBase)) }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val name = intent.getStringExtra("filename").orEmpty()
        val directory = File(filesDir, "transfers").canonicalFile
        val file = File(directory, name).canonicalFile
        if (file.parentFile != directory || !file.isFile || name.startsWith(".")) {
            finish()
            return
        }
        val root = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }
        setContentView(root)
        val ext = file.extension.lowercase(Locale.ROOT)
        if (ext in setOf("jpg", "jpeg", "png", "gif", "webp", "heic", "heif", "bmp", "avif", "tif", "tiff") ||
            android.webkit.MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)?.startsWith("image/")==true) {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.path, bounds)
            var sample = 1
            while (bounds.outWidth / sample > 4096 || bounds.outHeight / sample > 2160) sample *= 2
            val image = ImageView(this).apply { scaleType = ImageView.ScaleType.FIT_CENTER }
            root.addView(image, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            val bmp = runCatching { BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = sample }) }.getOrNull()
            if (bmp == null) { fail(); return }
            image.setImageBitmap(bmp)
        } else if (ext != "apk") {
            val player = VideoView(this)
            video = player
            root.addView(player, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT, Gravity.CENTER))
            player.setMediaController(MediaController(this).apply { setAnchorView(player) })
            player.setOnErrorListener { _, _, _ -> fail(); true }
            player.setVideoPath(file.path)
            player.requestFocus()
            player.start()
        } else fail()
    }
    private fun fail() {
        Toast.makeText(this, R.string.lc_hub_open_failed, Toast.LENGTH_LONG).show()
        finish()
    }
    override fun onPause() { video?.pause(); super.onPause() }
    override fun onDestroy() { video?.stopPlayback(); super.onDestroy() }
}
