package app.bloom.walls;

import android.graphics.Bitmap;
import android.opengl.EGL14;
import android.opengl.EGLConfig;
import android.opengl.EGLContext;
import android.opengl.EGLDisplay;
import android.opengl.EGLSurface;
import android.opengl.GLES20;
import android.opengl.GLUtils;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;

/** The few lines of EGL and GLES every surface in the app shares. All calls belong to one thread. */
final class Egl {
    private final EGLDisplay d;
    private final EGLConfig cfg;
    private final EGLContext ctx;
    private EGLSurface s = EGL14.EGL_NO_SURFACE;
    /** All contexts see the same textures, so a photo that is on the graphics chip once serves wallpaper, always-on and app. */
    private static EGLContext root = EGL14.EGL_NO_CONTEXT;
    static volatile boolean shared;

    Egl() {
        d = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY);
        int[] v = new int[2];
        if (!EGL14.eglInitialize(d, v, 0, v, 1)) throw new IllegalStateException("no EGL");
        EGLConfig[] c = new EGLConfig[1];
        int[] n = new int[1];
        int[] want = {EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8, EGL14.EGL_ALPHA_SIZE, 8,
                EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT, EGL14.EGL_SURFACE_TYPE, EGL14.EGL_WINDOW_BIT | EGL14.EGL_PBUFFER_BIT, EGL14.EGL_NONE};
        if (!EGL14.eglChooseConfig(d, want, 0, c, 0, 1, n, 0) || n[0] == 0) throw new IllegalStateException("no EGL config");
        cfg = c[0];
        int[] two = {EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE};
        synchronized (Egl.class) {
            if (root == EGL14.EGL_NO_CONTEXT) { root = EGL14.eglCreateContext(d, cfg, EGL14.EGL_NO_CONTEXT, two, 0); shared = root != EGL14.EGL_NO_CONTEXT; }
            EGLContext x = shared ? EGL14.eglCreateContext(d, cfg, root, two, 0) : EGL14.EGL_NO_CONTEXT;
            if (x == EGL14.EGL_NO_CONTEXT) { shared = false; x = EGL14.eglCreateContext(d, cfg, EGL14.EGL_NO_CONTEXT, two, 0); }
            ctx = x;
        }
        if (ctx == EGL14.EGL_NO_CONTEXT) throw new IllegalStateException("no GLES2");
        buffer(1, 1);
    }

    /** An off-screen buffer: keeps the context usable between surfaces, and serves for snapshots. */
    void buffer(int w, int h) {
        drop();
        s = EGL14.eglCreatePbufferSurface(d, cfg, new int[]{EGL14.EGL_WIDTH, w, EGL14.EGL_HEIGHT, h, EGL14.EGL_NONE}, 0);
        EGL14.eglMakeCurrent(d, s, s, ctx);
    }

    boolean window(Object win) {
        drop();
        try { s = EGL14.eglCreateWindowSurface(d, cfg, win, new int[]{EGL14.EGL_NONE}, 0); } catch (RuntimeException e) { s = EGL14.EGL_NO_SURFACE; }
        if (s == EGL14.EGL_NO_SURFACE || !EGL14.eglMakeCurrent(d, s, s, ctx)) { buffer(1, 1); return false; }
        return true;
    }

    boolean swap() { return EGL14.eglSwapBuffers(d, s); }

    private void drop() {
        EGL14.eglMakeCurrent(d, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT);
        if (s != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(d, s);
        s = EGL14.EGL_NO_SURFACE;
    }

    void close() { drop(); EGL14.eglDestroyContext(d, ctx); EGL14.eglReleaseThread(); }

    static final String VERT = "attribute vec2 a; varying vec2 uv; void main(){ uv=vec2(a.x*.5+.5,.5-a.y*.5); gl_Position=vec4(a,0.,1.); }";

    static int program(String frag) {
        int p = GLES20.glCreateProgram();
        int v = shader(GLES20.GL_VERTEX_SHADER, VERT), f = shader(GLES20.GL_FRAGMENT_SHADER, frag);
        GLES20.glAttachShader(p, v); GLES20.glAttachShader(p, f);
        GLES20.glBindAttribLocation(p, 0, "a");
        GLES20.glLinkProgram(p);
        // They live on inside the program; kept apart they would stay in memory for good.
        GLES20.glDeleteShader(v); GLES20.glDeleteShader(f);
        int[] ok = new int[1];
        GLES20.glGetProgramiv(p, GLES20.GL_LINK_STATUS, ok, 0);
        if (ok[0] == 0) throw new IllegalStateException("link: " + GLES20.glGetProgramInfoLog(p));
        return p;
    }

    private static int shader(int type, String src) {
        int s = GLES20.glCreateShader(type);
        GLES20.glShaderSource(s, src);
        GLES20.glCompileShader(s);
        int[] ok = new int[1];
        GLES20.glGetShaderiv(s, GLES20.GL_COMPILE_STATUS, ok, 0);
        if (ok[0] == 0) throw new IllegalStateException("shader: " + GLES20.glGetShaderInfoLog(s));
        return s;
    }

    private static final FloatBuffer QUAD = ByteBuffer.allocateDirect(32).order(ByteOrder.nativeOrder()).asFloatBuffer();
    static { QUAD.put(new float[]{-1, -1, 1, -1, -1, 1, 1, 1}).position(0); }

    static void quad() {
        GLES20.glEnableVertexAttribArray(0);
        GLES20.glVertexAttribPointer(0, 2, GLES20.GL_FLOAT, false, 0, QUAD);
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4);
    }

    static int texture() {
        int[] t = new int[1];
        GLES20.glGenTextures(1, t, 0);
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, t[0]);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE);
        return t[0];
    }

    static int texture(Bitmap b) {
        int t = texture();
        GLES20.glPixelStorei(GLES20.GL_UNPACK_ALIGNMENT, 4);
        GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, b, 0);
        return t;
    }

    static void bytes(int tex, int w, int h, ByteBuffer b) {
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, tex);
        GLES20.glPixelStorei(GLES20.GL_UNPACK_ALIGNMENT, 4);
        GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGBA, w, h, 0, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, b);
    }

    static void free(int... t) { GLES20.glDeleteTextures(t.length, t, 0); }

    /** The picture in the current buffer, the right way up. */
    static Bitmap read(int w, int h) {
        ByteBuffer b = ByteBuffer.allocateDirect(w * h * 4).order(ByteOrder.nativeOrder());
        GLES20.glReadPixels(0, 0, w, h, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, b);
        Bitmap up = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        up.copyPixelsFromBuffer(b);
        android.graphics.Matrix m = new android.graphics.Matrix();
        m.setScale(1, -1);
        Bitmap r = Bitmap.createBitmap(up, 0, 0, w, h, m, false);
        if (r != up) up.recycle();
        return r;
    }
}
