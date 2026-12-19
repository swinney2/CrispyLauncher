package com.crispy.launcher.games;

import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Display data and conservative filename matching shared by the catalog readers. */
public final class GameMetadata {
    public final String year, genre, synopsis;
    private static final Pattern YEAR = Pattern.compile("\\b(?:19|20)\\d\\d\\b");
    private static final Pattern TAGS = Pattern.compile(
            "(?i)(?:\\s*\\((?:USA|Europe|Japan|World|Australia|Canada|France|Germany|UK|Spain|Italy|Korea|Brazil|Asia|Netherlands|En|Ja|SGB Enhanced|CGB\\+SGB Enhanced|GB Compatible|Rumble Version|Rev [a-z0-9.]+|Disc \\d+|Track \\d+|v\\d[.\\d]*)(?:,\\s*[a-z]+)*\\))+$");
    private static final Pattern MARKS = Pattern.compile("\\p{M}+");
    private static final Pattern PUNCT = Pattern.compile("[^\\p{L}\\p{N}]+");

    GameMetadata(String date, String genres, String description) {
        Matcher m = YEAR.matcher(date == null ? "" : date);
        year = m.find() ? m.group() : "";
        String[] parts = genres == null ? new String[]{""} : genres.trim().split(",", -1);
        genre = parts[0].equals("Action") && parts.length > 1 ? parts[1].trim() : parts[0].trim();
        synopsis = description == null ? "" : description.replaceAll("\\s+", " ").trim();
    }

    public String summary() {
        return year.isEmpty() ? genre : genre.isEmpty() ? year : year + " · " + genre;
    }

    static String system(ConsolePlatform platform) {
        switch (platform) {
            case GENESIS: return "MD";
            case ATARI2600: return "2600";
            case DREAMCAST: return "DC";
            default: return platform.name();
        }
    }

    static String stem(String file) {
        int dot = file.lastIndexOf('.');
        return dot > 0 ? file.substring(0, dot) : file;
    }

    static String titleKey(String stem) {
        String name = TAGS.matcher(stem.trim()).replaceFirst("").toLowerCase(Locale.ROOT);
        name = name.replaceFirst("^(.+), the( - |$)", "the $1$2");
        name = MARKS.matcher(Normalizer.normalize(name, Normalizer.Form.NFD)).replaceAll("");
        name = name.replace("leafgreen", "leaf green").replace("firered", "fire red");
        return PUNCT.matcher(name.replace("’", "").replace("'", "")).replaceAll(" ").trim();
    }

    static int score(String target, String candidate) {
        if (target.equalsIgnoreCase(candidate)) return 100;
        String a = target.toLowerCase(Locale.ROOT);
        String b = candidate.toLowerCase(Locale.ROOT);
        for (String region : new String[]{"usa", "europe", "japan", "australia", "canada", "brazil", "korea"}) {
            if (a.contains("(" + region) || a.contains(", " + region)) {
                if (b.contains("(" + region) || b.contains(", " + region)) return 70;
                return b.contains("(world)") ? 40 : 0;
            }
        }
        if (b.contains("(usa") || b.contains("(world")) return 50;
        return b.contains("(europe") ? 30 : 10;
    }
}
