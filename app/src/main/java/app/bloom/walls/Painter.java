package app.bloom.walls;

import android.content.Context;
import android.graphics.Bitmap;
import android.opengl.GLES20;
import java.util.HashMap;

/** Draws one frame of a scene. Holds the GL program and textures; every call must come from the thread that owns them. */
final class Painter {
    /** The photo textures of one wallpaper. */
    static final class Tex {
        String id, key; int[] t = new int[6]; float aspect; int glow = 0xFFFFFFFF;
        private int users = 1;
        /** Lets go of it; the last one out removes it. */
        void free() {
            synchronized (POOL) { if (--users > 0) return; if (POOL.get(key) == this) POOL.remove(key); }
            Egl.free(t);
        }
    }

    private static final HashMap<String, Tex> POOL = new HashMap<>();

    /** A photo another surface has on the graphics chip already: ready at once, nothing is loaded. */
    static Tex take(String id, boolean small) {
        if (!Egl.shared) return null;
        // A small preview may borrow the full picture; a full screen never gets the small one.
        synchronized (POOL) { Tex t = POOL.get(id); if (t == null && small) t = POOL.get(id + "~"); if (t != null) t.users++; return t; }
    }

    /** Loaded by two at the same time: the first one counts. */
    static Tex share(Tex t) {
        if (!Egl.shared) return t;
        GLES20.glFinish();
        Tex was = take(t.id, t.key.endsWith("~"));
        if (was != null) { t.free(); return was; }
        synchronized (POOL) { POOL.put(t.key, t); }
        return t;
    }

    void close() { Egl.free(clock, was); GLES20.glDeleteProgram(prog); }

    private static final String FRAG = "precision highp float;\n"
            + "varying vec2 uv;\n"
            + "uniform sampler2D uP,uB,uM,uD,uC,uS,uG;\n"
            + "uniform vec2 uFit,uTilt,uCc; uniform vec4 uCr,uC1,uC2,uB1,uB2,uLoc,uAc; uniform vec2 uOrg;\n"
            + "uniform float uAsp,uZoom,uDolly,uDark,uBlur,uAng,uAlpha,uReveal,uTime,uOnly,uShade,uGlow,uFade,uCut,uMove;\n"
            + "uniform int uMat,uTone,uFx,uClock,uBack;\n"
            + "float hash(vec2 p){ p=fract(p*vec2(123.34,456.21)); p+=dot(p,p+45.32); return fract(p.x*p.y); }\n"
            + "vec2 img(vec2 p){ return .5+(p-.5)*uFit/uZoom; }\n"
            + "vec2 sh(vec2 p,float d){ d-=.42; return (uTilt*vec2(1.,uAsp)-(p-.5)*uDolly)*d*uFit/uZoom; }\n"
            + "vec3 tone(vec3 c){\n"
            + " if(uTone==0) return c; float l=dot(c,vec3(.299,.587,.114));\n"
            + " if(uTone==1) return vec3(l); if(uTone==2) return mix(vec3(l),c,.75)*vec3(1.12,1.,.8)+vec3(.02,.005,0.);\n"
            + " if(uTone==3) return mix(vec3(l),c,.7)*vec3(.82,.98,1.18); if(uTone==4){ l=smoothstep(.08,.85,l); return vec3(l*l*(1.6-.6*l)); }\n"
            + " if(uTone==5) return mix(vec3(.10,.03,.22),mix(vec3(.85,.25,.75),vec3(1.,.93,.86),smoothstep(.45,1.,l)),smoothstep(0.,.75,l));\n"
            + " return clamp(mix(vec3(l),c,1.45),0.,1.); }\n"
            // The scene behind the subject, soft or sharp.
            + "vec3 bk(vec2 q,vec3 c){ if(uBack==0) return c; float l=dot(c,vec3(.299,.587,.114)); if(uBack==1) return vec3(l)*vec3(.97,.98,1.03);\n"
            + " vec2 u=.5+(q-.5)*uZoom/uFit; float grain=.93+.14*l;\n"
            + " if(uBack==2) return mix(uB1.rgb,uB2.rgb,smoothstep(-.0015,.0015,u.x-.455-(u.y-.5)*.012))*grain;\n"
            + " if(uBack==3){ vec2 d=(u-.5)*vec2(1.,1./uAsp); float s=d.x*.857+d.y*(-.515), n=floor(s*34.), h=hash(vec2(n,3.)), h2=hash(vec2(floor(s*11.),9.)); float edge=smoothstep(.16,.62,abs(s+.02)); float k=step(1.-edge*.85,h)*(.45+.55*h2); k=max(k,.30*smoothstep(-.2,1.1,d.y)*(1.-edge)); return mix(uB2.rgb,uB1.rgb,k)*grain; }\n"
            + " if(uBack==4) return mix(uB1.rgb,uB2.rgb,smoothstep(0.,1.,u.y))*grain;\n"
            + " vec2 d=(u-vec2(.5,.42))*vec2(1.,1./uAsp); float r=length(d); return mix(uB1.rgb*1.06,uB2.rgb,smoothstep(.10,.78,r))+uB1.rgb*.35*smoothstep(.012,0.,abs(r-.40)); }\n"
            + "vec3 back(vec2 q){ return bk(q,mix(texture2D(uP,q).rgb,texture2D(uB,q).rgb,smoothstep(.10,.60,texture2D(uM,q).g))); }\n"
            // The photo as crisp as its original: takes back the softness that scaling to the screen adds.
            + "vec3 crisp(vec2 q){ vec3 c=texture2D(uP,q).rgb; vec2 e=vec2(.00083,.00042); vec3 n=(texture2D(uP,q+vec2(e.x,0.)).rgb+texture2D(uP,q-vec2(e.x,0.)).rgb+texture2D(uP,q+vec2(0.,e.y)).rgb+texture2D(uP,q-vec2(0.,e.y)).rgb)*.25; return clamp(c+clamp((c-n)*.55,-.06,.06),0.,1.); }\n"
            + "vec3 soft(vec2 q){ vec2 e=vec2(.014,.007); return bk(q,(texture2D(uS,q+e).rgb+texture2D(uS,q-e).rgb+texture2D(uS,q+vec2(e.x,-e.y)).rgb+texture2D(uS,q-vec2(e.x,-e.y)).rgb)*.25); }\n"
            // How much subject there is around a point: its light on black, and its shade on the digits.
            + "float gl(vec2 q){ vec2 e=vec2(.020,.010); return (texture2D(uG,q+e).r+texture2D(uG,q-e).r+texture2D(uG,q+vec2(e.x,-e.y)).r+texture2D(uG,q-vec2(e.x,-e.y)).r)*.25; }\n"
            + "vec3 pal(float t){ return .5+.5*cos(6.2832*(t+vec3(0.,.33,.67))); }\n"
            + "vec4 clk(vec2 c){ vec2 i=step(vec2(0.),c)*step(c,vec2(1.)); return texture2D(uC,c)*i.x*i.y; }\n"
            // One pixel of clock: colour and how solid it is.
            + "vec4 ink(float cov,vec4 t,vec2 c,vec2 q,vec2 p){\n"
            + " vec2 g=(p-uCc)*vec2(1.,1./uAsp); g=vec2(g.x*uLoc.x+g.y*uLoc.y,g.y*uLoc.x-g.x*uLoc.y)/uLoc.zw; vec2 dir=vec2(cos(uAng),sin(uAng)); float mixc=clamp(dot(g,dir)*.5+.5,0.,1.); if(uCut>-3.) mixc=step(uCut,g.x); if(uCut>3.) mixc=step(uCut-6.,g.y); vec3 tint=mix(uC1.rgb,uC2.rgb,mixc);\n"
            + " float low=g.y; if(uCut>3.) low=g.y<uCut-6.?(g.y+1.)/(uCut-5.)*2.-1.:(g.y-uCut+6.)/(7.-uCut)*2.-1.; float a=uAlpha*(1.-uFade*smoothstep(-.05,1.02,low)); cov*=uMat==1||uMat==2?1.-uFade*smoothstep(-.05,1.02,low):1.;\n"
            + " if(uMat==0) return vec4(tint,cov*a);\n"
            + " vec2 e=vec2(.0022,.0022*uAsp)/uCr.zw; float hx=clk(c+vec2(e.x,0.)).b-clk(c-vec2(e.x,0.)).b, hy=clk(c+vec2(0.,e.y)).b-clk(c-vec2(0.,e.y)).b;\n"
            + " vec2 n=vec2(hx,hy)*3.2; float ln=length(n); vec2 L=normalize(vec2(-.55,-.85)+uTilt*14.); float lit=dot(-n/(ln+.0001),-L);\n"
            + " float rim=smoothstep(.12,.75,ln);\n"
            + " if(uMat==1){ vec2 k=n*.045*vec2(1.,uAsp)*uFit; vec3 r=vec3(back(q+k*.82).r,back(q+k).g,back(q+k*1.18).b); vec3 s=soft(q+k); r=mix(r,s,.42);\n"
            + "  r=r*.86+.16; r=mix(r,tint*(.45+.75*dot(r,vec3(.333))),.34); float hi=rim*(max(-lit,0.)*1.05+max(lit,0.)*.42+.16); r+=hi*vec3(1.,.99,.97);\n"
            + "  r+=.10*smoothstep(.6,-1.,g.y); return vec4(min(r,1.),cov*mix(1.,a,.6)); }\n"
            + " if(uMat==2){ vec3 r=soft(q)*.75+.10; r=mix(r,tint,.42); r+=rim*.30*(1.-.4*lit); r+=(hash(p*900.)-.5)*.05; return vec4(r,cov*(.55+.45*a)); }\n"
            + " if(uMat==3){ float ring=1.-smoothstep(.10,.34,abs(t.b-.52)); ring*=ring; float gl=t.b*(1.-cov*.55); vec3 r=mix(tint,vec3(1.),ring*.75); return vec4(r,clamp(ring+gl*.55,0.,1.)*a); }\n"
            + " if(uMat==4){ float ring=1.-smoothstep(.10,.24,abs(t.b-.56)); return vec4(tint,ring*a); }\n"
            + " if(uMat==5){ float v=g.y*.5+n.y*1.3+n.x*.5+uTilt.y*9.+uTilt.x*6.; float b=.5+.5*sin(v*5.2); vec3 r=mix(vec3(.10,.11,.15),vec3(.98,.99,1.),smoothstep(.12,.9,b)); r=mix(r,vec3(.55,.62,.75),.25*sin(v*11.)*.5+.12); r*=mix(vec3(1.),tint,.75); r+=rim*max(-lit,0.)*.5; return vec4(min(r,1.),cov*a); }\n"
            + " if(uMat==6){ float s=.5-lit*.5; vec3 r=tint*(.84+.16*(1.-ln)); r+=rim*(s-.42)*.75; return vec4(clamp(r,0.,1.),cov*a); }\n"
            + " vec3 r=pal(g.x*.35+g.y*.22+ln*.5+uTilt.x*9.+uTilt.y*6.+.1); r=mix(r,soft(q)+.12,.28); r=mix(r,vec3(1.),.22+rim*max(-lit,0.)*.6); return vec4(min(r*mix(vec3(1.),tint,.5),1.),cov*a); }\n"
            + "vec4 near8(vec2 f){ vec4 s=vec4(0.); for(int i=0;i<8;i++){ float t=float(i)*.7854+.3; vec2 o=vec2(cos(t),sin(t)*uAsp)*(.030+.022*mod(float(i),2.))*uFit; vec2 k=f+o; float w=smoothstep(.3,.9,texture2D(uM,k).r); s+=vec4(texture2D(uP,k).rgb*w,w); } return s; }\n"
            + "vec3 fx(vec2 p,float layer){\n"
            + " vec3 r=vec3(0.); vec2 a=vec2(1.,1./uAsp);\n"
            + " for(int i=0;i<3;i++){ float f=float(i)+layer*3.; float z=1.+f*.55;\n"
            + "  if(uFx==3){ vec2 s=(p+uTilt*z*.6)*a*vec2(16./z,2.6/z); s.x+=s.y*.12; float col=floor(s.x); s.y-=uTime*(2.6+hash(vec2(col,f))*1.4); vec2 c=floor(s),o=fract(s)-.5; float h=hash(c+f*17.); float w=smoothstep(.06,.0,abs(o.x+(h-.5)*.7))*smoothstep(.5,.1,abs(o.y)); r+=w*step(.55,h)*vec3(.62,.75,.95)*.34; continue; }\n"
            + "  float n=(uFx==1?7.:9.)/z; vec2 s=(p+uTilt*z*.8)*a*n;\n"
            + "  float t=uTime*(uFx==2?.55:uFx>=4?-.75:-.10); s.y-=t*(1.+f*.18); s.x+=sin(uTime*.5+f*2.+s.y*.8)*.28;\n"
            + "  vec2 c=floor(s),o=fract(s)-.5; float h=hash(c+f*31.),h2=hash(c+f*11.+7.); o+=vec2(h-.5,h2-.5)*.6; float d=length(o);\n"
            + "  float sz=uFx==1?.05+.10*h2:uFx==2?.05+.06*h:.014+.020*h2; float b=smoothstep(sz,uFx==1?sz*.2:0.,d)*step(uFx==2?.35:.55,h);\n"
            + "  if(uFx==1) r+=b*(.35+.35*sin(uTime*1.3+h*40.))*vec3(1.,.93,.80)*.55; else if(uFx==2) r+=b*vec3(.95,.97,1.)*.8; else r+=(b+smoothstep(sz*4.,0.,d)*.16*step(.55,h))*(.6+.4*sin(uTime*5.+h*50.))*(uFx==5?mix(uC2.rgb,vec3(1.),.6):vec3(1.,.52,.18))*.9; }\n"
            + " return r; }\n"
            // Light behind the subject: a soft beam from above, a glow that hugs the outline and wisps that drift slowly upwards.
            + "float vn(vec2 p){ vec2 i=floor(p),f=fract(p); f=f*f*(3.-2.*f); return mix(mix(hash(i),hash(i+vec2(1.,0.)),f.x),mix(hash(i+vec2(0.,1.)),hash(i+vec2(1.,1.)),f.x),f.y); }\n"
            + "vec3 aura(vec2 q){ vec2 u=.5+(q-.5)*uZoom/uFit; vec2 s=vec2(u.x,u.y/uAsp); float T=uTime, n1=0., n2=0., n3=0.;\n"
            + " for(int i=0;i<8;i++){ float t=float(i)*.7854+.39; vec2 d=vec2(cos(t),sin(t)*uAsp)*uFit; n1+=texture2D(uG,q+d*.026).r; n2+=texture2D(uG,q+d*.075+vec2(0.,.022)).r; n3+=texture2D(uG,q+d*.15+vec2(0.,.045)).r; } n1/=8.; n2/=8.; n3/=8.;\n"
            + " float w=(vn(s*vec2(3.,1.6)+vec2(0.,T*.22))-.5)*.10; float st=vn(vec2((s.x+w)*22.,s.y*2.2+T*.55))*.6+vn(vec2((s.x+w)*52.,s.y*4.+T*.95+9.))*.4; st=smoothstep(.30,.85,st);\n"
            + " float x=(u.x-.5+w*.35)/(.13+.10*u.y); float beam=exp(-x*x)*smoothstep(.62,.0,u.y)*(.55+.45*st); float smoke=vn(s*vec2(4.,3.)+vec2(w*4.,T*.18))*.6+vn(s*vec2(9.,7.)+vec2(3.,T*.30))*.4;\n"
            + " float br=.92+.08*sin(T*1.3); vec3 b=uC2.rgb/max(max(uC2.r,uC2.g),max(uC2.b,.2)); return mix(b*b,vec3(1.),.42)*beam*.55+b*n3*(.30+.70*smoke)*.50*br+b*n2*(.40+.60*smoke)*.62*br+mix(b,vec3(1.),.5)*n1*n1*(.65+.35*st)*.85*br; }\n"
            + "void main(){\n"
            + " vec2 q0=img(uv),q=q0,f=q0; if(uMove>.5){ for(int i=0;i<3;i++){ q=q0+sh(uv,texture2D(uD,q).g); f=q0+sh(uv,texture2D(uD,f).r); } }\n"
            + " float near=texture2D(uD,f).r, a=smoothstep(.18,.82,texture2D(uM,f).r); a*=1.-uDark*uOnly;\n"
            + " vec3 c=uBack==0?mix(crisp(q),texture2D(uB,q).rgb,smoothstep(.10,.60,texture2D(uM,q).g)):back(q); if(uBlur>.01) c=mix(c,soft(q),clamp(uBlur*1.6,0.,1.)); c=tone(c); float body=uDark>.001||uBack>1?gl(f):0.; if(uBack>1) c*=1.-.34*gl(f-vec2(.02,.018))*(1.-uDark); c*=1.-uDark; \n"
            + " if(uDark>.001) c+=uAc.rgb*uDark*(1.-uOnly)*(.30*pow(smoothstep(.0,.8,max(body,.7*gl(q0-vec2(0.,.01)))),1.6)+.05*smoothstep(.75,.15,length((uv-vec2(.5,.42))*vec2(1.,1./uAsp))))*smoothstep(1.05,.45,uv.y);\n"
            + " vec4 t=vec4(0.); vec2 cu=vec2(0.); if(uClock==1){ cu=(uv-uCr.xy)/uCr.zw; t=clk(cu);\n"
            + "  if(uShade>.5){ float s=clk(cu-vec2(.0,.010*uAsp*1.6)/uCr.zw).b; c*=1.-.34*s*(1.-uFade*.9)*(1.-t.r)*(1.-uDark); } }\n"
            + " if(uFx>0) c+=fx(uv,1.)*(1.-uDark*.8); if(uFx==5&&a<.99){ vec3 l=aura(q0)*(1.-uDark*.55); c=c+l*(1.-c*.75); }\n"
            + " float occ=0.; vec4 nb=vec4(0.); if(uClock==1&&t.r>.02){ nb=near8(f); occ=smoothstep(.10,.85,gl(f+vec2(.012,.010)))*(1.-uDark); }\n"
            + " if(uClock==1){ vec4 k=ink(t.r,t,cu,q,uv); if(uMat==3||uMat==4) k.a*=step(.5,uGlow); k.rgb*=mix(1.,.94,uDark)*(1.-.46*occ*(1.-a)); if(nb.a>.01&&uMat!=3&&uMat!=4) k.rgb=mix(k.rgb,k.rgb*.45+nb.rgb/nb.a*.75,min(nb.a/8.,1.)*(uMat==1||uMat==2?.75:.38)*(1.-a)); c=mix(c,k.rgb,k.a);\n"
            + "  vec3 inf=mix(uC1.rgb,vec3(1.),.35); c=mix(c,inf*mix(1.,.62,uDark),t.a*.94); }\n"
            + " vec3 s=tone(crisp(f)); if(uDark>.001){ float l=dot(s,vec3(.299,.587,.114)); vec3 d=mix(vec3(l),s,1.08); d=clamp(d,0.,1.); d=mix(d,d*d*(3.-2.*d),.55)*.80;\n"
            + "  float rim=1.-smoothstep(.34,.90,body); d+=uAc.rgb*rim*(.10+.75*l)*.62; d*=mix(.10,1.,smoothstep(1.02,.52,uv.y)); s=mix(s,min(d,1.),uDark); } c=mix(c,s,a);\n"
            + " if(uClock==1&&uGlow<1.5){ vec4 k=ink(t.g,t,cu,f,uv); if((uMat==3||uMat==4)&&uGlow>.5) k.a*=step(.004,t.g); c=mix(c,k.rgb*mix(1.,.94,uDark),k.a); }\n"
            + " if(uFx>0) c+=fx(uv,0.)*(1.-uDark*.8)*(1.-.75*a)*.8;\n"
            + " c+=(hash(uv*731.+fract(uTime))-.5)/255.;\n"
            + " float al=1.; if(uReveal<1.){ vec2 v=(uv-uOrg)*vec2(1.,1./uAsp); float d=length(v)-near*a*.22; float r=uReveal*2.5-.25; al=smoothstep(r+.02,r-.22,d);\n"
            + "  float ring=smoothstep(.20,.0,abs(d-r+.10)); c+=ring*uAc.rgb*.42*(1.-uReveal); }\n"
            + " gl_FragColor=vec4(c*al,al); }";

    private final Context c;
    private final int prog;
    private int clock, was;
    private ClockArt wasArt;
    private final HashMap<String, Integer> loc = new HashMap<>();
    ClockArt art;
    private Look artLook;
    private long artKey;
    private int aw, ah;

    Painter(Context c) {
        this.c = c;
        prog = Egl.program(FRAG);
        clock = Egl.texture();
        was = Egl.texture();
        GLES20.glUseProgram(prog);
        String[] s = {"uP", "uB", "uM", "uD", "uC", "uS", "uG"};
        for (int i = 0; i < s.length; i++) GLES20.glUniform1i(at(s[i]), i);
    }

    private int at(String n) {
        Integer i = loc.get(n);
        if (i == null) loc.put(n, i = GLES20.glGetUniformLocation(prog, n));
        return i;
    }

    private void f(String n, float v) { GLES20.glUniform1f(at(n), v); }
    private void i(String n, int v) { GLES20.glUniform1i(at(n), v); }
    private void col(String n, int v) { GLES20.glUniform4f(at(n), (v >> 16 & 255) / 255f, (v >> 8 & 255) / 255f, (v & 255) / 255f, 1); }

    private static float light(int c) { return ((c >> 16 & 255) * .299f + (c >> 8 & 255) * .587f + (c & 255) * .114f) / 255; }
    private static int top(int c) { return Math.max(c >> 16 & 255, Math.max(c >> 8 & 255, c & 255)); }
    private static int mix(int a, int b, float k) {
        int r = 0xFF;
        for (int i = 16; i >= 0; i -= 8) r = r << 8 | Math.round((a >> i & 255) + ((b >> i & 255) - (a >> i & 255)) * k);
        return r;
    }

    /** The colour a digit takes on the dark scene: black ink would vanish there, so it borrows the backdrop's colour or its partner's. */
    static int lit(int c, int other, Look l) {
        if (light(c) >= .28f) return c;
        if (top(c) < 90) c = l.back >= 2 && top(l.b1) >= 90 ? l.b1 : top(other) >= 90 ? other : 0xFFFFFFFF;
        float k = Math.max(1, 242f / top(c));
        c = 0xFF << 24 | Math.min(255, (int) ((c >> 16 & 255) * k)) << 16 | Math.min(255, (int) ((c >> 8 & 255) * k)) << 8 | Math.min(255, (int) ((c & 255) * k));
        while (light(c) < .28f) c = mix(c, 0xFFFFFFFF, .06f);
        return c;
    }

    Tex upload(String id, Pack p) {
        Tex t = new Tex();
        t.id = id; t.key = p.small ? id + "~" : id;
        t.aspect = p.part[0].getWidth() / (float) p.part[0].getHeight();
        for (int i = 0; i < 4; i++) t.t[i] = Egl.texture(p.part[i]);
        // Shrunk in halves, so the blur is even; drawn back large it is the frosted glass.
        Bitmap b = p.part[1];
        while (b.getWidth() > 60) { Bitmap n = Bitmap.createScaledBitmap(b, Math.max(24, b.getWidth() / 2), Math.max(48, b.getHeight() / 2), true); if (b != p.part[1]) b.recycle(); b = n; }
        t.t[4] = Egl.texture(b);
        if (b != p.part[1]) b.recycle();
        b = p.part[2];
        while (b.getWidth() > 60) { Bitmap n = Bitmap.createScaledBitmap(b, Math.max(24, b.getWidth() / 2), Math.max(48, b.getHeight() / 2), true); if (b != p.part[2]) b.recycle(); b = n; }
        t.t[5] = Egl.texture(b);
        if (b != p.part[2]) b.recycle();
        b = Bitmap.createScaledBitmap(p.part[0], 80, 160, true);
        t.glow = Glass.accent(b);
        b.recycle();
        return t;
    }

    /** Draws the clock picture again if the minute, the battery text or its style has changed. */
    void prepare(Look l, int w, int h, boolean stale) {
        long key = ClockArt.now() / 60_000;
        if (!stale && art != null && key == artKey && aw == w && ah == h && l.sameArt(artLook)) return;
        art = ClockArt.draw(c, l, w, h);
        artLook = l.copy(); artKey = key; aw = w; ah = h;
        Egl.bytes(clock, art.w, art.h, art.px);
        art.px = null;
    }

    /** Keeps the clock of the design that is leaving, so both can be drawn while one gives way to the other. */
    void leave() { int t = was; was = clock; clock = t; wasArt = art; art = null; artLook = null; }

    /** Everything that changes from scene to scene, as plain numbers that can be blended. */
    static final int DARK = 0, ZOOM = 1, CS = 2, CX = 3, CY = 4, CA = 5, BLUR = 6;

    static float[] scene(Look l, int s) {
        // The lock screen belongs to the phone's own clock: there only the picture shows, and ours waits behind the subject, a
        // little lower, so that it rises from there on the way home. Always-on and home share one place, so nothing jumps.
        boolean small = s == Look.HOME && l.home == 1, lock = s == Look.LOCK;
        return new float[]{s == Look.AOD ? 1 : 0, s == Look.AOD ? 1.05f : 1.02f, small ? .72f : lock ? .95f : 1,
                l.x, small ? l.y + .03f : lock ? l.y + .045f : l.y, lock || s == Look.HOME && l.home == 2 ? 0 : 1, l.blur};
    }

    void draw(Look l, Tex t, float[] p, float tx, float ty, float dolly, float reveal, float ox, float oy, float time, int w, int h, boolean withClock, boolean leaving) {
        ClockArt art = leaving ? wasArt : this.art;
        GLES20.glUseProgram(prog);
        for (int k = 0; k < 4; k++) { GLES20.glActiveTexture(GLES20.GL_TEXTURE0 + k); GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, t.t[k]); }
        GLES20.glActiveTexture(GLES20.GL_TEXTURE5); GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, t.t[4]);
        GLES20.glActiveTexture(GLES20.GL_TEXTURE4); GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, leaving ? was : clock);
        GLES20.glActiveTexture(GLES20.GL_TEXTURE6); GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, t.t[5]);
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0);
        GLES20.glUniform2f(at("uOrg"), ox, oy);
        col("uAc", t.glow);
        float as = w / (float) h;
        GLES20.glUniform2f(at("uFit"), t.aspect > as ? as / t.aspect : 1, t.aspect > as ? 1 : t.aspect / as);
        f("uAsp", as);
        f("uZoom", p[ZOOM] + .035f * l.tilt);
        GLES20.glUniform2f(at("uTilt"), tx * l.tilt * .075f, ty * l.tilt * .06f);
        f("uMove", Math.abs(tx) + Math.abs(ty) > .0005f && l.tilt > 0 || Math.abs(dolly) > .0005f ? 1 : 0);
        f("uDolly", dolly); f("uDark", p[DARK]); f("uBlur", p[BLUR]); f("uReveal", reveal); f("uTime", time); f("uOnly", l.aod == 1 ? 1 : 0);
        f("uShade", l.shadow ? 1 : 0); f("uAng", (float) Math.toRadians(l.angle)); f("uAlpha", l.alpha);
        boolean rest = l.ob >= 0 && !l.pack[Look.HOME].equals(t.id);
        i("uBack", rest ? l.ob : l.back); col("uB1", rest ? l.o1 : l.b1); col("uB2", rest ? l.o2 : l.b2); f("uFade", l.fade); i("uMat", l.material); i("uTone", l.tone); i("uFx", l.fx);
        boolean on = withClock && p[CA] > .01f && art != null;
        i("uClock", on ? 1 : 0);
        // Neon and outline spill past the digits, so they need to know whether anything stands in front of the subject.
        f("uGlow", l.depth == 0 ? 2 : l.depth == 1 ? 0 : 1);
        col("uC1", mix(l.c1, lit(l.c1, l.c2, l), p[DARK])); col("uC2", mix(l.c2, lit(l.c2, l.c1, l), p[DARK]));
        if (on) {
            float s = p[CS] * (.86f + .14f * p[CA]), x = p[CX] + tx * l.tilt * .012f, y = p[CY] + ty * l.tilt * .01f * as;
            GLES20.glUniform4f(at("uCr"), x + (art.left - art.cx) * s, y + (art.top - art.cy) * s, (art.right - art.left) * s, (art.bottom - art.top) * s);
            GLES20.glUniform2f(at("uCc"), x, y);
            f("uAlpha", l.alpha * p[CA]);
            double r = Math.toRadians(l.rot);
            GLES20.glUniform4f(at("uLoc"), (float) Math.cos(r), (float) Math.sin(r), art.lw * s, art.lh * s);
            f("uCut", !l.split ? -9 : art.tall ? art.cut + 6 : art.cut);
        }
        Egl.quad();
    }

    /** One finished still, made away from any screen. */
    static Bitmap still(Context c, Look l, int scene, int w, int h, float tx, float ty, boolean withClock) {
        Pack pk = Pack.load(c, l.pack[scene], w);
        if (pk == null) return null;
        Egl e = new Egl();
        Painter p = null;
        Tex t = null;
        try {
            e.buffer(w, h);
            p = new Painter(c);
            t = p.upload(l.pack[scene], pk);
            p.prepare(l, w, h, true);
            GLES20.glViewport(0, 0, w, h);
            GLES20.glDisable(GLES20.GL_BLEND);
            p.draw(l, t, scene(l, scene), tx, ty, 0, 1, .5f, .66f, 3, w, h, withClock, false);
            return Egl.read(w, h);
        } catch (RuntimeException | OutOfMemoryError x) { android.util.Log.w("Bloom", "still failed", x); return null; }
        finally { pk.recycle(); if (t != null) t.free(); if (p != null) p.close(); e.close(); }
    }
}
