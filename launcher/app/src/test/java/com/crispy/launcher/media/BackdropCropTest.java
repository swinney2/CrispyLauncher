package com.crispy.launcher.media;

import org.junit.Test;
import static org.junit.Assert.assertEquals;

public class BackdropCropTest {
    @Test public void centersWithoutStretching() {
        check(400, 300, 0, 37, 400, 225);
        check(320, 640, 0, 230, 320, 180);
        check(320, 320, 0, 70, 320, 180);
        check(960, 360, 160, 0, 640, 360);
        check(1920, 1080, 0, 0, 1920, 1080);
        check(1, 1, 0, 0, 1, 1);
    }

    private void check(int w, int h, int x, int y, int cw, int ch) {
        BackdropCrop crop = new BackdropCrop(w, h);
        assertEquals(x, crop.left);
        assertEquals(y, crop.top);
        assertEquals(cw, crop.width);
        assertEquals(ch, crop.height);
    }
}
