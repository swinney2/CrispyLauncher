package com.crispy.launcher.home;

import org.junit.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class RibbonShadersTest {

    @Test
    public void everyPassIsBuiltFromTheTunedShaderWithoutChangingIt() throws IOException {
        Path file = Paths.get("src/main/res/raw/ribbon.frag");
        if (!Files.exists(file)) file = Paths.get("app").resolve(file);
        String source = new String(Files.readAllBytes(file), StandardCharsets.UTF_8);
        String head = source.substring(0, source.indexOf("void main(){"));
        String tone = source.substring(source.indexOf(" vec3 z=vec3("), source.indexOf("z=pow("));
        String dither = source.substring(source.indexOf(" float t=floor("));

        String light = RibbonShaders.lightPass(source);
        assertTrue(light.startsWith(head) && light.contains("o=vec4(light(u),1)"));
        String toned = RibbonShaders.tonePass(source);
        assertTrue(toned.startsWith(head) && toned.contains(tone));
        assertTrue(toned.contains("z=pow(clamp(z,0.,1.)"));
        String plain = RibbonShaders.plainPass(source);
        assertTrue(plain.startsWith(head) && plain.endsWith(dither));

        // Undoing the two edits of the icon pass gives back the file exactly.
        assertEquals(source, RibbonShaders.iconPass(source)
                .replace("uniform highp sampler2D uLightMap;\n", "")
                .replace("vec3 c=texture(uLightMap,gl_FragCoord.xy/uRes).rgb;", "vec3 c=light(u);"));
    }

    @Test
    public void iconBandHoldsTheWholeIconBoxOfEverySlot() {
        int w = 1920;
        int h = 1080;
        int top = RibbonMath.iconBandTop(w, h);
        int bottom = RibbonMath.iconBandBottom(w, h);
        for (float k : RibbonMath.slotScales()) {
            float center = h * RibbonMath.ROW_Y - 0.816f * k * w / 100f;
            float half = 10.668f * 1.2f * 0.5f * k * w / 100f;
            assertTrue(center - half > top);
            assertTrue(center + half < bottom);
        }
        assertTrue("the band must stay a small part of the screen", bottom - top < h * 0.26f);
        assertEquals(0, RibbonMath.iconBandTop(1920, 100));
        assertEquals(100, RibbonMath.iconBandBottom(1920, 100));
    }
}
