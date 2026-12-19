package com.crispy.launcher.home;

/** Builds the render passes out of res/raw/ribbon.frag. The file itself is never edited. */
final class RibbonShaders {

    private static final String MAIN = "void main(){";
    private static final String LIGHT_CALL = "vec3 c=light(u);";
    private static final String READ_LIGHT = "vec3 c=texture(uLightMap,gl_FragCoord.xy/uRes).rgb;";
    private static final String LIGHT_MAP = "uniform highp sampler2D uLightMap;\n";
    /** The end of main(): tone and gamma, then the dither. */
    private static final String FINISH = " vec3 z=vec3(";
    private static final String OUTPUT_GAMMA = "z=pow(";
    private static final String DITHER = " float t=floor(";

    private RibbonShaders() {}

    /** Only light(), for the small light map. */
    static String lightPass(String source) {
        return head(source) + MAIN + "vec2 u=gl_FragCoord.xy/uRes;u.y=1.-u.y;o=vec4(light(u),1);}";
    }

    /** Light map to finished color without dither, still at the small size. */
    static String tonePass(String source) {
        return head(source) + LIGHT_MAP + MAIN + READ_LIGHT + "\n"
                + source.substring(indexOf(source, FINISH), indexOf(source, OUTPUT_GAMMA))
                + "z=pow(clamp(z,0.,1.),vec3(1./2.2));o=vec4(z,1);}";
    }

    /** Pixels without icons: the finished color plus the shader's own dither. */
    static String plainPass(String source) {
        return head(source) + "uniform highp sampler2D uToned;\n" + MAIN
                + "vec3 z=texture(uToned,gl_FragCoord.xy/uRes).rgb;\n" + source.substring(indexOf(source, DITHER));
    }

    /** The whole shader, reading the light map where it would have called light(). */
    static String iconPass(String source) {
        int main = indexOf(source, MAIN);
        int call = indexOf(source, LIGHT_CALL);
        return source.substring(0, main) + LIGHT_MAP + source.substring(main, call) + READ_LIGHT
                + source.substring(call + LIGHT_CALL.length());
    }

    private static String head(String source) {
        return source.substring(0, indexOf(source, MAIN));
    }

    private static int indexOf(String source, String part) {
        int at = source.indexOf(part);
        if (at < 0 || source.indexOf(part, at + 1) >= 0) {
            throw new IllegalStateException("ribbon.frag changed: expected one \"" + part + "\"");
        }
        return at;
    }
}
