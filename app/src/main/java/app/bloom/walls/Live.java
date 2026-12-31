package app.bloom.walls;

import android.content.Context;
import android.graphics.PixelFormat;
import android.graphics.SurfaceTexture;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.TextureView;

/** The two kinds of view a stage can draw in. */
final class Live {
    /** For full screens: its own layer, the smoothest there is. */
    static final class Surf extends SurfaceView implements SurfaceHolder.Callback2 {
        final Stage stage;
        Surf(Context c) {
            super(c);
            stage = new Stage(c);
            getHolder().setFormat(PixelFormat.RGBA_8888);
            getHolder().addCallback(this);
        }
        /** Every pixel of the screen is drawn; only beyond 1440 would more of them make no difference. */
        static float scale(int w) { return Math.min(1, 1440f / w); }
        private void size(int w, int h) { float k = w == 0 ? 1 : scale(w); if (k < 1) getHolder().setFixedSize(Math.round(w * k), Math.round(h * k)); else getHolder().setSizeFromLayout(); }
        @Override protected void onSizeChanged(int w, int h, int a, int b) { super.onSizeChanged(w, h, a, b); size(w, h); }
        @Override public void surfaceCreated(SurfaceHolder h) { }
        @Override public void surfaceChanged(SurfaceHolder h, int f, int w, int hh) { stage.attach(h.getSurface(), w, hh); }
        @Override public void surfaceDestroyed(SurfaceHolder h) { stage.detach(); }
        @Override public void surfaceRedrawNeeded(SurfaceHolder h) { stage.drawNow(); }
        void close() { stage.close(); }
    }

    /** For lists and rounded corners: moves and clips like any other view. */
    static final class Tex extends TextureView implements TextureView.SurfaceTextureListener {
        final Stage stage;
        Tex(Context c) { super(c); stage = new Stage(c); setSurfaceTextureListener(this); }
        @Override public void onSurfaceTextureAvailable(SurfaceTexture s, int w, int h) { stage.attach(s, w, h); }
        @Override public void onSurfaceTextureSizeChanged(SurfaceTexture s, int w, int h) { stage.resize(w, h); }
        @Override public boolean onSurfaceTextureDestroyed(SurfaceTexture s) { stage.detach(); return true; }
        @Override public void onSurfaceTextureUpdated(SurfaceTexture s) { }
    }
}
