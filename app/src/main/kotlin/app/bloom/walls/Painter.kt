package app.bloom.walls

import android.content.Context
import android.graphics.Bitmap
import android.opengl.GLES20

/** Draws one frame of a scene. Holds the GL program and textures; every call must come from the thread that owns them. */
class Painter(private val c: Context) {
    /** The photo textures of one wallpaper. */
    class Tex {
        lateinit var id: String
        lateinit var key: String
        var t = IntArray(6)
        var aspect = 0f
        var glow = 0xFFFFFFFF.toInt()
        var exact = false
        /** Counted by the pool; only Painter touches it. */
        var users = 1
        /** Lets go of it; the last one out removes it. */
        fun free() {
            synchronized(POOL) { if (--users > 0) return; if (POOL[key] === this) POOL.remove(key) }
            Egl.free(*t)
        }
    }

    fun close() { Egl.free(clock, was); GLES20.glDeleteProgram(prog) }

    private val prog: Int
    private var clock: Int
    private var was: Int
    private var wasArt: ClockArt? = null
    private val loc = HashMap<String, Int>()
    var art: ClockArt? = null
    private var artLook: Look? = null
    private var artKey = 0L
    private var aw = 0
    private var ah = 0

    init {
        prog = Egl.program(FRAG)
        clock = Egl.texture()
        was = Egl.texture()
        GLES20.glUseProgram(prog)
        val s = arrayOf("uP", "uB", "uM", "uD", "uC", "uS", "uG")
        for (i in s.indices) GLES20.glUniform1i(at(s[i]), i)
    }

    private fun at(n: String): Int {
        var i = loc[n]
        if (i == null) { i = GLES20.glGetUniformLocation(prog, n); loc[n] = i }
        return i
    }

    private fun f(n: String, v: Float) { GLES20.glUniform1f(at(n), v) }
    private fun i(n: String, v: Int) { GLES20.glUniform1i(at(n), v) }
    private fun col(n: String, v: Int) { GLES20.glUniform4f(at(n), ((v shr 16) and 255) / 255f, ((v shr 8) and 255) / 255f, (v and 255) / 255f, 1f) }

    fun upload(id: String, p: Pack): Tex {
        val t = Tex()
        t.id = id; t.key = if (p.small) "$id~" else id
        t.exact = p.exact
        val photo = p.part[0]!!
        val behind = p.part[1]!!
        val mask = p.part[2]!!
        t.aspect = photo.width / photo.height.toFloat()
        for (i in 0 until 4) t.t[i] = Egl.texture(p.part[i]!!)
        // Shrunk in halves, so the blur is even; drawn back large it is the frosted glass.
        var b: Bitmap = behind
        while (b.width > 60) { val n = Bitmap.createScaledBitmap(b, Math.max(24, b.width / 2), Math.max(48, b.height / 2), true); if (b !== behind) b.recycle(); b = n }
        t.t[4] = Egl.texture(b)
        if (b !== behind) b.recycle()
        b = mask
        while (b.width > 60) { val n = Bitmap.createScaledBitmap(b, Math.max(24, b.width / 2), Math.max(48, b.height / 2), true); if (b !== mask) b.recycle(); b = n }
        t.t[5] = Egl.texture(b)
        if (b !== mask) b.recycle()
        b = Bitmap.createScaledBitmap(photo, 80, 160, true)
        t.glow = Glass.accent(b)
        b.recycle()
        return t
    }

    /** Draws the clock picture again if the minute, the battery text or its style has changed. */
    fun prepare(l: Look, w: Int, h: Int, stale: Boolean) {
        val key = ClockArt.now() / 60_000
        if (!stale && art != null && key == artKey && aw == w && ah == h && l.sameArt(artLook)) return
        val a = ClockArt.draw(c, l, w, h)
        art = a
        artLook = l.copy(); artKey = key; aw = w; ah = h
        Egl.bytes(clock, a.w, a.h, a.px!!)
        a.px = null
    }

    /** Keeps the clock of the design that is leaving, so both can be drawn while one gives way to the other. */
    fun leave() { val t = was; was = clock; clock = t; wasArt = art; art = null; artLook = null }

    fun draw(l: Look, t: Tex, p: FloatArray, tx: Float, ty: Float, dolly: Float, reveal: Float, ox: Float, oy: Float, time: Float, amt: Float, w: Int, h: Int, withClock: Boolean, leaving: Boolean) {
        val art = if (leaving) wasArt else this.art
        GLES20.glUseProgram(prog)
        for (k in 0 until 4) { GLES20.glActiveTexture(GLES20.GL_TEXTURE0 + k); GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, t.t[k]) }
        GLES20.glActiveTexture(GLES20.GL_TEXTURE5); GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, t.t[4])
        GLES20.glActiveTexture(GLES20.GL_TEXTURE4); GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, if (leaving) was else clock)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE6); GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, t.t[5])
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glUniform2f(at("uOrg"), ox, oy)
        col("uAc", t.glow)
        val asp = w / h.toFloat()
        GLES20.glUniform2f(at("uFit"), if (t.aspect > asp) asp / t.aspect else 1f, if (t.aspect > asp) 1f else t.aspect / asp)
        f("uAsp", asp)
        f("uZoom", p[ZOOM] + .058f * l.tilt)
        GLES20.glUniform2f(at("uTilt"), tx * l.tilt * SWING, ty * l.tilt * SWING * .85f)
        f("uMove", if ((Math.abs(tx) + Math.abs(ty)) * l.tilt > .0005f || Math.abs(dolly) > .0005f) 1f else 0f)
        f("uDolly", dolly); f("uDark", p[DARK]); f("uBlur", p[BLUR]); f("uReveal", reveal); f("uTime", time); f("uOnly", if (l.aod == 1) 1f else 0f)
        f("uShade", if (l.shadow) 1f else 0f); f("uAng", Math.toRadians(l.angle.toDouble()).toFloat()); f("uAlpha", l.alpha)
        val rest = l.ob >= 0 && l.pack[Look.HOME] != t.id
        i("uBack", if (rest) l.ob else l.back); col("uB1", if (rest) l.o1 else l.b1); col("uB2", if (rest) l.o2 else l.b2); f("uFade", l.fade); f("uExact", if (t.exact) 1f else 0f); f("uGlass", l.glass); i("uMat", l.material); i("uTone", l.tone); i("uFx", if (amt > .012f && p[DARK] < .99f) l.fx else 0); f("uAmt", amt)
        val on = withClock && p[CA] > .01f && art != null
        i("uClock", if (on) 1 else 0)
        // Neon and outline spill past the digits, so they need to know whether anything stands in front of the subject.
        f("uGlow", if (l.depth == 0) 2f else if (l.depth == 1) 0f else 1f)
        col("uC1", mix(l.c1, lit(l.c1, l.c2, l), p[DARK])); col("uC2", mix(l.c2, lit(l.c2, l.c1, l), p[DARK]))
        if (on && art != null) {
            val s = p[CS] * (.86f + .14f * p[CA])
            val x = p[CX] + tx * l.tilt * SWING * .13f + p[DARK] * tx * .012f
            val y = p[CY] + (ty * l.tilt * SWING * .11f + p[DARK] * ty * .012f) * asp
            GLES20.glUniform4f(at("uCr"), x + (art.left - art.cx) * s, y + (art.top - art.cy) * s, (art.right - art.left) * s, (art.bottom - art.top) * s)
            GLES20.glUniform2f(at("uCc"), x, y)
            f("uAlpha", l.alpha * p[CA])
            val r = Math.toRadians(l.rot.toDouble())
            GLES20.glUniform4f(at("uLoc"), Math.cos(r).toFloat(), Math.sin(r).toFloat(), art.lw * s, art.lh * s)
            f("uCut", if (!l.split) -9f else if (art.tall) art.cut + 6 else art.cut)
        }
        Egl.quad()
    }

    companion object {
        private val POOL = HashMap<String, Tex>()

        /** A photo another surface has on the graphics chip already: ready at once, nothing is loaded. */
        fun take(id: String, small: Boolean): Tex? {
            if (!Egl.shared) return null
            // A small preview may borrow the full picture; a full screen never gets the small one.
            return synchronized(POOL) { var t = POOL[id]; if (t == null && small) t = POOL["$id~"]; if (t != null) t.users++; t }
        }

        /** Loaded by two at the same time: the first one counts. */
        fun share(t: Tex): Tex {
            if (!Egl.shared) return t
            GLES20.glFinish()
            val was = take(t.id, t.key.endsWith("~"))
            if (was != null) { t.free(); return was }
            synchronized(POOL) { POOL.put(t.key, t) }
            return t
        }

        private const val FRAG = "precision highp float;\n" +
            "varying vec2 uv;\n" +
            "uniform sampler2D uP,uB,uM,uD,uC,uS,uG;\n" +
            "uniform vec2 uFit,uTilt,uCc; uniform vec4 uCr,uC1,uC2,uB1,uB2,uLoc,uAc; uniform vec2 uOrg;\n" +
            "uniform float uAsp,uZoom,uDolly,uDark,uBlur,uAng,uAlpha,uReveal,uTime,uOnly,uShade,uGlow,uFade,uCut,uMove,uAmt,uExact,uGlass;\n" +
            "uniform int uMat,uTone,uFx,uClock,uBack;\n" +
            "float hash(vec2 p){ p=fract(p*vec2(123.34,456.21)); p+=dot(p,p+45.32); return fract(p.x*p.y); }\n" +
            "vec2 img(vec2 p){ return .5+(p-.5)*uFit/uZoom; }\n" +
            "vec2 sh(vec2 p,float d){ d-=.50; return (uTilt*vec2(1.,uAsp)-(p-.5)*uDolly)*d*uFit/uZoom; }\n" +
            "vec3 tone(vec3 c){\n" +
            " if(uTone==0) return c; float l=dot(c,vec3(.299,.587,.114));\n" +
            " if(uTone==1) return vec3(l); if(uTone==2) return mix(vec3(l),c,.75)*vec3(1.12,1.,.8)+vec3(.02,.005,0.);\n" +
            " if(uTone==3) return mix(vec3(l),c,.7)*vec3(.82,.98,1.18); if(uTone==4){ l=smoothstep(.08,.85,l); return vec3(l*l*(1.6-.6*l)); }\n" +
            " if(uTone==5) return mix(vec3(.10,.03,.22),mix(vec3(.85,.25,.75),vec3(1.,.93,.86),smoothstep(.45,1.,l)),smoothstep(0.,.75,l));\n" +
            " return clamp(mix(vec3(l),c,1.45),0.,1.); }\n" +
            // The scene behind the subject, soft or sharp.
            "vec3 bk(vec2 q,vec3 c){ if(uBack==0) return c; float l=dot(c,vec3(.299,.587,.114)); if(uBack==1) return vec3(l)*vec3(.97,.98,1.03);\n" +
            " vec2 u=.5+(q-.5)*uZoom/uFit; float grain=.93+.14*l;\n" +
            " if(uBack==2) return mix(uB1.rgb,uB2.rgb,smoothstep(-.0015,.0015,u.x-.455-(u.y-.5)*.012))*grain;\n" +
            " if(uBack==3){ vec2 d=(u-.5)*vec2(1.,1./uAsp); float s=d.x*.857+d.y*(-.515), n=floor(s*34.), h=hash(vec2(n,3.)), h2=hash(vec2(floor(s*11.),9.)); float edge=smoothstep(.16,.62,abs(s+.02)); float k=step(1.-edge*.85,h)*(.45+.55*h2); k=max(k,.30*smoothstep(-.2,1.1,d.y)*(1.-edge)); return mix(uB2.rgb,uB1.rgb,k)*grain; }\n" +
            " if(uBack==4) return mix(uB1.rgb,uB2.rgb,smoothstep(0.,1.,u.y))*grain;\n" +
            " vec2 d=(u-vec2(.5,.42))*vec2(1.,1./uAsp); float r=length(d); return mix(uB1.rgb*1.06,uB2.rgb,smoothstep(.10,.78,r))+uB1.rgb*.35*smoothstep(.012,0.,abs(r-.40)); }\n" +
            "float want=1.; vec4 drift=vec4(0.);\n" +
            "vec3 back(vec2 q){ return bk(q,mix(texture2D(uP,q).rgb,texture2D(uB,q).rgb,smoothstep(.10,.60,texture2D(uM,q).g))); }\n" +
            // The photo as crisp as its original: takes back the softness that scaling to the screen adds.
            "vec3 crisp(vec2 q){ vec3 c=texture2D(uP,q).rgb; vec2 e=vec2(.00083,.00042); vec3 n=(texture2D(uP,q+vec2(e.x,0.)).rgb+texture2D(uP,q-vec2(e.x,0.)).rgb+texture2D(uP,q+vec2(0.,e.y)).rgb+texture2D(uP,q-vec2(0.,e.y)).rgb)*.25; return clamp(c+clamp((c-n)*.55,-.06,.06),0.,1.); }\n" +
            "vec3 soft(vec2 q){ vec2 e=vec2(.014,.007); return bk(q,(texture2D(uS,q+e).rgb+texture2D(uS,q-e).rgb+texture2D(uS,q+vec2(e.x,-e.y)).rgb+texture2D(uS,q-vec2(e.x,-e.y)).rgb)*.25); }\n" +
            // How much subject there is around a point: its light on black, and its shade on the digits.
            "float gl(vec2 q){ vec2 e=vec2(.020,.010); return (texture2D(uG,q+e).r+texture2D(uG,q-e).r+texture2D(uG,q+vec2(e.x,-e.y)).r+texture2D(uG,q-vec2(e.x,-e.y)).r)*.25; }\n" +
            "vec3 pal(float t){ return .5+.5*cos(6.2832*(t+vec3(0.,.33,.67))); }\n" +
            "vec4 clk(vec2 c){ vec2 i=step(vec2(0.),c)*step(c,vec2(1.)); return texture2D(uC,c)*i.x*i.y; }\n" +
            // One pixel of clock: colour and how solid it is.
            "vec4 ink(float cov,vec4 t,vec2 c,vec2 q,vec2 p){\n" +
            " vec2 g=(p-uCc)*vec2(1.,1./uAsp); g=vec2(g.x*uLoc.x+g.y*uLoc.y,g.y*uLoc.x-g.x*uLoc.y)/uLoc.zw; vec2 dir=vec2(cos(uAng),sin(uAng)); float mixc=clamp(dot(g,dir)*.5+.5,0.,1.); if(uCut>-3.) mixc=step(uCut,g.x); if(uCut>3.) mixc=step(uCut-6.,g.y); vec3 tint=mix(uC1.rgb,uC2.rgb,mixc);\n" +
            " float low=g.y; if(uCut>3.) low=g.y<uCut-6.?(g.y+1.)/(uCut-5.)*2.-1.:(g.y-uCut+6.)/(7.-uCut)*2.-1.; float a=uAlpha*(1.-uFade*smoothstep(-.05,1.02,low)); cov*=uMat==1?1.-uFade*smoothstep(-.05,1.02,low):1.;\n" +
            " if(uMat==0) return vec4(tint,cov*a);\n" +
            " vec2 e=vec2(.0022,.0022*uAsp)/uCr.zw; float hx=clk(c+vec2(e.x,0.)).b-clk(c-vec2(e.x,0.)).b, hy=clk(c+vec2(0.,e.y)).b-clk(c-vec2(0.,e.y)).b;\n" +
            " vec2 n=vec2(hx,hy)*3.2; float ln=length(n); vec2 L=normalize(vec2(-.55,-.85)+uTilt*18.); float lit=dot(-n/(ln+.0001),-L);\n" +
            " float rim=smoothstep(.12,.75,ln);\n" +
            " if(uMat==1){\n" +
            // A drop of glass: flat and clear in the middle, bending the scene towards its edge, with a thin bright line where light catches it.
            "  vec2 nd=n/(ln+.0001); float h=clamp((t.b-.42)*2.1,0.,1.), bend=pow(1.-h,1.7)*smoothstep(.02,.16,ln); vec2 k=-nd*bend*.052*vec2(1.,uAsp)*uFit;\n" +
            "  vec3 r=vec3(back(q+k*.90).r,back(q+k).g,back(q+k*1.10).b);\n" +
            "  if(uGlass>.02){ vec3 s=r; float R=.003+.017*uGlass, w=0., j=hash(p*733.)*.785; for(int i=0;i<8;i++){ float th=float(i)*.7854+j; s+=back(q+k+vec2(cos(th),sin(th)*uAsp)*R*(mod(float(i),2.)>.5?1.:.55)*uFit); } s/=9.; s=mix(s,soft(q+k),smoothstep(.35,1.,uGlass)); r=mix(r,s,smoothstep(.02,.22,uGlass)); }\n" +
            "  r=r*(1.-drift.a*(1.-.5*uGlass))+drift.rgb*(1.-.45*uGlass);\n" +
            "  float l=dot(r,vec3(.299,.587,.114)); r=mix(vec3(l),r,1.12); r=mix(r*1.06+.065,tint*(.62+.38*l),mix(.10,.52,uGlass));\n" +
            "  float e=pow(1.-h,2.6), up=max(-lit,0.), dn=max(lit,0.); r*=1.-.20*pow(1.-h,1.2)*(1.-up)*(1.-.5*uGlass);\n" +
            "  r+=vec3(1.,.995,.98)*e*(.34+1.10*up*up+.60*dn*dn*dn)*(1.-.45*uGlass); r+=.05*smoothstep(.5,-1.,g.y);\n" +
            "  return vec4(clamp(r,0.,1.),cov*mix(1.,a,.6)); }\n" +
            " if(uMat==3){ float ring=1.-smoothstep(.10,.34,abs(t.b-.52)); ring*=ring; float gl=t.b*(1.-cov*.55); vec3 r=mix(tint,vec3(1.),ring*.75); return vec4(r,clamp(ring+gl*.55,0.,1.)*a); }\n" +
            " if(uMat==4){ float ring=1.-smoothstep(.10,.24,abs(t.b-.56)); return vec4(tint,ring*a); }\n" +
            " if(uMat==5){ float v=g.y*.5+n.y*1.3+n.x*.5+uTilt.y*9.+uTilt.x*6.; float b=.5+.5*sin(v*5.2); vec3 r=mix(vec3(.10,.11,.15),vec3(.98,.99,1.),smoothstep(.12,.9,b)); r=mix(r,vec3(.55,.62,.75),.25*sin(v*11.)*.5+.12); r*=mix(vec3(1.),tint,.75); r+=rim*max(-lit,0.)*.5; return vec4(min(r,1.),cov*a); }\n" +
            " if(uMat==6){ float s=.5-lit*.5; vec3 r=tint*(.84+.16*(1.-ln)); r+=rim*(s-.42)*.75; return vec4(clamp(r,0.,1.),cov*a); }\n" +
            " vec3 r=pal(g.x*.35+g.y*.22+ln*.5+uTilt.x*9.+uTilt.y*6.+.1); r=mix(r,soft(q)+.12,.28); r=mix(r,vec3(1.),.22+rim*max(-lit,0.)*.6); return vec4(min(r*mix(vec3(1.),tint,.5),1.),cov*a); }\n" +
            "vec4 near8(vec2 f){ vec4 s=vec4(0.); for(int i=0;i<8;i++){ float t=float(i)*.7854+.3; vec2 o=vec2(cos(t),sin(t)*uAsp)*(.030+.022*mod(float(i),2.))*uFit; vec2 k=f+o; float w=smoothstep(.3,.9,texture2D(uM,k).r); s+=vec4(texture2D(uP,k).rgb*w,w); } return s; }\n" +
            // What drifts behind the subject: 1 glow, 2 snow, 3 rain, 4 stars, 5 petals, 6 leaves. Colour, and how much it covers.
            "vec4 fx(vec2 p,float layer){\n" +
            " vec4 r=vec4(0.); vec2 a=vec2(1.,1./uAsp); float T=uTime;\n" +
            " if(uFx==4&&layer>.5){ vec2 u=p*a; float k=floor(T/6.), e=fract(T/6.)*6.; if(e<1.1){ vec2 dir=normalize(vec2(hash(vec2(k,2.))>.5?.9:-.9,.42)); vec2 m=vec2(.15+.7*hash(vec2(k,5.)),.08+.55*hash(vec2(k,9.)))+dir*(e-.4)*.75;\n" +
            "  vec2 d=u-m; float l=-dot(d,dir), x=abs(d.x*dir.y-d.y*dir.x); r.rgb+=vec3(.92,.96,1.)*smoothstep(.0042,0.,x)*step(0.,l)*pow(max(1.-l/.26,0.),2.)*smoothstep(0.,.15,e)*smoothstep(1.1,.6,e); } }\n" +
            " for(int i=0;i<3;i++){ if(layer<.5&&i>1) break; float f=float(i)+layer*3.; float z=1.+f*.55;\n" +
            "  if(uFx==3){ vec2 s=p*a*vec2(16./z,2.6/z); s.x+=s.y*.12; float col=floor(s.x); s.y-=T*(2.6+hash(vec2(col,f))*1.4); vec2 c=floor(s),o=fract(s)-.5; float h=hash(c+f*17.); float w=smoothstep(.06,.0,abs(o.x+(h-.5)*.7))*smoothstep(.5,.1,abs(o.y))*step(.45,h); r+=vec4(vec3(.72,.84,1.)*.42,.10)*w; continue; }\n" +
            "  float n=(uFx==1?6.:uFx==4?11.:uFx==2?9.:5.)/z; if(uFx==4) n=9.+f*3.; vec2 s=p*a*n; float t=T*(uFx==1?-.16:uFx==2?.55:uFx==4?0.:.42);\n" +
            "  s.y-=t*(1.+f*.18); if(uFx!=4) s.x+=sin(T*.5+f*2.+s.y*.8)*.28; else s.x+=T*.012*(1.+f*.3); if(uFx>4) s.x-=T*.10*(1.+f*.15);\n" +
            "  vec2 c=floor(s),o=fract(s)-.5; float h=hash(c+f*31.),h2=hash(c+f*11.+7.); o+=vec2(h-.5,h2-.5)*.6; float d=length(o);\n" +
            "  if(uFx==1){ float on=step(.50,h)*pow(.5+.5*sin(T*(.8+h2)+h*40.),1.5); vec3 g=mix(vec3(1.,.86,.52),uAc.rgb,.45); g/=max(max(g.r,g.g),max(g.b,.2)); r.rgb+=on*(smoothstep(.05,.0,d)*mix(g,vec3(1.),.6)+smoothstep(.20,0.,d)*smoothstep(.20,0.,d)*g*.55); }\n" +
            "  else if(uFx==2){ float sz=.045+.065*h2; float b=smoothstep(sz,sz*.15,d)*step(.35,h)*(.95-.07*f); r+=vec4(vec3(.96,.98,1.)*b,b)*(1.-r.a); }\n" +
            "  else if(uFx==4){ float on=step(.62,h)*(.18+.82*pow(.5+.5*sin(T*(1.1+h2*1.6)+h*50.),3.)); vec3 g=mix(vec3(.78,.88,1.),vec3(1.,.93,.80),h2); r.rgb+=on*g*(smoothstep(.030+.03*h2,0.,d)+smoothstep(.16,0.,d)*.14+(h2>.6?smoothstep(.010,0.,min(abs(o.x),abs(o.y)))*smoothstep(.15,0.,d)*.7:0.)); }\n" +
            "  else { float w=T*(.7+h)*(h2>.5?1.:-1.)+h*6.28; vec2 q=vec2(o.x*cos(w)-o.y*sin(w),o.x*sin(w)+o.y*cos(w)); float turn=.30+.70*abs(sin(T*(.9+h2)+h*20.)); q.y/=turn; float L=(uFx==5?.085:.105)*(.75+.5*h2), x=q.x/L; float W=L*(uFx==5?.62:.42)*(1.-x*x)*(uFx==5?1.+.35*x:1.);\n" +
            "   float b=smoothstep(.014,-.004,abs(q.y)-W)*step(abs(x),1.)*step(.52,h); vec3 g=uFx==5?mix(vec3(1.,.60,.74),vec3(1.,.88,.92),h2):mix(vec3(.80,.22,.06),vec3(1.,.70,.18),h2); g*=.80+.20*turn; g*=1.-.18*smoothstep(.010,0.,abs(q.y)); b*=.95; r+=vec4(g*b,b)*(1.-r.a); } }\n" +
            " return r*uAmt*(1.-uDark); }\n" +
            "void main(){\n" +
            " vec2 q0=img(uv),q=q0,f=q0; if(uMove>.5){ for(int i=0;i<3;i++){ q=q0+sh(uv,texture2D(uD,q).g); f=q0+sh(uv,texture2D(uD,f).r); } }\n" +
            // An untouched photo shows as it is until its layers part.
            " if(uExact>.5) want=smoothstep(.0006,.0060,length((q-f)*vec2(1.,1./uAsp)));\n" +
            " float near=texture2D(uD,f).r, a=smoothstep(.18,.82,texture2D(uM,f).r); a*=1.-uDark*uOnly;\n" +
            " vec3 c=uBack==0?mix(crisp(q),texture2D(uB,q).rgb,smoothstep(.10,.60,texture2D(uM,q).g)*want):back(q); if(uBlur>.01) c=mix(c,soft(q),clamp(uBlur*1.6,0.,1.)); c=tone(c); float body=uDark>.001||uBack>1?gl(f):0.; if(uBack>1) c*=1.-.34*gl(f-vec2(.02,.018))*(1.-uDark); c*=1.-uDark; \n" +
            " if(uDark>.001) c+=uAc.rgb*uDark*(1.-uOnly)*(.30*pow(smoothstep(.0,.8,max(body,.7*gl(q0-vec2(0.,.01)))),1.6)+.05*smoothstep(.75,.15,length((uv-vec2(.5,.42))*vec2(1.,1./uAsp))))*smoothstep(1.05,.45,uv.y);\n" +
            " vec4 t=vec4(0.); vec2 cu=vec2(0.); if(uClock==1){ cu=(uv-uCr.xy)/uCr.zw; t=clk(cu);\n" +
            "  if(uShade>.5){ float s=clk(cu-vec2(.0,.010*uAsp*1.6)/uCr.zw).b; c*=1.-.34*s*(1.-uFade*.9)*(1.-t.r)*(1.-uDark); } }\n" +
            " if(uFx>0&&a<.99){ vec4 k=fx(uv-uTilt*vec2(1.,uAsp)*.32,1.); drift=k; c=c*(1.-k.a)+k.rgb; }\n" +
            " float occ=0.; vec4 nb=vec4(0.); if(uClock==1&&t.r>.02){ nb=near8(f); occ=smoothstep(.10,.85,gl(f+vec2(.012,.010)))*(1.-uDark); }\n" +
            " if(uClock==1){ vec4 k=ink(t.r,t,cu,q,uv); if(uMat==3||uMat==4) k.a*=step(.5,uGlow); k.rgb*=mix(1.,.94,uDark)*(1.-(uMat==1?.24:.46)*occ*(1.-a)); if(nb.a>.01&&uMat!=3&&uMat!=4) k.rgb=mix(k.rgb,k.rgb*.45+nb.rgb/nb.a*.75,min(nb.a/8.,1.)*(uMat==1?.30:.38)*(1.-a)); c=mix(c,k.rgb,k.a);\n" +
            "  vec3 inf=mix(uC1.rgb,vec3(1.),.35); c=mix(c,inf*mix(1.,.62,uDark),t.a*.94); }\n" +
            " if(uFx>0&&a<.99){ vec4 k=fx(uv-uTilt*vec2(1.,uAsp)*.06,0.)*.85; c=c*(1.-k.a)+k.rgb; }\n" +
            // The subject comes last, so nothing ever drifts over a face.
            " vec3 s=tone(crisp(f)); if(uDark>.001){ float l=dot(s,vec3(.299,.587,.114)); vec3 d=mix(vec3(l),s,1.08); d=clamp(d,0.,1.); d=mix(d,d*d*(3.-2.*d),.55)*.80;\n" +
            "  float rim=1.-smoothstep(.34,.90,body); d+=uAc.rgb*rim*(.10+.75*l)*.62; d*=mix(.10,1.,smoothstep(1.02,.52,uv.y)); s=mix(s,min(d,1.),uDark); } c=mix(c,s,a);\n" +
            " if(uClock==1&&uGlow<1.5){ vec4 k=ink(t.g,t,cu,f,uv); if((uMat==3||uMat==4)&&uGlow>.5) k.a*=step(.004,t.g); c=mix(c,k.rgb*mix(1.,.94,uDark),k.a); }\n" +
            " c+=(hash(uv*731.+fract(uTime))-.5)/255.;\n" +
            " float al=1.; if(uReveal<1.){ vec2 v=(uv-uOrg)*vec2(1.,1./uAsp); float d=length(v)-near*a*.22; float r=uReveal*2.5-.25; al=smoothstep(r+.02,r-.22,d);\n" +
            "  float ring=smoothstep(.20,.0,abs(d-r+.10)); c+=ring*uAc.rgb*.42*(1.-uReveal); }\n" +
            " gl_FragColor=vec4(c*al,al); }"

        private fun light(c: Int): Float = (((c shr 16) and 255) * .299f + ((c shr 8) and 255) * .587f + (c and 255) * .114f) / 255
        private fun top(c: Int): Int = Math.max((c shr 16) and 255, Math.max((c shr 8) and 255, c and 255))
        private fun mix(a: Int, b: Int, k: Float): Int {
            var r = 0xFF
            for (i in 16 downTo 0 step 8) r = (r shl 8) or Math.round(((a shr i) and 255) + (((b shr i) and 255) - ((a shr i) and 255)) * k)
            return r
        }

        /** The colour a digit takes on the dark scene: black ink would vanish there, so it borrows the backdrop's colour or its partner's. */
        fun lit(c: Int, other: Int, l: Look): Int {
            if (light(c) >= .28f) return c
            var v = c
            if (top(v) < 90) v = if (l.back >= 2 && top(l.b1) >= 90) l.b1 else if (top(other) >= 90) other else 0xFFFFFFFF.toInt()
            val k = Math.max(1f, 242f / top(v))
            v = (0xFF shl 24) or (Math.min(255, (((v shr 16) and 255) * k).toInt()) shl 16) or (Math.min(255, (((v shr 8) and 255) * k).toInt()) shl 8) or Math.min(255, ((v and 255) * k).toInt())
            while (light(v) < .28f) v = mix(v, 0xFFFFFFFF.toInt(), .06f)
            return v
        }

        /** How far the nearest and the farthest part from each other at a full tilt, in screen widths. */
        const val SWING = .066f

        /** Everything that changes from scene to scene, as plain numbers that can be blended. */
        const val DARK = 0
        const val ZOOM = 1
        const val CS = 2
        const val CX = 3
        const val CY = 4
        const val CA = 5
        const val BLUR = 6

        fun scene(l: Look, s: Int): FloatArray {
            // The lock screen belongs to the phone's own clock: there only the picture shows, and ours waits behind the subject, a
            // little lower, so that it rises from there on the way home. Always-on and home share one place, so nothing jumps.
            val small = s == Look.HOME && l.home == 1
            val lock = s == Look.LOCK
            return floatArrayOf(if (s == Look.AOD) 1f else 0f, if (s == Look.AOD) 1.05f else 1.02f, if (small) .72f else if (lock) .95f else 1f,
                l.x, if (small) l.y + .03f else if (lock) l.y + .045f else l.y, if (lock || (s == Look.HOME && l.home == 2)) 0f else 1f, l.blur)
        }

        /** One finished still, made away from any screen. */
        fun still(c: Context, l: Look, scene: Int, w: Int, h: Int, tx: Float, ty: Float, withClock: Boolean): Bitmap? {
            val pk = Pack.load(c, l.pack[scene], w) ?: return null
            val e = Egl()
            var p: Painter? = null
            var t: Tex? = null
            try {
                e.buffer(w, h)
                val painter = Painter(c)
                p = painter
                val tex = painter.upload(l.pack[scene], pk)
                t = tex
                painter.prepare(l, w, h, true)
                GLES20.glViewport(0, 0, w, h)
                GLES20.glDisable(GLES20.GL_BLEND)
                painter.draw(l, tex, Painter.scene(l, scene), tx, ty, 0f, 1f, .5f, .66f, 3f, 0f, w, h, withClock, false)
                return Egl.read(w, h)
            } catch (x: RuntimeException) { android.util.Log.w("Bloom", "still failed", x); return null }
            catch (x: OutOfMemoryError) { android.util.Log.w("Bloom", "still failed", x); return null }
            finally { pk.recycle(); t?.free(); p?.close(); e.close() }
        }
    }
}
