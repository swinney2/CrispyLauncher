package com.crispy.launcher.media;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Pure JVM-testable grouping, deduplication, and batch-slicing logic for the Artwork Picker.
 * Enforces strict source order: Local -> Publisher -> LaunchBox -> SteamGridDB -> Screenshots.
 */
public final class ArtworkPickerModel {

    public static final int DEFAULT_BATCH_SIZE = 12;

    private ArtworkPickerModel() {}

    /** Canonicalizes a URI for cross-source deduplication. */
    public static String canonicalUriKey(String uri) {
        if (uri == null) return "";
        String s = uri.trim();
        if (s.isEmpty()) return "";
        int schemeEnd = s.indexOf("://");
        if (schemeEnd > 0) {
            String scheme = s.substring(0, schemeEnd).toLowerCase(Locale.ROOT);
            String rest = s.substring(schemeEnd + 3);
            int slash = rest.indexOf('/');
            if (slash >= 0) {
                String host = rest.substring(0, slash).toLowerCase(Locale.ROOT);
                String path = rest.substring(slash);
                s = scheme + "://" + host + path;
            } else {
                s = scheme + "://" + rest.toLowerCase(Locale.ROOT);
            }
        }
        while (s.endsWith("/") && s.length() > 8) {
            s = s.substring(0, s.length() - 1);
        }
        return s;
    }

    /**
     * Merges base candidates and optional SteamGridDB candidates into strict source order,
     * removing duplicates (earlier source wins) and excluding pinnedUri.
     */
    public static List<GameArtFetcher.ArtCandidate> mergeAndDeduplicate(
            List<GameArtFetcher.ArtCandidate> base,
            List<GameArtFetcher.ArtCandidate> sgdb,
            String pinnedUri
    ) {
        Map<GameArtFetcher.ArtSource, List<GameArtFetcher.ArtCandidate>> buckets =
                new EnumMap<>(GameArtFetcher.ArtSource.class);
        for (GameArtFetcher.ArtSource src : GameArtFetcher.ArtSource.values()) {
            buckets.put(src, new ArrayList<>());
        }
        if (base != null) {
            for (GameArtFetcher.ArtCandidate c : base) {
                if (c != null && c.uri != null && !c.uri.isEmpty()) {
                    buckets.get(c.source).add(c);
                }
            }
        }
        if (sgdb != null) {
            for (GameArtFetcher.ArtCandidate c : sgdb) {
                if (c != null && c.uri != null && !c.uri.isEmpty()) {
                    buckets.get(GameArtFetcher.ArtSource.STEAMGRIDDB).add(c);
                }
            }
        }

        Set<String> seen = new LinkedHashSet<>();
        String pinnedKey = canonicalUriKey(pinnedUri);
        if (!pinnedKey.isEmpty()) {
            seen.add(pinnedKey);
        }

        List<GameArtFetcher.ArtCandidate> out = new ArrayList<>();
        for (GameArtFetcher.ArtSource src : GameArtFetcher.ArtSource.values()) {
            for (GameArtFetcher.ArtCandidate c : buckets.get(src)) {
                String key = canonicalUriKey(c.uri);
                if (!key.isEmpty() && seen.add(key)) {
                    out.add(c);
                }
            }
        }
        return out;
    }

    /** Returns a slice of up to batchSize items starting at offset. */
    public static List<GameArtFetcher.ArtCandidate> sliceBatch(
            List<GameArtFetcher.ArtCandidate> all,
            int offset,
            int batchSize
    ) {
        if (all == null || offset < 0 || batchSize <= 0 || offset >= all.size()) {
            return Collections.emptyList();
        }
        int end = Math.min(all.size(), offset + batchSize);
        return new ArrayList<>(all.subList(offset, end));
    }
}
