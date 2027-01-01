package app.bloom.walls

import android.graphics.Bitmap
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLSurface
import android.opengl.GLES20
import android.opengl.GLUtils
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer

/** The few lines of EGL and GLES every surface in the app shares. All calls belong to one thread. */
class Egl {
    private val d: EGLDisplay?
    private val cfg: EGLConfig?
    private val ctx: EGLContext?
    private var s: EGLSurface? = EGL14.EGL_NO_SURFACE

    init {
        d = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
        val v = IntArray(2)
        if (!EGL14.eglInitialize(d, v, 0, v, 1)) throw IllegalStateException("no EGL")
        val c = arrayOfNulls<EGLConfig>(1)
        val n = IntArray(1)
        val want = intArrayOf(EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8, EGL14.EGL_ALPHA_SIZE, 8,
            EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT, EGL14.EGL_SURFACE_TYPE, EGL14.EGL_WINDOW_BIT or EGL14.EGL_PBUFFER_BIT, EGL14.EGL_NONE)
        if (!EGL14.eglChooseConfig(d, want, 0, c, 0, 1, n, 0) || n[0] == 0) throw IllegalStateException("no EGL config")
        cfg = c[0]
        val two = intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE)
        ctx = synchronized(Egl::class.java) {
            if (root === EGL14.EGL_NO_CONTEXT) { root = EGL14.eglCreateContext(d, cfg, EGL14.EGL_NO_CONTEXT, two, 0); shared = root !== EGL14.EGL_NO_CONTEXT }
            var x: EGLContext? = if (shared) EGL14.eglCreateContext(d, cfg, root, two, 0) else EGL14.EGL_NO_CONTEXT
            if (x === EGL14.EGL_NO_CONTEXT) { shared = false; x = EGL14.eglCreateContext(d, cfg, EGL14.EGL_NO_CONTEXT, two, 0) }
            x
        }
        if (ctx === EGL14.EGL_NO_CONTEXT) throw IllegalStateException("no GLES2")
        buffer(1, 1)
    }

    /** An off-screen buffer: keeps the context usable between surfaces, and serves for snapshots. */
    fun buffer(w: Int, h: Int) {
        drop()
        s = EGL14.eglCreatePbufferSurface(d, cfg, intArrayOf(EGL14.EGL_WIDTH, w, EGL14.EGL_HEIGHT, h, EGL14.EGL_NONE), 0)
        EGL14.eglMakeCurrent(d, s, s, ctx)
    }

    fun window(win: Any): Boolean {
        drop()
        try { s = EGL14.eglCreateWindowSurface(d, cfg, win, intArrayOf(EGL14.EGL_NONE), 0) } catch (e: RuntimeException) { s = EGL14.EGL_NO_SURFACE }
        if (s === EGL14.EGL_NO_SURFACE || !EGL14.eglMakeCurrent(d, s, s, ctx)) { buffer(1, 1); return false }
        return true
    }

    fun swap(): Boolean = EGL14.eglSwapBuffers(d, s)

    private fun drop() {
        EGL14.eglMakeCurrent(d, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
        if (s !== EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(d, s)
        s = EGL14.EGL_NO_SURFACE
    }

    fun close() { drop(); EGL14.eglDestroyContext(d, ctx); EGL14.eglReleaseThread() }

    companion object {
        /** All contexts see the same textures, so a photo that is on the graphics chip once serves wallpaper, always-on and app. */
        private var root: EGLContext? = EGL14.EGL_NO_CONTEXT
        @Volatile var shared = false

        const val VERT = "attribute vec2 a; varying vec2 uv; void main(){ uv=vec2(a.x*.5+.5,.5-a.y*.5); gl_Position=vec4(a,0.,1.); }"

        fun program(frag: String): Int {
            val p = GLES20.glCreateProgram()
            val v = shader(GLES20.GL_VERTEX_SHADER, VERT)
            val f = shader(GLES20.GL_FRAGMENT_SHADER, frag)
            GLES20.glAttachShader(p, v); GLES20.glAttachShader(p, f)
            GLES20.glBindAttribLocation(p, 0, "a")
            GLES20.glLinkProgram(p)
            // They live on inside the program; kept apart they would stay in memory for good.
            GLES20.glDeleteShader(v); GLES20.glDeleteShader(f)
            val ok = IntArray(1)
            GLES20.glGetProgramiv(p, GLES20.GL_LINK_STATUS, ok, 0)
            if (ok[0] == 0) throw IllegalStateException("link: " + GLES20.glGetProgramInfoLog(p))
            return p
        }

        private fun shader(type: Int, src: String): Int {
            val s = GLES20.glCreateShader(type)
            GLES20.glShaderSource(s, src)
            GLES20.glCompileShader(s)
            val ok = IntArray(1)
            GLES20.glGetShaderiv(s, GLES20.GL_COMPILE_STATUS, ok, 0)
            if (ok[0] == 0) throw IllegalStateException("shader: " + GLES20.glGetShaderInfoLog(s))
            return s
        }

        private val QUAD: FloatBuffer = ByteBuffer.allocateDirect(32).order(ByteOrder.nativeOrder()).asFloatBuffer()
        init { QUAD.put(floatArrayOf(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f)).position(0) }

        fun quad() {
            GLES20.glEnableVertexAttribArray(0)
            GLES20.glVertexAttribPointer(0, 2, GLES20.GL_FLOAT, false, 0, QUAD)
            GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
        }

        fun texture(): Int {
            val t = IntArray(1)
            GLES20.glGenTextures(1, t, 0)
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, t[0])
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
            return t[0]
        }

        fun texture(b: Bitmap): Int {
            val t = texture()
            GLES20.glPixelStorei(GLES20.GL_UNPACK_ALIGNMENT, 4)
            GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, b, 0)
            return t
        }

        fun bytes(tex: Int, w: Int, h: Int, b: ByteBuffer) {
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, tex)
            GLES20.glPixelStorei(GLES20.GL_UNPACK_ALIGNMENT, 4)
            GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGBA, w, h, 0, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, b)
        }

        fun free(vararg t: Int) { GLES20.glDeleteTextures(t.size, t, 0) }

        /** The picture in the current buffer, the right way up. */
        fun read(w: Int, h: Int): Bitmap {
            val b = ByteBuffer.allocateDirect(w * h * 4).order(ByteOrder.nativeOrder())
            GLES20.glReadPixels(0, 0, w, h, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, b)
            val up = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            up.copyPixelsFromBuffer(b)
            val m = android.graphics.Matrix()
            m.setScale(1f, -1f)
            val r = Bitmap.createBitmap(up, 0, 0, w, h, m, false)
            if (r !== up) up.recycle()
            return r
        }
    }
}
