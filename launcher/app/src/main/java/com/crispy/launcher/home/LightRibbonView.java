package com.crispy.launcher.home;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.SurfaceTexture;
import android.graphics.drawable.Drawable;
import android.opengl.EGL14;
import android.opengl.EGLConfig;
import android.opengl.EGLContext;
import android.opengl.EGLDisplay;
import android.opengl.EGLSurface;
import android.opengl.GLES30;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.os.Process;
import android.util.AttributeSet;
import android.util.Log;
import android.view.Choreographer;
import android.view.TextureView;

import com.gathin.tvhome.R;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * Full-screen light ribbon behind the Games row (OpenGL ES 3.0, res/raw/ribbon.frag).
 * The TV's GPU cannot run all of ribbon.frag for every pixel in time, so it is split without changing
 * the result: its light() is smooth and goes into a small floating-point map, its own main() runs at
 * full size only in the band that holds the icons, and the rest is that map plus the dither.
 * Everything GL runs on its own thread. Draws at full rate while sliding, at 30 fps while idle,
 * and not at all while hidden, paused or without a surface.
 */
public final class LightRibbonView extends TextureView implements TextureView.SurfaceTextureListener {

    public interface FailureListener {
        /** Called once on the main thread when OpenGL ES 3.0 cannot be used. */
        void onRibbonFailed();
    }

    private static final String TAG = "CrispyRibbon";
    /** "adb shell setprop log.tag.CrispyRibbonOff DEBUG" forces the old cards, to test the fallback. */
    private static final String TAG_FORCE_OFF = "CrispyRibbonOff";

    private static final int ATLAS_SIZE = 1536;
    private static final int CELL = 384;
    private static final int ICON_INSET = 32;
    private static final long IDLE_FRAME_NANOS = 30_000_000L;
    private static final int LIGHT_MAP_WIDTH = 480;
    private static final int LIGHT_MAP_HEIGHT = 270;
    private static final int EGL_OPENGL_ES3_BIT = 0x40;
    private static final String VERTEX_SHADER = "#version 300 es\n"
            + "void main(){gl_Position=vec4(vec2[3](vec2(-1,-1),vec2(3,-1),vec2(-1,3))[gl_VertexID],0,1);}";

    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final HandlerThread glThread = new HandlerThread("LightRibbon", Process.THREAD_PRIORITY_DISPLAY);
    private final Handler glHandler;
    private final Renderer renderer = new Renderer();
    private FailureListener failureListener;
    private boolean failed;
    private List<String> tileIds = new ArrayList<>();

    public LightRibbonView(Context context) {
        this(context, null);
    }

    public LightRibbonView(Context context, AttributeSet attrs) {
        super(context, attrs);
        setOpaque(true);
        setSurfaceTextureListener(this);
        glThread.start();
        glHandler = new Handler(glThread.getLooper());
        glHandler.post(renderer::start);
    }

    public void setFailureListener(FailureListener listener) {
        failureListener = listener;
    }

    public boolean hasFailed() {
        return failed;
    }

    /** Set the row's tiles. The icons are only redrawn when the tiles really changed. */
    public void setTiles(List<HomeItem> items) {
        int count = Math.min(items.size(), RibbonMath.MAX_TILES);
        List<String> ids = new ArrayList<>(count);
        for (int i = 0; i < count; i++) ids.add(items.get(i).id);
        if (failed || ids.equals(tileIds)) return;
        tileIds = ids;

        Drawable[] icons = new Drawable[count];
        int[] colors = new int[count];
        for (int i = 0; i < count; i++) {
            HomeItem item = items.get(i);
            boolean console = item.kind == HomeItem.Kind.CONSOLE;
            colors[i] = console ? item.consoleGlowColor : RibbonMath.SCAN_TILE_COLOR;
            Drawable icon = console ? item.icon : getContext().getDrawable(R.drawable.ic_ribbon_scan);
            if (icon == null) continue;
            // A private copy: the render thread draws it while the carousel may be using the original.
            Drawable.ConstantState state = icon.getConstantState();
            icons[i] = (state != null ? state.newDrawable(getResources()) : icon).mutate();
            icons[i].setAlpha(255);
        }
        float[] linear = RibbonMath.linearColors(colors);
        glHandler.post(() -> renderer.setTiles(icons, linear));
    }

    public void setSlotOffsets(float[] offsetsPercent) {
        renderer.slotX = offsetsPercent;
        glHandler.post(renderer::schedule);
    }

    public void setSlide(CarouselSlide slide) {
        renderer.slide = slide;
    }

    public void setPaused(boolean paused) {
        glHandler.post(() -> renderer.setPaused(paused));
    }

    /** Free the GL context and thread. The view cannot be used afterwards. */
    public void release() {
        glHandler.post(renderer::stop);
        glThread.quitSafely();
    }

    @Override
    public void onVisibilityAggregated(boolean isVisible) {
        super.onVisibilityAggregated(isVisible);
        glHandler.post(() -> renderer.setVisible(isVisible));
    }

    @Override
    public void onSurfaceTextureAvailable(SurfaceTexture texture, int width, int height) {
        glHandler.post(() -> renderer.attach(texture, width, height));
    }

    @Override
    public void onSurfaceTextureSizeChanged(SurfaceTexture texture, int width, int height) {
        glHandler.post(() -> renderer.resize(width, height));
    }

    @Override
    public boolean onSurfaceTextureDestroyed(SurfaceTexture texture) {
        CountDownLatch released = new CountDownLatch(1);
        boolean posted = glHandler.post(() -> {
            renderer.detach();
            released.countDown();
        });
        if (posted) {
            try {
                released.await(500, TimeUnit.MILLISECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
        return true;
    }

    @Override
    public void onSurfaceTextureUpdated(SurfaceTexture texture) {}

    private void reportFailure(Throwable cause) {
        Log.w(TAG, "OpenGL ES 3.0 is unavailable, using the glass cards", cause);
        mainHandler.post(() -> {
            if (failed) return;
            failed = true;
            if (failureListener != null) failureListener.onRibbonFailed();
        });
    }

    /** Methods run on the GL thread; the two volatile fields are written by the main thread. */
    private final class Renderer implements Choreographer.FrameCallback {
        volatile CarouselSlide slide = CarouselSlide.at(0);
        volatile float[] slotX;

        private final float[] slotK = RibbonMath.slotScales();
        private final FrameStats stats = new FrameStats();
        private Drawable[] icons;
        private float[] colors;
        private SurfaceTexture texture;
        private int width;
        private int height;
        private boolean ready;
        private boolean dead;
        private boolean visible;
        private boolean paused;
        private boolean scheduled;

        private EGLDisplay display = EGL14.EGL_NO_DISPLAY;
        private EGLContext context = EGL14.EGL_NO_CONTEXT;
        private EGLConfig config;
        private EGLSurface pbuffer = EGL14.EGL_NO_SURFACE;
        private EGLSurface window = EGL14.EGL_NO_SURFACE;
        private Pass lightPass;
        private Pass tonePass;
        private Pass iconPass;
        private Pass plainPass;
        private int lightTarget;
        private int tonedTarget;
        private int atlas;

        private CarouselSlide shownSlide;
        private long lastFrameNanos;
        private float light;
        private float clock;
        private float sway;

        void start() {
            try {
                if (Log.isLoggable(TAG_FORCE_OFF, Log.DEBUG)) throw new IllegalStateException("Forced off");
                createContext();
                createPasses();
                if (icons != null) uploadAtlas();
                if (texture != null) createWindow();
                ready = true;
                schedule();
            } catch (RuntimeException | IOException e) {
                fail(e);
            }
        }

        void stop() {
            ready = false;
            dead = true;
            destroyContext();
        }

        private void fail(Throwable cause) {
            if (dead) return;
            stop();
            reportFailure(cause);
        }

        void setTiles(Drawable[] newIcons, float[] newColors) {
            if (dead) return;
            icons = newIcons;
            colors = newColors;
            shownSlide = null;
            if (!ready) return;
            try {
                uploadAtlas();
                schedule();
            } catch (RuntimeException e) {
                fail(e);
            }
        }

        void setVisible(boolean value) {
            visible = value;
            schedule();
        }

        void setPaused(boolean value) {
            paused = value;
            schedule();
        }

        void attach(SurfaceTexture newTexture, int w, int h) {
            if (dead) return;
            texture = newTexture;
            resize(w, h);
            if (!ready) return;
            try {
                createWindow();
                schedule();
            } catch (RuntimeException e) {
                fail(e);
            }
        }

        void resize(int w, int h) {
            width = w;
            height = h;
        }

        void detach() {
            texture = null;
            destroyWindow();
        }

        private boolean canDraw() {
            return ready && visible && !paused && window != EGL14.EGL_NO_SURFACE
                    && colors != null && slotX != null;
        }

        void schedule() {
            if (scheduled || !canDraw()) return;
            scheduled = true;
            Choreographer.getInstance().postFrameCallback(this);
        }

        @Override
        public void doFrame(long frameNanos) {
            scheduled = false;
            if (!canDraw()) {
                lastFrameNanos = 0L;
                return;
            }
            CarouselSlide now = slide;
            boolean moving = now != shownSlide || now.isMovingAt(frameNanos)
                    || light != now.positionAt(frameNanos);
            if (moving || frameNanos - lastFrameNanos >= IDLE_FRAME_NANOS) {
                try {
                    draw(now, frameNanos);
                } catch (RuntimeException e) {
                    recover(e);
                }
                stats.onFrame(frameNanos, moving);
            }
            schedule();
        }

        private void draw(CarouselSlide now, long frameNanos) {
            float dt = lastFrameNanos == 0L ? 0f
                    : Math.min(0.05f, Math.max(0f, (frameNanos - lastFrameNanos) / 1e9f));
            lastFrameNanos = frameNanos;
            clock = RibbonMath.advanceClock(clock, dt);
            sway = RibbonMath.advanceClock(sway, dt * RibbonMath.SWAY_PER_SECOND);

            int count = icons.length;
            float pos = now.positionAt(frameNanos);
            boolean jumped = shownSlide == null || (now != shownSlide && now.startOffset == 0f);
            light = jumped ? pos : RibbonMath.followLight(light, pos, count, dt);
            shownSlide = now;

            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, lightTarget);
            drawPass(lightPass, LIGHT_MAP_WIDTH, LIGHT_MAP_HEIGHT, count, pos);
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, tonedTarget);
            drawPass(tonePass, LIGHT_MAP_WIDTH, LIGHT_MAP_HEIGHT, count, pos);

            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0);
            int top = RibbonMath.iconBandTop(width, height);
            int bottom = RibbonMath.iconBandBottom(width, height);
            GLES30.glEnable(GLES30.GL_SCISSOR_TEST);
            // Scissor boxes count from the bottom of the screen.
            GLES30.glScissor(0, height - top, width, top);
            drawPass(plainPass, width, height, count, pos);
            GLES30.glScissor(0, 0, width, height - bottom);
            drawPass(plainPass, width, height, count, pos);
            GLES30.glScissor(0, height - bottom, width, bottom - top);
            drawPass(iconPass, width, height, count, pos);
            GLES30.glDisable(GLES30.GL_SCISSOR_TEST);
            check(EGL14.eglSwapBuffers(display, window), "eglSwapBuffers");
        }

        private void drawPass(Pass pass, int w, int h, int count, float pos) {
            GLES30.glUseProgram(pass.program);
            GLES30.glViewport(0, 0, w, h);
            GLES30.glUniform2f(pass.at("uRes"), w, h);
            GLES30.glUniform1f(pass.at("uCount"), count);
            GLES30.glUniform1f(pass.at("uWrap"), RibbonMath.wraps(count) ? 1f : 0f);
            GLES30.glUniform1f(pass.at("uPos"), pos);
            GLES30.glUniform1f(pass.at("uLight"), light);
            GLES30.glUniform1f(pass.at("uTime"), clock);
            GLES30.glUniform1f(pass.at("uSway"), sway);
            GLES30.glUniform1f(pass.at("uRowY"), RibbonMath.ROW_Y);
            GLES30.glUniform1fv(pass.at("uX"), RibbonMath.SLOTS, slotX, 0);
            GLES30.glUniform1fv(pass.at("uK"), RibbonMath.SLOTS, slotK, 0);
            GLES30.glUniform3fv(pass.at("uColor"), RibbonMath.MAX_TILES, colors, 0);
            GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, 3);
        }

        /** A swap can fail when the TV drops the GL context. Rebuild it once, then give up. */
        private void recover(RuntimeException cause) {
            Log.w(TAG, "Restarting the ribbon", cause);
            ready = false;
            destroyContext();
            start();
            if (!ready) return;
            try {
                draw(slide, lastFrameNanos);
            } catch (RuntimeException e) {
                fail(e);
            }
        }

        private void createContext() {
            display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY);
            int[] version = new int[2];
            check(display != EGL14.EGL_NO_DISPLAY && EGL14.eglInitialize(display, version, 0, version, 1),
                    "eglInitialize");
            int[] wanted = {
                    EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8, EGL14.EGL_ALPHA_SIZE, 8,
                    EGL14.EGL_RENDERABLE_TYPE, EGL_OPENGL_ES3_BIT,
                    EGL14.EGL_SURFACE_TYPE, EGL14.EGL_WINDOW_BIT | EGL14.EGL_PBUFFER_BIT,
                    EGL14.EGL_NONE
            };
            EGLConfig[] configs = new EGLConfig[1];
            int[] found = new int[1];
            check(EGL14.eglChooseConfig(display, wanted, 0, configs, 0, 1, found, 0) && found[0] > 0,
                    "eglChooseConfig");
            config = configs[0];
            context = EGL14.eglCreateContext(display, config, EGL14.EGL_NO_CONTEXT,
                    new int[]{EGL14.EGL_CONTEXT_CLIENT_VERSION, 3, EGL14.EGL_NONE}, 0);
            check(!EGL14.EGL_NO_CONTEXT.equals(context), "eglCreateContext");
            // A 1x1 stand-in surface, so the shader and icons are ready before the row is first shown.
            pbuffer = EGL14.eglCreatePbufferSurface(display, config,
                    new int[]{EGL14.EGL_WIDTH, 1, EGL14.EGL_HEIGHT, 1, EGL14.EGL_NONE}, 0);
            check(EGL14.eglMakeCurrent(display, pbuffer, pbuffer, context), "eglMakeCurrent");
        }

        private void createWindow() {
            destroyWindow();
            EGLSurface created = EGL14.eglCreateWindowSurface(display, config, texture,
                    new int[]{EGL14.EGL_NONE}, 0);
            check(created != null && !EGL14.EGL_NO_SURFACE.equals(created), "eglCreateWindowSurface");
            window = created;
            check(EGL14.eglMakeCurrent(display, window, window, context), "eglMakeCurrent");
        }

        private void destroyWindow() {
            if (window == EGL14.EGL_NO_SURFACE) return;
            EGL14.eglMakeCurrent(display, pbuffer, pbuffer, context);
            EGL14.eglDestroySurface(display, window);
            window = EGL14.EGL_NO_SURFACE;
        }

        private void destroyContext() {
            if (display == EGL14.EGL_NO_DISPLAY) return;
            EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT);
            if (window != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(display, window);
            if (pbuffer != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(display, pbuffer);
            if (context != EGL14.EGL_NO_CONTEXT) EGL14.eglDestroyContext(display, context);
            // The display is shared with Android's own renderer, so it is left initialized.
            EGL14.eglReleaseThread();
            window = EGL14.EGL_NO_SURFACE;
            pbuffer = EGL14.EGL_NO_SURFACE;
            context = EGL14.EGL_NO_CONTEXT;
            display = EGL14.EGL_NO_DISPLAY;
            atlas = 0;
        }

        private void createPasses() throws IOException {
            String source = readShader();
            lightPass = new Pass(link(RibbonShaders.lightPass(source)));
            tonePass = new Pass(link(RibbonShaders.tonePass(source)));
            iconPass = new Pass(link(RibbonShaders.iconPass(source)));
            plainPass = new Pass(link(RibbonShaders.plainPass(source)));
            useTexture(tonePass, "uLightMap", 1);
            useTexture(iconPass, "uAtlas", 0);
            useTexture(iconPass, "uLightMap", 1);
            useTexture(plainPass, "uToned", 2);
            lightTarget = createMap(GLES30.GL_TEXTURE1);
            tonedTarget = createMap(GLES30.GL_TEXTURE2);
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0);
        }

        private void useTexture(Pass pass, String name, int unit) {
            GLES30.glUseProgram(pass.program);
            GLES30.glUniform1i(pass.at(name), unit);
        }

        /** A small floating-point picture to draw into, left bound to the given texture unit. */
        private int createMap(int textureUnit) {
            int[] id = new int[1];
            GLES30.glGenTextures(1, id, 0);
            int map = id[0];
            GLES30.glActiveTexture(textureUnit);
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, map);
            GLES30.glTexStorage2D(GLES30.GL_TEXTURE_2D, 1, GLES30.GL_RGBA16F, LIGHT_MAP_WIDTH, LIGHT_MAP_HEIGHT);
            setSampling(GLES30.GL_LINEAR);
            GLES30.glGenFramebuffers(1, id, 0);
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, id[0]);
            GLES30.glFramebufferTexture2D(GLES30.GL_FRAMEBUFFER, GLES30.GL_COLOR_ATTACHMENT0,
                    GLES30.GL_TEXTURE_2D, map, 0);
            check(GLES30.glCheckFramebufferStatus(GLES30.GL_FRAMEBUFFER) == GLES30.GL_FRAMEBUFFER_COMPLETE,
                    "Light map");
            return id[0];
        }

        private void setSampling(int minFilter) {
            int target = GLES30.GL_TEXTURE_2D;
            GLES30.glTexParameteri(target, GLES30.GL_TEXTURE_MIN_FILTER, minFilter);
            GLES30.glTexParameteri(target, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR);
            GLES30.glTexParameteri(target, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE);
            GLES30.glTexParameteri(target, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE);
        }

        private int link(String fragmentSource) {
            int program = GLES30.glCreateProgram();
            GLES30.glAttachShader(program, compile(GLES30.GL_VERTEX_SHADER, VERTEX_SHADER));
            GLES30.glAttachShader(program, compile(GLES30.GL_FRAGMENT_SHADER, fragmentSource));
            GLES30.glLinkProgram(program);
            int[] ok = new int[1];
            GLES30.glGetProgramiv(program, GLES30.GL_LINK_STATUS, ok, 0);
            check(ok[0] == GLES30.GL_TRUE, "Link: " + GLES30.glGetProgramInfoLog(program));
            return program;
        }

        private int compile(int type, String source) {
            int shader = GLES30.glCreateShader(type);
            GLES30.glShaderSource(shader, source);
            GLES30.glCompileShader(shader);
            int[] ok = new int[1];
            GLES30.glGetShaderiv(shader, GLES30.GL_COMPILE_STATUS, ok, 0);
            check(ok[0] == GLES30.GL_TRUE, "Compile: " + GLES30.glGetShaderInfoLog(shader));
            return shader;
        }

        private String readShader() throws IOException {
            try (InputStream in = getResources().openRawResource(R.raw.ribbon)) {
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                byte[] buffer = new byte[4096];
                for (int n; (n = in.read(buffer)) > 0; ) out.write(buffer, 0, n);
                return new String(out.toByteArray(), StandardCharsets.UTF_8);
            }
        }

        /** Draw every icon into one 4x4 sheet. The shader only needs the shape, so one channel is enough. */
        private void uploadAtlas() {
            Bitmap sheet = Bitmap.createBitmap(ATLAS_SIZE, ATLAS_SIZE, Bitmap.Config.ALPHA_8);
            Canvas canvas = new Canvas(sheet);
            for (int i = 0; i < icons.length; i++) {
                if (icons[i] == null) continue;
                int left = (i % 4) * CELL + ICON_INSET;
                int top = (i / 4) * CELL + ICON_INSET;
                int size = CELL - 2 * ICON_INSET;
                icons[i].setBounds(left, top, left + size, top + size);
                icons[i].draw(canvas);
            }
            ByteBuffer pixels = ByteBuffer.allocateDirect(sheet.getByteCount());
            sheet.copyPixelsToBuffer(pixels);
            pixels.position(0);
            int rowBytes = sheet.getRowBytes();
            sheet.recycle();

            if (atlas == 0) {
                int[] id = new int[1];
                GLES30.glGenTextures(1, id, 0);
                atlas = id[0];
            }
            int target = GLES30.GL_TEXTURE_2D;
            GLES30.glActiveTexture(GLES30.GL_TEXTURE0);
            GLES30.glBindTexture(target, atlas);
            GLES30.glPixelStorei(GLES30.GL_UNPACK_ALIGNMENT, 1);
            GLES30.glPixelStorei(GLES30.GL_UNPACK_ROW_LENGTH, rowBytes);
            GLES30.glTexImage2D(target, 0, GLES30.GL_R8, ATLAS_SIZE, ATLAS_SIZE, 0,
                    GLES30.GL_RED, GLES30.GL_UNSIGNED_BYTE, pixels);
            GLES30.glGenerateMipmap(target);
            setSampling(GLES30.GL_LINEAR_MIPMAP_LINEAR);
            int error = GLES30.glGetError();
            check(error == GLES30.GL_NO_ERROR, "Atlas 0x" + Integer.toHexString(error));
        }

        private void check(boolean ok, String step) {
            if (!ok) {
                throw new IllegalStateException(step + " failed, EGL 0x" + Integer.toHexString(EGL14.eglGetError()));
            }
        }
    }

    /** A linked program and its uniform locations. */
    private static final class Pass {
        final int program;
        private final Map<String, Integer> locations = new HashMap<>();

        Pass(int program) {
            this.program = program;
        }

        int at(String name) {
            Integer known = locations.get(name);
            if (known == null) {
                known = GLES30.glGetUniformLocation(program, name);
                locations.put(name, known);
            }
            return known;
        }
    }

    /**
     * Frame times of each stretch of movement, logged only after
     * "adb shell setprop log.tag.CrispyRibbon DEBUG".
     */
    private static final class FrameStats {
        private long startNanos;
        private long previousNanos;
        private long worstNanos;
        private int frames;
        private int late;

        void onFrame(long frameNanos, boolean moving) {
            if (!Log.isLoggable(TAG, Log.DEBUG)) return;
            if (moving && previousNanos != 0L) {
                long took = frameNanos - previousNanos;
                worstNanos = Math.max(worstNanos, took);
                if (took > 25_000_000L) late++;
                frames++;
            } else if (moving) {
                startNanos = frameNanos;
            } else if (frames > 0) {
                Log.d(TAG, String.format(Locale.US, "slide: %d frames, average %.2f ms, worst %.2f ms, %d late",
                        frames, (previousNanos - startNanos) / 1e6 / frames, worstNanos / 1e6, late));
                frames = 0;
                late = 0;
                worstNanos = 0L;
            }
            previousNanos = moving ? frameNanos : 0L;
        }
    }
}
