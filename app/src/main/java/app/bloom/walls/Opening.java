package app.bloom.walls;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.SurfaceTexture;
import android.opengl.GLES20;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Choreographer;
import android.view.TextureView;

/**
 * The app's opening: darkness, a light comes on, a red and a blue light circle each other and collide, and the purple
 * burst throws lightning that leaves the name behind. With a photo of the user's own, its subject stands in that light.
 */
final class Opening extends TextureView implements TextureView.SurfaceTextureListener, Choreographer.FrameCallback {
    private static final float LEN = 3.5f;
    private static final String FRAG = "precision highp float; varying vec2 uv; uniform sampler2D uT,uP,uM; uniform float t,uAsp,uPic; uniform vec2 uFit;\n"
            + "float h1(float n){ return fract(sin(n)*43758.5453); }\n"
            + "float h2(vec2 p){ p=fract(p*vec2(123.34,456.21)); p+=dot(p,p+45.32); return fract(p.x*p.y); }\n"
            + "float ns(vec2 p){ vec2 i=floor(p),f=fract(p); f=f*f*(3.-2.*f); return mix(mix(h2(i),h2(i+vec2(1.,0.)),f.x),mix(h2(i+vec2(0.,1.)),h2(i+vec2(1.,1.)),f.x),f.y); }\n"
            + "float fb(vec2 p){ return ns(p)*.5+ns(p*2.1+3.)*.27+ns(p*4.3+9.)*.15+ns(p*8.7)*.08; }\n"
            + "vec3 orb(vec2 p,vec2 c,vec3 col,float r){ vec2 d=p-c; float l=length(d); float a=atan(d.y,d.x); float sw=fb(vec2(a*2.2+t*5.,l*14.-t*7.)); float g=r*r/(l*l+r*r*.10); return col*g*(.45+sw*.9)+vec3(1.)*smoothstep(r*.55,0.,l)*.9; }\n"
            + "float bolt(vec2 p,float s,float str){ float a=h1(s)*6.2832, l=length(p); vec2 d=vec2(cos(a),sin(a)); float along=dot(p,d), side=dot(p,vec2(-d.y,d.x)); float k=floor(t*22.+s*3.); side+=(fb(vec2(along*5.+s*9.,k*1.7))-.5)*.34*smoothstep(0.,.35,along); side+=(ns(vec2(along*34.,k+s))-.5)*.030; float w=step(0.,along)*smoothstep(1.25,.2,along); return w*str*(.0032/(abs(side)+.0022)); }\n"
            + "void main(){ vec2 p=(uv-vec2(.5,.46))*vec2(1.,1./uAsp); vec3 c=vec3(0.);\n"
            + " float on=smoothstep(.12,.16,t)*(1.-.55*smoothstep(.16,.22,t))+.5*smoothstep(.26,.30,t); float hit=t-1.42; float boom=step(0.,hit);\n"
            + " float ap=smoothstep(.30,1.42,t); float R=mix(.62,.0,ap*ap*ap); float an=ap*ap*7.5; vec2 A=vec2(-cos(an),sin(an)*.8)*R,B=-A;\n"
            + " float haze=fb(p*3.2+vec2(0.,t*.35));\n"
            + " c+=on*(vec3(.95,.10,.12)*.30*smoothstep(1.1,0.,length(p-vec2(-.62,0.)))+vec3(.10,.28,1.)*.34*smoothstep(1.1,0.,length(p-vec2(.62,0.))))*(.5+haze)*(1.-boom);\n"
            + " float gr=.045+.05*ap; if(boom<.5&&t>.28){ float z=smoothstep(.28,.5,t); c+=orb(p,A,vec3(1.,.10,.13),gr)*z+orb(p,B,vec3(.12,.34,1.),gr)*z; }\n"
            + " vec3 pur=vec3(.55,.16,1.);\n"
            + " if(boom>.5){ float fl=exp(-hit*7.); float gl=exp(-hit*1.1); float l=length(p); float core=.10*exp(-hit*2.2); c+=pur*(.030+core)/(l*l+.05+hit*.10)*(.55+haze*.9); c+=vec3(1.,.93,1.)*fl*1.5;\n"
            + "  c+=pur*(.34+.42*haze)*smoothstep(0.,.25,hit)*(.30+.70*gl); float ring=hit*1.25; c+=vec3(.80,.55,1.)*smoothstep(.055,0.,abs(l-ring))*exp(-hit*2.6)*1.3;\n"
            + "  float st=exp(-hit*1.7)*1.1; float bl=0.; for(int i=0;i<8;i++) bl+=bolt(p,float(i)*1.37+2.,st*step(.32,h1(float(i)*7.+floor(t*9.)))); c+=vec3(.78,.50,1.)*min(bl,2.2); }\n"
            + " if(uPic>.5){ vec2 q=.5+(uv-.5)*uFit/(1.03+.05*t); float m=texture2D(uM,q).r; vec3 s=texture2D(uP,q).rgb; float lum=dot(s,vec3(.33)); vec3 li=boom>.5?mix(vec3(.80,.55,1.),vec3(1.),exp(-hit*4.))*(.75+.8*exp(-hit*2.)):on*(vec3(1.,.16,.18)*smoothstep(1.,.0,uv.x)*1.1+vec3(.18,.38,1.)*smoothstep(0.,1.,uv.x)*1.1); vec3 lit=(s*.75+lum*.35)*li; c=mix(c,lit+c*.18,m*smoothstep(.12,.3,t)); }\n"
            + " float w0=2.02; vec2 tc=vec2((uv.x-.5)*1.0+.5,(uv.y-.5+.0)*1./(uAsp*.30)*1.+.5); float sp=smoothstep(w0,w0+.55,t); float in1=step(0.,tc.x)*step(tc.x,1.)*step(0.,tc.y)*step(tc.y,1.);\n"
            + " tc.x+=(ns(vec2(tc.y*24.,floor(t*30.)))-.5)*.16*(1.-sp)*in1; vec4 tx=texture2D(uT,tc)*in1; float rev=smoothstep(sp*1.7-.35,sp*1.7-.75,abs(tc.x-.5)*2.); float tg=tx.g*rev*smoothstep(w0-.05,w0+.1,t);\n"
            + " float edge=smoothstep(.30,.0,abs(abs(tc.x-.5)*2.-sp*1.7+.5))*(1.-sp); c*=1.-.45*tg; c+=vec3(.62,.28,1.)*tg*.85; float ti=tx.r*rev; c=mix(c,mix(vec3(1.),vec3(1.,.88,1.),uv.y)+edge,ti);\n"
            + " c*=1.-.35*dot(p,p); c+=(h2(uv*733.+fract(t))-.5)*.02; float out1=1.-smoothstep(3.02,3.45,t); gl_FragColor=vec4(clamp(c,0.,1.)*out1,out1); }";

    private final HandlerThread th = new HandlerThread("bloom-open", android.os.Process.THREAD_PRIORITY_DISPLAY);
    private final Handler h;
    private final Runnable done;
    private final String pic;
    private Egl egl;
    private int prog, w, hh, tText;
    private int[] tp;
    private float aspect = .5f;
    private long start;
    private boolean ended, over;

    Opening(Context c, String pic, Runnable done) {
        super(c);
        this.done = done;
        this.pic = pic;
        setOpaque(false);
        th.start();
        h = new Handler(th.getLooper());
        setSurfaceTextureListener(this);
        setContentDescription("Skip the opening");
        setOnClickListener(v -> end());
    }

    @Override public void onSurfaceTextureAvailable(SurfaceTexture s, int w, int hh) {
        this.w = w; this.hh = hh;
        h.post(() -> {
            try {
                egl = new Egl();
                if (!egl.window(s)) { end(); return; }
                prog = Egl.program(FRAG);
                Bitmap b = word();
                tText = Egl.texture(b);
                b.recycle();
                if (!pic.isEmpty()) {
                    Pack p = Pack.load(getContext(), pic, w);
                    if (p != null) { aspect = p.part[0].getWidth() / (float) p.part[0].getHeight(); tp = new int[]{Egl.texture(p.part[0]), Egl.texture(p.part[2])}; p.recycle(); }
                }
                GLES20.glDisable(GLES20.GL_BLEND);
                start = SystemClock.uptimeMillis();
                Choreographer.getInstance().postFrameCallback(this);
            } catch (RuntimeException | OutOfMemoryError e) { android.util.Log.w("Bloom", "opening", e); end(); }
        });
    }

    /** The name in white on red, its glow on green. */
    private Bitmap word() {
        int W = Math.min(1080, w), H = Math.round(W * .30f);
        Bitmap a = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(a);
        c.drawColor(0xFF000000);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setTypeface(Fonts.face(getContext(), "unbounded", 800));
        p.setTextAlign(Paint.Align.CENTER);
        p.setLetterSpacing(.06f);
        p.setTextSize(100);
        p.setTextSize(100 * W * .76f / p.measureText("BLOOM"));
        float y = H / 2f - (p.ascent() + p.descent()) / 2;
        p.setXfermode(new android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.ADD));
        for (float r : new float[]{.05f, .02f}) { p.setMaskFilter(new android.graphics.BlurMaskFilter(W * r, android.graphics.BlurMaskFilter.Blur.NORMAL)); p.setColor(0xFF00B000); c.drawText("BLOOM", W / 2f, y, p); }
        p.setMaskFilter(null); p.setColor(0xFFFF0000);
        c.drawText("BLOOM", W / 2f, y, p);
        return a;
    }

    @Override public void doFrame(long ns) {
        if (over) return;
        float t = (SystemClock.uptimeMillis() - start) / 1000f;
        if (t >= LEN) { end(); return; }
        GLES20.glViewport(0, 0, w, hh);
        GLES20.glUseProgram(prog);
        int[] tx = {tText, tp == null ? tText : tp[0], tp == null ? tText : tp[1]};
        String[] n = {"uT", "uP", "uM"};
        for (int i = 0; i < 3; i++) { GLES20.glActiveTexture(GLES20.GL_TEXTURE0 + i); GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, tx[i]); GLES20.glUniform1i(GLES20.glGetUniformLocation(prog, n[i]), i); }
        float as = w / (float) hh;
        GLES20.glUniform1f(GLES20.glGetUniformLocation(prog, "t"), t);
        GLES20.glUniform1f(GLES20.glGetUniformLocation(prog, "uAsp"), as);
        GLES20.glUniform1f(GLES20.glGetUniformLocation(prog, "uPic"), tp == null ? 0 : 1);
        GLES20.glUniform2f(GLES20.glGetUniformLocation(prog, "uFit"), aspect > as ? as / aspect : 1, aspect > as ? 1 : aspect / as);
        Egl.quad();
        if (egl.swap()) Choreographer.getInstance().postFrameCallback(this); else end();
    }

    private void end() {
        new Handler(Looper.getMainLooper()).post(() -> {
            if (ended) return;
            ended = true;
            animate().alpha(0).setDuration(220).withEndAction(done).start();
        });
    }

    @Override public void onSurfaceTextureSizeChanged(SurfaceTexture s, int w, int h) { }
    @Override public void onSurfaceTextureUpdated(SurfaceTexture s) { }
    @Override public boolean onSurfaceTextureDestroyed(SurfaceTexture s) {
        java.util.concurrent.CountDownLatch l = new java.util.concurrent.CountDownLatch(1);
        h.post(() -> { over = true; if (egl != null) egl.close(); l.countDown(); });
        try { l.await(500, java.util.concurrent.TimeUnit.MILLISECONDS); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
        th.quitSafely();
        return true;
    }
}
