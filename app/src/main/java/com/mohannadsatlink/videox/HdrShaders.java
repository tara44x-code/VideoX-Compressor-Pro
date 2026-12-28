package com.mohannadsatlink.videox;

/** تحويل ألوان HDR (HLG وPQ بمجال BT.2020) إلى SDR بمجال BT.709 على كرت الشاشة. */
final class HdrShaders {
    private HdrShaders() {}

    static final String VERTEX = "#version 300 es\n" +
            "in vec4 aPosition;in vec4 aTexCoord;uniform mat4 uMatrix;out vec2 vTex;" +
            "void main(){gl_Position=aPosition;vTex=(uMatrix*aTexCoord).xy;}";

    /** yuv=true يقرأ قيم الفيديو الخام 10-bit مباشرة، وهو الأدق. بدونه يحوّلها تعريف كرت الشاشة. */
    static String fragment(int mode, boolean yuv) {
        String read = yuv
                ? "vec3 source(){vec3 s=texture(sTexture,vTex).xyz;float y=(s.x-0.062561)*1.167808;float u=(s.y-0.500489)*1.141741;float v=(s.z-0.500489)*1.141741;" +
                  "return clamp(vec3(y+1.4746*v,y-0.164553*u-0.571353*v,y+1.8814*u),0.0,1.0);}"
                : "vec3 source(){return clamp(texture(sTexture,vTex).rgb,0.0,1.0);}";
        // الناتج هنا بوحدة nits
        String hlg = "float inv(float x){return x<=0.5?x*x/3.0:(exp((x-0.55991073)/0.17883277)+0.28466892)/12.0;}" +
                "vec3 nits(vec3 c){vec3 l=vec3(inv(c.r),inv(c.g),inv(c.b));float y=max(dot(l,vec3(0.2627,0.6780,0.0593)),0.000001);return 1000.0*pow(y,0.2)*l;}";
        String pq = "vec3 nits(vec3 c){vec3 p=pow(c,vec3(1.0/78.84375));return 10000.0*pow(max(p-0.8359375,0.0)/(18.8515625-18.6875*p),vec3(1.0/0.1593017578125));}";
        String map = "vec3 toSdr(vec3 c){c/=203.0;float m=max(max(c.r,c.g),max(c.b,0.000001));float t=m<=0.6?m:0.6+0.4*(1.0-exp(-(m-0.6)/0.4));c*=t/m;" +
                "c=vec3(1.6605*c.r-0.5876*c.g-0.0728*c.b,-0.1246*c.r+1.1329*c.g-0.0083*c.b,-0.0182*c.r-0.1006*c.g+1.1187*c.b);" +
                "return pow(clamp(c,0.0,1.0),vec3(1.0/2.2));}";
        boolean keep = mode == CodecSurface.KEEP_HDR;
        return "#version 300 es\n" +
                (yuv ? "#extension GL_EXT_YUV_target : require\n" : "#extension GL_OES_EGL_image_external_essl3 : require\n") +
                "precision highp float;in vec2 vTex;out vec4 color;uniform " + (yuv ? "__samplerExternal2DY2YEXT" : "samplerExternalOES") + " sTexture;" +
                read + (keep ? "" : (mode == CodecSurface.PQ_TO_SDR ? pq : hlg) + map) +
                "void main(){color=vec4(" + (keep ? "source()" : "toSdr(nits(source()))") + ",1.0);}";
    }
}
