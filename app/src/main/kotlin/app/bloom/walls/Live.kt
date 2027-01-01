package app.bloom.walls

import android.content.Context
import android.graphics.PixelFormat
import android.graphics.SurfaceTexture
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.TextureView

/** The two kinds of view a stage can draw in. */
object Live {
    /** For full screens: its own layer, the smoothest there is. */
    class Surf(c: Context) : SurfaceView(c), SurfaceHolder.Callback2 {
        val stage = Stage(c)
        init {
            holder.setFormat(PixelFormat.RGBA_8888)
            holder.addCallback(this)
        }
        private fun size(w: Int, h: Int) { val k = if (w == 0) 1f else scale(w); if (k < 1) holder.setFixedSize(Math.round(w * k), Math.round(h * k)) else holder.setSizeFromLayout() }
        override fun onSizeChanged(w: Int, h: Int, a: Int, b: Int) { super.onSizeChanged(w, h, a, b); size(w, h) }
        override fun surfaceCreated(h: SurfaceHolder) { }
        override fun surfaceChanged(h: SurfaceHolder, f: Int, w: Int, hh: Int) { stage.attach(h.surface, w, hh) }
        override fun surfaceDestroyed(h: SurfaceHolder) { stage.detach() }
        override fun surfaceRedrawNeeded(h: SurfaceHolder) { stage.drawNow() }
        fun close() { stage.close() }

        companion object {
            /** Every pixel of the screen is drawn; only beyond 1440 would more of them make no difference. */
            fun scale(w: Int): Float = Math.min(1f, 1440f / w)
        }
    }

    /** For lists and rounded corners: moves and clips like any other view. */
    class Tex(c: Context) : TextureView(c), TextureView.SurfaceTextureListener {
        val stage = Stage(c)
        init { surfaceTextureListener = this }
        override fun onSurfaceTextureAvailable(s: SurfaceTexture, w: Int, h: Int) { stage.attach(s, w, h) }
        override fun onSurfaceTextureSizeChanged(s: SurfaceTexture, w: Int, h: Int) { stage.resize(w, h) }
        override fun onSurfaceTextureDestroyed(s: SurfaceTexture): Boolean { stage.detach(); return true }
        override fun onSurfaceTextureUpdated(s: SurfaceTexture) { }
    }
}
