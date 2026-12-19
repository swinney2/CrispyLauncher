package com.crispy.launcher.games;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/** North American SNES releases. Keep unknown variants and fan modifications unmatched. */
public final class SnesMetadata {
    private static final Map<String, SnesMetadata> CATALOG = new HashMap<>();
    private static final Pattern SUFFIX = Pattern.compile(
            "(?i)(?:\\s+\\((?:USA|Japan, USA|USA, Europe|World|Rev [0-9]+|En(?:,[a-z]{2})*)\\))+$");

    static {
        add("Chrono Trigger", 1995, "Role-playing",
                "A fairground mishap sends Crono through time. Recruit allies across the ages and change the fate of a ruined future.", "https://shared.akamai.steamstatic.com/store_item_assets/steam/apps/613830/ss_b92c46019720da5518bf69492c1f646f9c67dc29.600x338.jpg");
        add("Contra III - The Alien Wars", 1992, "Run and gun",
                "Battle an alien invasion through burning streets and fortified bases. Switch between side-scrolling combat and overhead missions.", nintendo("ContraIIITheAlienWars"));
        add("Donkey Kong Country", 1994, "Platformer",
                "Tag between Donkey and Diddy Kong as you ride mine carts and blast through barrels to recover their stolen bananas.", nintendo("DonkeyKongCountry"));
        add("Donkey Kong Country 2 - Diddy's Kong Quest", 1995, "Platformer",
                "Diddy and Dixie sail into pirate territory to rescue Donkey Kong. Use her ponytail to glide across dangerous gaps.", null);
        add("Donkey Kong Country 3 - Dixie Kong's Double Trouble!", 1996, "Platformer",
                "Dixie and Kiddy explore the Northern Kremisphere in search of their missing friends. Upgrade vehicles to reach new islands.", null);
        add("EarthBound", 1995, "Role-playing",
                "A meteor lands near Ness’s home in Onett. Gather three friends and follow a strange melody across a world threatened by Giygas.", nintendo("EarthBound"));
        add("F-Zero", 1991, "Racing",
                "Pilot a hovering machine around futuristic circuits. Balance risky overtakes against the energy you need to survive each lap.", nintendo("FZero"));
        add("Final Fantasy III", 1994, "Role-playing",
                "Join a rebellion against an empire that wields stolen magic. Build a party from heroes with distinct abilities and intertwined stories.", nintendo("FinalFantasyIII"));
        add("Kirby Super Star", 1996, "Platformer",
                "Explore a collection of short adventures. Copy enemy powers and turn them into helpers for a second player.", nintendo("KirbySuperStar"));
        add("Legend of Zelda, The - A Link to the Past", 1992, "Action-adventure",
                "Travel between two versions of Hyrule. Find tools, solve dungeon puzzles and rescue the descendants of the seven sages.", nintendo("TheLegendOfZeldaALinkToThePast"));
        add("Mega Man X", 1994, "Action platformer",
                "Hunt Mavericks in any order and claim their weapons. Hidden capsules upgrade X’s armor and movement.", nintendo("MegaManX"));
        add("Secret of Mana", 1993, "Action RPG",
                "Three companions set out to restore the Mana Sword. Switch heroes in real time or share the adventure with friends.", nintendo("SecretOfMana"));
        add("Star Fox", 1993, "Rail shooter",
                "Lead a squadron of Arwings across the Lylat system. Choose a route to Venom and protect your wingmates along the way.", null);
        add("Street Fighter II Turbo", 1993, "Fighting",
                "Choose a fighter, master special moves and face challengers from around the world at adjustable battle speeds.", nintendo("StreetFighterIITurboHyperFighting"));
        add("Super Castlevania IV", 1991, "Action platformer",
                "Guide Simon Belmont through haunted halls. Swing across pits and aim the Vampire Killer whip in eight directions.", nintendo("SuperCastlevaniaIV"));
        add("Super Mario All-Stars", 1993, "Platformer",
                "Revisit four Mario adventures with updated graphics and music, including the demanding stages of The Lost Levels.", null);
        add("Super Mario Kart", 1992, "Kart racing",
                "Race across the Mushroom Kingdom, use items to take the lead or challenge a friend to a balloon battle.", nintendo("SuperMarioKart"));
        add("Super Mario RPG - Legend of the Seven Stars", 1996, "Role-playing",
                "Join Mario, Bowser and unlikely allies to recover seven Star Pieces. Time button presses to strengthen attacks and blocks.", nintendo("SuperMarioRPGLegendOfTheSevenStars"));
        add("Super Mario World", 1991, "Platformer",
                "Explore Dinosaur Land with Yoshi. Find secret exits, unlock new routes and rescue Princess Peach from Bowser.", nintendo("SuperMarioWorld"));
        add("Super Mario World 2 - Yoshi's Island", 1995, "Platformer",
                "Carry Baby Mario across the island with a relay of Yoshis. Toss eggs and flutter over obstacles to reunite the brothers.", null);
        add("Super Metroid", 1994, "Action-adventure",
                "Follow Ridley to planet Zebes and recover the stolen Metroid hatchling. New suit upgrades open paths through a vast underground world.", nintendo("SuperMetroid"));
        add("Teenage Mutant Ninja Turtles IV - Turtles in Time", 1992, "Beat ’em up",
                "Chase Shredder through history, from prehistoric jungles to a future city. Team up with a friend and throw enemies toward the screen.", null);
    }

    public final int year;
    public final String genre;
    public final String synopsis;
    public final String banner;

    private static String nintendo(String slug) {
        return "https://www.nintendo.com/eu/media/images/10_share_images/games_15/super_nintendo_5/H2x1_SNES_"
                + slug + "_image1280w.jpg";
    }

    private SnesMetadata(int year, String genre, String synopsis, String banner) {
        this.year = year;
        this.genre = genre;
        this.synopsis = synopsis;
        this.banner = banner;
    }

    private static void add(String title, int year, String genre, String synopsis, String banner) {
        CATALOG.put(title.toLowerCase(Locale.ROOT), new SnesMetadata(year, genre, synopsis, banner));
    }

    public static SnesMetadata find(GameEntry game) {
        if (game == null || game.platform != ConsolePlatform.SNES || game.fileName == null) return null;
        String name = game.fileName;
        int dot = name.lastIndexOf('.');
        if (dot > 0) name = name.substring(0, dot);
        String stem = SUFFIX.matcher(name).replaceFirst("").trim().toLowerCase(Locale.ROOT);
        return CATALOG.get(stem);
    }

    /** Explicitly identified SMW hacks. A missing metadata entry alone proves nothing. */
    public static boolean isMarioWorldHack(GameEntry game) {
        if (game == null || game.platform != ConsolePlatform.SNES || game.fileName == null) return false;
        String file = game.fileName.toLowerCase(Locale.ROOT);
        int dot = file.lastIndexOf('.');
        switch (dot > 0 ? file.substring(0, dot) : file) {
            case "2kaizo2learn_1.0":
            case "ahelpinghand1_2":
            case "kaizo kindergarten v1.09":
            case "learn 2 kaizo v1.1":
            case "nonsense":
            case "of_jumps_and_platforms":
            case "quickieworld1.12":
            case "smb1x":
            case "truc_bidule":
            case "a-plumber-for-all-seasons_2021-11-22":
            case "akogare v1.2 snesc":
            case "celeste":
                return true;
            default:
                return false;
        }
    }

    public String summary() {
        return year + " \u00B7 " + genre;
    }
}
