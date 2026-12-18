package com.crispy.launcher.media;

import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.util.Log;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Reads real Continue Watching rows from Android TV's TvProvider
 * (Watch Next + Continue Watching preview channels, prioritizing Nuvio).
 * Queries with selection=null per docs/watch-next.md so READ_TV_LISTINGS works without privileged EPG access.
 * Never fabricates rows or progress bars.
 */
public final class ContinueWatchingRepository {

    private static final String TAG = "Crispy.WatchNext";
    private static final String URI_WATCH_NEXT = "content://android.media.tv/watch_next_program";
    private static final String URI_CHANNELS = "content://android.media.tv/channel";
    private static final String URI_PREVIEW_PROGRAMS = "content://android.media.tv/preview_program";

    private ContinueWatchingRepository() {}

    public static List<ContinueWatchingItem> loadContinueWatching(Context context) {
        Map<String, ContinueWatchingItem> results = new LinkedHashMap<>();

        // 1. Query Watch Next table (selection must be null without ACCESS_ALL_EPG_DATA).
        readWatchNextTable(context, results);

        // 2. Query preview channels (e.g., Nuvio or Stremio "Continue Watching" preview channels).
        readContinueWatchingPreviewChannels(context, results);

        List<ContinueWatchingItem> list = new ArrayList<>(results.values());
        list.sort((a, b) -> {
            // Prioritize Nuvio rows, then newest engagement timestamp
            boolean aNuvio = "com.nuvio.tv".equals(a.packageName);
            boolean bNuvio = "com.nuvio.tv".equals(b.packageName);
            if (aNuvio != bNuvio) return aNuvio ? -1 : 1;
            return Long.compare(b.engagementTimeMs, a.engagementTimeMs);
        });
        Log.i(TAG, "Total Continue Watching items loaded: " + list.size());
        return list;
    }

    private static void readWatchNextTable(Context context, Map<String, ContinueWatchingItem> out) {
        try (Cursor c = context.getContentResolver().query(Uri.parse(URI_WATCH_NEXT), null, null, null, null)) {
            if (c == null) {
                Log.i(TAG, "watch_next_program cursor is null");
                return;
            }
            Log.i(TAG, "watch_next_program rows: " + c.getCount());
            while (c.moveToNext()) {
                ContinueWatchingItem item = parseRow(c, "wn");
                if (item != null) {
                    Log.i(TAG, "WN row: pkg=" + item.packageName + " title=" + item.title + " progress=" + item.progressFraction + " art=" + item.posterArtUri);
                    out.put(item.id, item);
                }
            }
        } catch (SecurityException e) {
            Log.w(TAG, "READ_TV_LISTINGS not granted yet for watch_next_program: " + e.getMessage());
        } catch (RuntimeException e) {
            Log.w(TAG, "watch_next_program query failed: " + e.getMessage());
        }
    }

    private static void readContinueWatchingPreviewChannels(Context context, Map<String, ContinueWatchingItem> out) {
        Map<Long, String> continueChannelIds = new HashMap<>();
        try (Cursor ch = context.getContentResolver().query(Uri.parse(URI_CHANNELS), null, null, null, null)) {
            if (ch != null) {
                Log.i(TAG, "channel rows: " + ch.getCount());
                while (ch.moveToNext()) {
                    long id = getLong(ch, "_id", -1L);
                    String pkg = getString(ch, "package_name");
                    String name = getString(ch, "display_name");
                    if (id >= 0) {
                        Log.i(TAG, "Channel id=" + id + " pkg=" + pkg + " name=" + name);
                        String lower = name != null ? name.toLowerCase(Locale.ROOT) : "";
                        if ("com.nuvio.tv".equals(pkg) || lower.contains("continue") || lower.contains("watch next")) {
                            continueChannelIds.put(id, pkg != null ? pkg : "");
                        }
                    }
                }
            }
        } catch (SecurityException e) {
            Log.w(TAG, "READ_TV_LISTINGS not granted yet for channels: " + e.getMessage());
            return;
        } catch (RuntimeException e) {
            Log.w(TAG, "channel query failed: " + e.getMessage());
            return;
        }

        if (continueChannelIds.isEmpty()) return;

        try (Cursor pr = context.getContentResolver().query(Uri.parse(URI_PREVIEW_PROGRAMS), null, null, null, null)) {
            if (pr == null) return;
            Log.i(TAG, "preview_program rows: " + pr.getCount());
            while (pr.moveToNext()) {
                long channelId = getLong(pr, "channel_id", -1L);
                if (!continueChannelIds.containsKey(channelId)) continue;
                ContinueWatchingItem item = parseRow(pr, "pp");
                if (item != null && !out.containsKey(item.id)) {
                    Log.i(TAG, "Preview row: pkg=" + item.packageName + " title=" + item.title);
                    out.put(item.id, item);
                }
            }
        } catch (RuntimeException e) {
            Log.w(TAG, "preview_program query failed: " + e.getMessage());
        }
    }

    private static ContinueWatchingItem parseRow(Cursor c, String prefix) {
        String title = getString(c, "title");
        if (title == null || title.trim().isEmpty()) return null;
        title = title.trim();

        String pkg = getString(c, "package_name");
        long rowId = getLong(c, "_id", 0L);
        String season = getString(c, "season_display_number");
        String episode = getString(c, "episode_display_number");
        String episodeTitle = getString(c, "episode_title");
        String poster = getString(c, "poster_art_uri");
        if (poster == null || poster.isEmpty()) poster = getString(c, "thumbnail_uri");
        String intentUri = getString(c, "intent_uri");
        long posMs = getLong(c, "last_playback_position_millis", 0L);
        long durMs = getLong(c, "duration_millis", 0L);
        long engagementMs = getLong(c, "last_engagement_time_utc_millis", 0L);

        float progress = computeVerifiedProgress(posMs, durMs);
        String subtitle = buildSubtitle(season, episode, episodeTitle, posMs, durMs, pkg);
        String dedupeKey = (pkg != null ? pkg : "") + ":" + title.toLowerCase(Locale.ROOT);
        String stableId = "media:" + dedupeKey;

        return new ContinueWatchingItem(stableId, pkg, title, subtitle, poster, intentUri, progress, engagementMs);
    }

    /** Pure helper: returns 0..1 only when both position and duration are verified > 0, else -1f. */
    public static float computeVerifiedProgress(long positionMs, long durationMs) {
        if (positionMs <= 0L || durationMs <= 0L) return -1f;
        float ratio = (float) positionMs / (float) durationMs;
        return Math.max(0f, Math.min(1f, ratio));
    }

    public static String buildSubtitle(
            String season,
            String episode,
            String episodeTitle,
            long posMs,
            long durMs,
            String pkg
    ) {
        StringBuilder sb = new StringBuilder();
        if (season != null && !season.isEmpty() && episode != null && !episode.isEmpty()) {
            sb.append("Season ").append(season).append(" \u00B7 Episode ").append(episode);
        } else if (episodeTitle != null && !episodeTitle.isEmpty()) {
            sb.append(episodeTitle);
        }
        if (posMs > 0L && durMs > posMs) {
            long minsLeft = Math.max(1L, (durMs - posMs) / 60_000L);
            if (sb.length() > 0) sb.append(" \u00B7 ");
            sb.append(minsLeft).append(" min left");
        }
        if (sb.length() == 0) {
            if ("com.nuvio.tv".equals(pkg)) return "Nuvio";
            return "Continue Watching";
        }
        return sb.toString();
    }

    private static String getString(Cursor c, String col) {
        int idx = c.getColumnIndex(col);
        return idx >= 0 && !c.isNull(idx) ? c.getString(idx) : null;
    }

    private static long getLong(Cursor c, String col, long fallback) {
        int idx = c.getColumnIndex(col);
        return idx >= 0 && !c.isNull(idx) ? c.getLong(idx) : fallback;
    }
}
