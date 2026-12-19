package com.crispy.launcher.media;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.os.Process;
import android.util.Log;
import android.util.LruCache;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Dependency-free async artwork loader & cache:
 * - 24 MiB ARGB_8888 in-memory LruCache (smooth gradients, zero 565 banding)
 * - Separate 6 MiB picker thumbnail cache + 2-thread probe executor (never evicts carousel art)
 * - Bounded 48 MiB disk cache in cacheDir/art_v2/ (downsampled card-sized JPEG)
 * - Disk-streamed community image downloads (never buffers 8 MiB responses in heap)
 * - Multi-candidate fallback loading with slot-aware ratio filtering and pin brightness bypass
 * - Persistent negative-miss cache ONLY when all candidates confirm HTTP 404/410
 * - Coalesces concurrent waiters for the same key
 */
public final class ImageArtCache {

    public interface Callback {
        void onLoaded(String key, Bitmap bitmap);
    }

    public interface PickerProbeCallback {
        void onResult(String uri, Bitmap thumbnailOrNull, int width, int height, boolean valid);
    }

    public interface PickerResolvedProbeCallback {
        void onResult(String resolvedUri, Bitmap thumbnailOrNull, int width, int height, boolean valid);
    }

    private static final String TAG = "Crispy.ArtCache";
    private static final int MAX_DIM_PX = 768;
    private static final int MAX_COMMUNITY_WIDTH_PX = 1280;
    private static final int MAX_PIN_WIDTH_PX = 1920;
    private static final int MAX_PICKER_THUMB_WIDTH_PX = 480;
    private static final long MAX_DOWNLOAD_BYTES = 8L * 1024L * 1024L;
    private static final long MAX_DISK_BYTES = 48L * 1024L * 1024L;
    private static final String PREFS_MISSES = "crispy_art_misses_v2";
    private static final long MISS_TTL_MS = 7L * 24 * 60 * 60 * 1000;

    private static final ExecutorService FOREGROUND_EXEC = Executors.newFixedThreadPool(3, r -> {
        Thread t = new Thread(() -> {
            Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND);
            r.run();
        }, "CrispyArtFg");
        return t;
    });

    private static final ExecutorService PRELOAD_EXEC = Executors.newFixedThreadPool(2, r -> {
        Thread t = new Thread(() -> {
            Process.setThreadPriority(Process.THREAD_PRIORITY_LOWEST);
            r.run();
        }, "CrispyArtPreload");
        return t;
    });

    private static final ExecutorService PICKER_EXEC = Executors.newFixedThreadPool(2, r -> {
        Thread t = new Thread(() -> {
            Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND);
            r.run();
        }, "CrispyArtPicker");
        return t;
    });

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final Map<String, List<Callback>> PENDING = new HashMap<>();

    private static final LruCache<String, Bitmap> CACHE = new LruCache<String, Bitmap>(24 * 1024) {
        @Override
        protected int sizeOf(String key, Bitmap value) {
            return Math.max(1, value.getByteCount() / 1024);
        }
    };

    private static final LruCache<String, Bitmap> PICKER_THUMB_CACHE = new LruCache<String, Bitmap>(6 * 1024) {
        @Override
        protected int sizeOf(String key, Bitmap value) {
            return Math.max(1, value.getByteCount() / 1024);
        }
    };

    private ImageArtCache() {}

    public static Bitmap getCached(String key) {
        if (key == null || key.isEmpty()) return null;
        Bitmap bmp = CACHE.get(key);
        return (bmp != null && !bmp.isRecycled()) ? bmp : null;
    }

    public static boolean isDiskCached(Context context, String key) {
        if (context == null || key == null || key.isEmpty()) return false;
        File f = diskFileFor(context.getApplicationContext(), key);
        return f != null && f.isFile() && f.length() > 0L;
    }

    public static void load(Context context, String uriString, Callback callback) {
        if (uriString == null || uriString.isEmpty()) return;
        loadCandidates(context, uriString, Collections.singletonList(uriString), false, callback);
    }

    public static void loadCandidates(
            Context context,
            String cacheKey,
            List<String> candidateUris,
            boolean lowPriority,
            Callback callback
    ) {
        if (context == null || cacheKey == null || cacheKey.isEmpty()
                || candidateUris == null || candidateUris.isEmpty()) {
            return;
        }
        Bitmap cached = getCached(cacheKey);
        if (cached != null) {
            if (callback != null) callback.onLoaded(cacheKey, cached);
            return;
        }
        Context appCtx = context.getApplicationContext();
        if (isConfirmedMiss(appCtx, cacheKey)) {
            return;
        }

        boolean shouldStart;
        synchronized (PENDING) {
            List<Callback> waiters = PENDING.get(cacheKey);
            if (waiters != null) {
                if (callback != null) waiters.add(callback);
                shouldStart = false;
            } else {
                List<Callback> list = new ArrayList<>();
                if (callback != null) list.add(callback);
                PENDING.put(cacheKey, list);
                shouldStart = true;
            }
        }
        if (!shouldStart) return;

        final boolean isPinCard = cacheKey.startsWith(GameArtFetcher.PIN_CARD_PREFIX);
        final boolean isPinBackdrop = cacheKey.startsWith(GameArtFetcher.PIN_BACKDROP_PREFIX);
        final boolean isAutoGame = cacheKey.startsWith(GameArtFetcher.GAME_KEY);
        final ArtworkSlot pinSlot = isPinCard ? ArtworkSlot.CARD
                : (isPinBackdrop ? ArtworkSlot.BACKDROP : null);

        ExecutorService exec = lowPriority ? PRELOAD_EXEC : FOREGROUND_EXEC;
        exec.execute(() -> {
            Bitmap decoded = null;
            boolean sawTransientError = false;
            int confirmed404Count = 0;

            try {
                File diskFile = diskFileFor(appCtx, cacheKey);
                if (diskFile != null && diskFile.isFile() && diskFile.length() > 0L) {
                    decoded = decodeDiskFile(diskFile);
                    if (decoded != null) {
                        if (pinSlot != null && !ArtworkCrop.matchesAspect(
                                decoded.getWidth(), decoded.getHeight(), pinSlot.targetAspect)) {
                            decoded = ArtworkCrop.cropBitmap(decoded, pinSlot.targetAspect);
                        }
                        diskFile.setLastModified(System.currentTimeMillis());
                    }
                }
                if (decoded == null) {
                    for (int i = 0; i < candidateUris.size(); i++) {
                        String uri = candidateUris.get(i);
                        if (uri == null || uri.isEmpty()) continue;
                        boolean isExplicitPin = (pinSlot != null && i == 0);
                        boolean validateAutoArt = !isExplicitPin
                                && (isAutoGame || pinSlot != null)
                                && !uri.contains("/Named_Snaps/")
                                && !uri.contains("/Named_Titles/");
                        try {
                            decoded = fetchAndDecode(appCtx, uri, isExplicitPin, pinSlot, validateAutoArt);
                            if (decoded != null && validateAutoArt) {
                                boolean ratioOk = GameArtFetcher.fitsLandscape(decoded.getWidth(), decoded.getHeight());
                                boolean brightnessOk = !uri.startsWith("https://") || !brightPoster(decoded);
                                if (!ratioOk || !brightnessOk) {
                                    decoded.recycle();
                                    decoded = null;
                                }
                            }
                            if (decoded != null && isExplicitPin) {
                                decoded = ArtworkCrop.cropBitmap(decoded, pinSlot.targetAspect);
                            }
                            if (decoded != null) {
                                if (diskFile != null) writeDiskCache(diskFile, decoded);
                                break;
                            }
                        } catch (ConfirmedMissException miss) {
                            confirmed404Count++;
                        } catch (Exception e) {
                            sawTransientError = true;
                            Log.w(TAG, "Transient art error for " + uri + ": " + e.getMessage());
                        }
                    }
                    // Only record temporary miss if every candidate returned 404/410 and zero transient errors occurred
                    if (decoded == null && !sawTransientError && confirmed404Count > 0) {
                        recordConfirmedMiss(appCtx, cacheKey);
                    }
                }
                if (decoded != null) {
                    CACHE.put(cacheKey, decoded);
                }
            } catch (Exception e) {
                Log.w(TAG, "Failed loading " + cacheKey + ": " + e.getMessage());
            }

            List<Callback> waiters;
            synchronized (PENDING) {
                waiters = PENDING.remove(cacheKey);
            }
            if (waiters != null && !waiters.isEmpty()) {
                Bitmap result = decoded;
                MAIN.post(() -> {
                    for (Callback cb : waiters) {
                        cb.onLoaded(cacheKey, result);
                    }
                });
            }
        });
    }

    /**
     * Probes a single candidate for the Artwork Picker on a dedicated 2-thread executor.
     * Never rejects images for shape; filters only broken or too-small images, and center-crops
     * thumbnails to slot.targetAspect so the picker preview matches the displayed slot 1:1.
     */
    public static void probePickerCandidate(
            Context context,
            String uri,
            ArtworkSlot slot,
            AtomicBoolean cancelled,
            PickerProbeCallback callback
    ) {
        boolean isRetro = uri != null && (uri.contains("/Named_Snaps/") || uri.contains("/Named_Titles/"));
        probePickerCandidate(context, uri, uri, slot, isRetro, 0, 0, cancelled, callback);
    }

    public static void probePickerCandidate(
            Context context,
            String uri,
            String thumbUri,
            ArtworkSlot slot,
            boolean isRetroScreenshot,
            int knownWidth,
            int knownHeight,
            AtomicBoolean cancelled,
            PickerProbeCallback callback
    ) {
        if (context == null || uri == null || uri.isEmpty() || slot == null || callback == null) {
            return;
        }
        final String fetchUri = (thumbUri != null && !thumbUri.isEmpty()) ? thumbUri : uri;
        Context appCtx = context.getApplicationContext();
        String thumbKey = uri + "@" + slot.key + ":cc";
        Bitmap cachedThumb = PICKER_THUMB_CACHE.get(thumbKey);
        if (cachedThumb != null && !cachedThumb.isRecycled()) {
            int[] dims = ArtworkOverridesStore.getCachedDims(appCtx, uri);
            int w = dims != null && dims[0] > 0 ? dims[0] : (knownWidth > 0 ? knownWidth : cachedThumb.getWidth());
            int h = dims != null && dims[1] > 0 ? dims[1] : (knownHeight > 0 ? knownHeight : cachedThumb.getHeight());
            if (cancelled == null || !cancelled.get()) {
                MAIN.post(() -> {
                    if (cancelled == null || !cancelled.get()) {
                        callback.onResult(uri, cachedThumb, w, h, true);
                    }
                });
            }
            return;
        }

        PICKER_EXEC.execute(() -> {
            if (cancelled != null && cancelled.get()) return;
            ProbeOutcome outcome = probeSync(appCtx, uri, fetchUri, slot, isRetroScreenshot, knownWidth, knownHeight, cancelled);
            if (cancelled != null && cancelled.get()) return;
            postProbeResult(cancelled, callback, uri, outcome.thumb, outcome.width, outcome.height, outcome.valid);
        });
    }

    /**
     * Probes an ordered list of fallback URIs (e.g. Libretro filename variants) sequentially
     * and reports the first valid hit so duplicate screenshot tiles are never shown.
     */
    public static void probePickerVariants(
            Context context,
            List<String> uris,
            ArtworkSlot slot,
            boolean isRetroScreenshot,
            AtomicBoolean cancelled,
            PickerResolvedProbeCallback callback
    ) {
        if (context == null || uris == null || uris.isEmpty() || slot == null || callback == null) {
            return;
        }
        Context appCtx = context.getApplicationContext();
        PICKER_EXEC.execute(() -> {
            if (cancelled != null && cancelled.get()) return;
            for (String candidateUri : uris) {
                if (cancelled != null && cancelled.get()) return;
                if (candidateUri == null || candidateUri.isEmpty()) continue;
                String thumbKey = candidateUri + "@" + slot.key + ":cc";
                Bitmap cachedThumb = PICKER_THUMB_CACHE.get(thumbKey);
                if (cachedThumb != null && !cachedThumb.isRecycled()) {
                    int[] dims = ArtworkOverridesStore.getCachedDims(appCtx, candidateUri);
                    int w = dims != null && dims[0] > 0 ? dims[0] : cachedThumb.getWidth();
                    int h = dims != null && dims[1] > 0 ? dims[1] : cachedThumb.getHeight();
                    MAIN.post(() -> {
                        if (cancelled == null || !cancelled.get()) {
                            callback.onResult(candidateUri, cachedThumb, w, h, true);
                        }
                    });
                    return;
                }
                ProbeOutcome outcome = probeSync(appCtx, candidateUri, candidateUri, slot, isRetroScreenshot, 0, 0, cancelled);
                if (outcome.valid && outcome.thumb != null && !outcome.thumb.isRecycled()) {
                    MAIN.post(() -> {
                        if (cancelled == null || !cancelled.get()) {
                            callback.onResult(candidateUri, outcome.thumb, outcome.width, outcome.height, true);
                        }
                    });
                    return;
                }
            }
            if (cancelled == null || !cancelled.get()) {
                String first = uris.get(0);
                MAIN.post(() -> {
                    if (cancelled == null || !cancelled.get()) {
                        callback.onResult(first, null, 0, 0, false);
                    }
                });
            }
        });
    }

    private static final class ProbeOutcome {
        final Bitmap thumb;
        final int width;
        final int height;
        final boolean valid;

        ProbeOutcome(Bitmap thumb, int width, int height, boolean valid) {
            this.thumb = thumb;
            this.width = width;
            this.height = height;
            this.valid = valid;
        }
    }

    private static ProbeOutcome probeSync(
            Context appCtx,
            String canonicalUri,
            String fetchUri,
            ArtworkSlot slot,
            boolean isRetroScreenshot,
            int knownWidth,
            int knownHeight,
            AtomicBoolean cancelled
    ) {
        String thumbKey = canonicalUri + "@" + slot.key + ":cc";
        int[] cachedDims = ArtworkOverridesStore.getCachedDims(appCtx, canonicalUri);
        if (cachedDims != null && cachedDims[0] == 0 && cachedDims[1] == 0) {
            return new ProbeOutcome(null, 0, 0, false);
        }
        int reportW = cachedDims != null && cachedDims[0] > 0 ? cachedDims[0] : knownWidth;
        int reportH = cachedDims != null && cachedDims[1] > 0 ? cachedDims[1] : knownHeight;
        if (reportW > 0 && reportH > 0 && !ArtworkCrop.isSharpEnough(slot, reportW, reportH, isRetroScreenshot)) {
            return new ProbeOutcome(null, reportW, reportH, false);
        }

        File tmpFile = null;
        boolean ownsTmpFile = false;
        try {
            File sourceFile;
            if (fetchUri.startsWith("file://")) {
                sourceFile = new File(fetchUri.substring("file://".length()));
                if (!sourceFile.isFile()) {
                    return new ProbeOutcome(null, 0, 0, false);
                }
            } else if (fetchUri.startsWith("http://") || fetchUri.startsWith("https://")) {
                tmpFile = createTempArtFile(appCtx, "probe_");
                ownsTmpFile = true;
                if (!streamHttpToFile(fetchUri, tmpFile, cancelled)) {
                    return new ProbeOutcome(null, 0, 0, false);
                }
                sourceFile = tmpFile;
            } else {
                return new ProbeOutcome(null, 0, 0, false);
            }

            if (cancelled != null && cancelled.get()) {
                return new ProbeOutcome(null, 0, 0, false);
            }

            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(sourceFile.getAbsolutePath(), bounds);
            int w = bounds.outWidth;
            int h = bounds.outHeight;
            if (w <= 0 || h <= 0) {
                return new ProbeOutcome(null, 0, 0, false);
            }
            // Prefer true full-res dimensions if caller supplied them (e.g., SteamGridDB thumb vs full URL).
            int finalW = (knownWidth > 0 && knownHeight > 0) ? knownWidth : w;
            int finalH = (knownWidth > 0 && knownHeight > 0) ? knownHeight : h;
            ArtworkOverridesStore.putCachedDims(appCtx, canonicalUri, finalW, finalH);

            if (!ArtworkCrop.isSharpEnough(slot, finalW, finalH, isRetroScreenshot)) {
                return new ProbeOutcome(null, finalW, finalH, false);
            }

            BitmapFactory.Options decodeOpts = new BitmapFactory.Options();
            decodeOpts.inPreferredConfig = Bitmap.Config.ARGB_8888;
            // Ensure wide heroes remain sharp vertically after center-crop.
            int targetDecodeW = w > h * 2.2f ? MAX_PICKER_THUMB_WIDTH_PX * 2 : MAX_PICKER_THUMB_WIDTH_PX;
            decodeOpts.inSampleSize = computeSampleSize(w, targetDecodeW);
            Bitmap raw = BitmapFactory.decodeFile(sourceFile.getAbsolutePath(), decodeOpts);
            if (raw == null) {
                return new ProbeOutcome(null, finalW, finalH, false);
            }
            Bitmap cropped = ArtworkCrop.cropBitmap(raw, slot.targetAspect);
            Bitmap thumb = scaleDownIfWider(cropped, MAX_PICKER_THUMB_WIDTH_PX);
            PICKER_THUMB_CACHE.put(thumbKey, thumb);
            return new ProbeOutcome(thumb, finalW, finalH, true);
        } catch (ConfirmedMissException miss) {
            ArtworkOverridesStore.putCachedDims(appCtx, canonicalUri, 0, 0);
            return new ProbeOutcome(null, 0, 0, false);
        } catch (Exception e) {
            Log.w(TAG, "Picker probe error for " + canonicalUri + ": " + e.getMessage());
            return new ProbeOutcome(null, 0, 0, false);
        } finally {
            if (ownsTmpFile && tmpFile != null && tmpFile.exists()) {
                tmpFile.delete();
            }
        }
    }

    private static void postProbeResult(
            AtomicBoolean cancelled,
            PickerProbeCallback callback,
            String uri,
            Bitmap thumb,
            int w,
            int h,
            boolean valid
    ) {
        if (cancelled != null && cancelled.get()) return;
        MAIN.post(() -> {
            if (cancelled == null || !cancelled.get()) {
                callback.onResult(uri, thumb, w, h, valid);
            }
        });
    }

    private static final class ConfirmedMissException extends Exception {
        ConfirmedMissException(int code) {
            super("HTTP " + code);
        }
    }

    private static Bitmap fetchAndDecode(
            Context context,
            String uriString,
            boolean isExplicitPin,
            ArtworkSlot pinSlotOrNull,
            boolean validateAutoArt
    ) throws Exception {
        if (uriString.startsWith("file://")) {
            File f = new File(uriString.substring("file://".length()));
            if (!f.isFile()) return null;
            if (isExplicitPin) {
                return decodePinFile(f, pinSlotOrNull);
            }
            try (InputStream is = new FileInputStream(f)) {
                return decodeDownsampled(is);
            }
        }
        if (uriString.startsWith("http://") || uriString.startsWith("https://")) {
            boolean streamToTmp = isExplicitPin
                    || uriString.startsWith("https://images.launchbox-app.com/")
                    || uriString.contains("steamgriddb.com/");
            if (streamToTmp) {
                File tmpFile = createTempArtFile(context, "lb_");
                try {
                    if (!streamHttpToFile(uriString, tmpFile, null)) return null;
                    if (isExplicitPin) {
                        return decodePinFile(tmpFile, pinSlotOrNull);
                    }
                    return decodeCommunityFile(tmpFile, MAX_COMMUNITY_WIDTH_PX, null, validateAutoArt);
                } finally {
                    if (tmpFile.exists()) tmpFile.delete();
                }
            }
            HttpURLConnection conn = (HttpURLConnection) new URL(uriString).openConnection();
            conn.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14) CrispyLauncher/1.0");
            conn.setConnectTimeout(5000);
            conn.setReadTimeout(7000);
            conn.setInstanceFollowRedirects(true);
            try {
                int code = conn.getResponseCode();
                if (code == HttpURLConnection.HTTP_NOT_FOUND || code == HttpURLConnection.HTTP_GONE) {
                    throw new ConfirmedMissException(code);
                }
                if (code < 200 || code >= 300) {
                    throw new java.io.IOException("HTTP " + code);
                }
                try (InputStream is = conn.getInputStream()) {
                    return decodeDownsampled(is);
                }
            } finally {
                conn.disconnect();
            }
        }
        Uri uri = Uri.parse(uriString);
        try (InputStream is = context.getContentResolver().openInputStream(uri)) {
            if (is == null) return null;
            return decodeDownsampled(is);
        }
    }

    private static Bitmap decodePinFile(File file, ArtworkSlot slot) {
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(file.getAbsolutePath(), options);
        int w = options.outWidth;
        int h = options.outHeight;
        if (w <= 0 || h <= 0) return null;
        options.inJustDecodeBounds = false;
        options.inPreferredConfig = Bitmap.Config.ARGB_8888;
        int targetW = (slot == ArtworkSlot.BACKDROP || w > h * 2.2f) ? MAX_PIN_WIDTH_PX : MAX_COMMUNITY_WIDTH_PX;
        options.inSampleSize = computeSampleSize(w, targetW);
        return BitmapFactory.decodeFile(file.getAbsolutePath(), options);
    }

    private static File createTempArtFile(Context context, String prefix) throws java.io.IOException {
        File dir = new File(context.getCacheDir(), "art_tmp");
        if (!dir.exists() && !dir.mkdirs()) {
            throw new java.io.IOException("Cannot create temp art dir");
        }
        return File.createTempFile(prefix, ".tmp", dir);
    }

    private static boolean streamHttpToFile(String uriString, File dest, AtomicBoolean cancelled) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(uriString).openConnection();
        conn.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14) CrispyLauncher/1.0");
        conn.setConnectTimeout(5000);
        conn.setReadTimeout(7000);
        conn.setInstanceFollowRedirects(true);
        try {
            int code = conn.getResponseCode();
            if (code == HttpURLConnection.HTTP_NOT_FOUND || code == HttpURLConnection.HTTP_GONE) {
                throw new ConfirmedMissException(code);
            }
            if (code < 200 || code >= 300) {
                throw new java.io.IOException("HTTP " + code);
            }
            long total = 0L;
            byte[] buf = new byte[16384];
            try (InputStream is = conn.getInputStream();
                 FileOutputStream fos = new FileOutputStream(dest)) {
                int n;
                while ((n = is.read(buf)) != -1) {
                    if (cancelled != null && cancelled.get()) return false;
                    total += n;
                    if (total > MAX_DOWNLOAD_BYTES) return false;
                    fos.write(buf, 0, n);
                }
                fos.flush();
            }
            return total > 0L;
        } finally {
            conn.disconnect();
        }
    }

    private static Bitmap decodeCommunityFile(
            File file,
            int maxTargetWidth,
            ArtworkSlot manualSlotOrNull,
            boolean validateGameArt
    ) {
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(file.getAbsolutePath(), options);
        int w = options.outWidth;
        int h = options.outHeight;
        if (w <= 0 || h <= 0) return null;
        if (validateGameArt) {
            boolean ratioOk = manualSlotOrNull != null
                    ? GameArtFetcher.fitsManualSlot(manualSlotOrNull, w, h)
                    : GameArtFetcher.fitsLandscape(w, h);
            if (!ratioOk) return null;
        }
        options.inJustDecodeBounds = false;
        options.inPreferredConfig = Bitmap.Config.ARGB_8888;
        options.inSampleSize = computeSampleSize(w, maxTargetWidth);
        return BitmapFactory.decodeFile(file.getAbsolutePath(), options);
    }

    private static int computeSampleSize(int sourceWidth, int maxTargetWidth) {
        int sample = 1;
        while (sourceWidth / sample > maxTargetWidth) {
            sample *= 2;
        }
        return sample;
    }

    private static Bitmap scaleDownIfWider(Bitmap raw, int maxTargetWidth) {
        int w = raw.getWidth();
        int h = raw.getHeight();
        if (w <= maxTargetWidth || w <= 0 || h <= 0) return raw;
        float scale = (float) maxTargetWidth / w;
        Bitmap scaled = Bitmap.createScaledBitmap(
                raw,
                Math.max(1, Math.round(w * scale)),
                Math.max(1, Math.round(h * scale)),
                true
        );
        if (scaled != raw) raw.recycle();
        return scaled;
    }

    // Sample before writing to either cache. This runs on the existing artwork worker.
    private static boolean brightPoster(Bitmap image) {
        int highlights = 0;
        long sum = 0;
        for (int y = 0; y < 18; y++) {
            for (int x = 0; x < 32; x++) {
                int rgb = image.getPixel((2 * x + 1) * image.getWidth() / 64,
                        (2 * y + 1) * image.getHeight() / 36);
                int luma = (54 * ((rgb >> 16) & 255) + 183 * ((rgb >> 8) & 255)
                        + 19 * (rgb & 255)) >> 8;
                sum += luma;
                if (luma > 210) highlights++;
            }
        }
        return GameArtFetcher.tooBright(sum, highlights, 32 * 18);
    }

    private static Bitmap decodeDiskFile(File file) {
        BitmapFactory.Options opts = new BitmapFactory.Options();
        opts.inPreferredConfig = Bitmap.Config.ARGB_8888;
        return BitmapFactory.decodeFile(file.getAbsolutePath(), opts);
    }

    private static Bitmap decodeDownsampled(InputStream is) {
        BitmapFactory.Options opts = new BitmapFactory.Options();
        opts.inPreferredConfig = Bitmap.Config.ARGB_8888;
        Bitmap raw = BitmapFactory.decodeStream(is, null, opts);
        if (raw == null) return null;
        int w = raw.getWidth();
        int h = raw.getHeight();
        if (w <= MAX_DIM_PX && h <= MAX_DIM_PX) return raw;
        float scale = Math.min((float) MAX_DIM_PX / w, (float) MAX_DIM_PX / h);
        Bitmap scaled = Bitmap.createScaledBitmap(
                raw,
                Math.max(1, Math.round(w * scale)),
                Math.max(1, Math.round(h * scale)),
                true
        );
        if (scaled != raw) raw.recycle();
        return scaled;
    }

    private static File diskFileFor(Context context, String key) {
        File dir = new File(context.getCacheDir(), "art_v2");
        if (!dir.exists() && !dir.mkdirs()) return null;
        return new File(dir, sha256Hex(key) + ".jpg");
    }

    private static void writeDiskCache(File dest, Bitmap bmp) {
        File tmp = new File(dest.getParentFile(), dest.getName() + ".tmp");
        try (FileOutputStream fos = new FileOutputStream(tmp)) {
            bmp.compress(Bitmap.CompressFormat.JPEG, 90, fos);
            fos.flush();
        } catch (Exception e) {
            tmp.delete();
            return;
        }
        if (!tmp.renameTo(dest)) {
            tmp.delete();
        }
        trimDiskCacheIfNeeded(dest.getParentFile());
    }

    private static void trimDiskCacheIfNeeded(File dir) {
        if (dir == null || !dir.isDirectory()) return;
        File[] files = dir.listFiles();
        if (files == null || files.length < 40) return;
        long total = 0L;
        for (File f : files) total += f.length();
        if (total <= MAX_DISK_BYTES) return;
        Arrays.sort(files, (a, b) -> Long.compare(a.lastModified(), b.lastModified()));
        long target = (MAX_DISK_BYTES * 3L) / 4L;
        for (File f : files) {
            if (total <= target) break;
            long len = f.length();
            if (f.delete()) total -= len;
        }
    }

    private static boolean isConfirmedMiss(Context context, String key) {
        SharedPreferences prefs = context.getSharedPreferences(PREFS_MISSES, Context.MODE_PRIVATE);
        String id = sha256Hex(key);
        long until = prefs.getLong(id, 0L);
        if (until > System.currentTimeMillis()) return true;
        if (until != 0L) prefs.edit().remove(id).apply();
        return false;
    }

    private static void recordConfirmedMiss(Context context, String key) {
        context.getSharedPreferences(PREFS_MISSES, Context.MODE_PRIVATE).edit()
                .putLong(sha256Hex(key), System.currentTimeMillis() + MISS_TTL_MS).apply();
    }

    private static String sha256Hex(String input) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] hash = md.digest(input.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder(hash.length * 2);
            for (byte b : hash) {
                sb.append(Character.forDigit((b >> 4) & 0xF, 16));
                sb.append(Character.forDigit(b & 0xF, 16));
            }
            return sb.toString();
        } catch (Exception e) {
            return Integer.toHexString(input.hashCode());
        }
    }
}
