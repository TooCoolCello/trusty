package com.trusty;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Random;

/**
 * The numbers behind a tool's progress, kept free of Minecraft classes so test/TrustyCheck.java can run them on their
 * own. Level L -> L+1 costs base x (L+1) XP up to level 10; past that the XP counts toward three Renown stars. Every
 * level and every star is a stat point.
 */
public final class Rules {
    public static final int MAX_LEVEL = 10;

    private Rules() {
    }

    /** Total XP a tool needs for this level. */
    public static long xpFor(int level, int base) {
        return (long) base * level * (level + 1) / 2;
    }

    public static int level(long xp, int base) {
        int level = 0;
        while (level < MAX_LEVEL && xp >= xpFor(level + 1, base)) level++;
        return level;
    }

    /** Stars earned: how many of the (rising) thresholds the XP has reached. */
    public static int stars(long xp, long[] thresholds) {
        int stars = 0;
        for (long t : thresholds) if (xp >= t) stars++;
        return stars;
    }

    /** Share of the way to the next level, or past level 10 to the next star; 1 once every star is earned. */
    public static double progress(long xp, int base, long[] thresholds) {
        int level = level(xp, base);
        long from, to;
        if (level < MAX_LEVEL) {
            from = xpFor(level, base);
            to = xpFor(level + 1, base);
        } else {
            int stars = stars(xp, thresholds);
            if (stars >= thresholds.length) return 1.0;
            from = stars == 0 ? xpFor(MAX_LEVEL, base) : thresholds[stars - 1];
            to = thresholds[stars];
        }
        return Math.clamp((xp - from) / (double) (to - from), 0.0, 1.0);
    }

    /** Level that opens the family perk. */
    public static final int PERK_LEVEL = 5;

    /**
     * The milestone waiting at the anvil, or "": "perk" (level 5 and none chosen), "keepsake" (the level 10 offer),
     * "second_keepsake" (the offer of the last star). While one waits the tool learns nothing past it (milestoneXp).
     */
    public static String milestone(int level, boolean perkChosen, int keepsakes, boolean offerOpen) {
        if (!perkChosen && level >= PERK_LEVEL) return "perk";
        if (offerOpen) return keepsakes == 0 ? "keepsake" : "second_keepsake";
        return "";
    }

    /** The XP a waiting milestone holds a tool at; no limit without one. */
    public static long milestoneXp(String milestone, int base, long[] thresholds) {
        return switch (milestone) {
            case "perk" -> xpFor(PERK_LEVEL, base);
            case "keepsake" -> xpFor(MAX_LEVEL, base);
            case "second_keepsake" -> thresholds[thresholds.length - 1];
            default -> Long.MAX_VALUE;
        };
    }

    /** XP a tool may still take of `earned`: none past the cap (a tool already past it keeps its XP but earns none). */
    public static int held(long xp, int earned, long cap) {
        return (int) Math.max(0, Math.min(earned, cap - xp));
    }

    public static int unspent(int level, int stars, int spentRanks) {
        return Math.max(0, level + stars - spentRanks);
    }

    /** Which of a stat's materials buys this rank: the last tier whose first rank (starts, ascending) it has reached.
     *  Default starts 1, 3, 5: ranks 1-2 an Overworld material, 3-4 a Nether one, 5 an End one. */
    public static int materialTier(int rank, int[] starts) {
        int tier = 0;
        for (int t = 1; t < starts.length; t++) if (rank >= starts[t]) tier = t;
        return tier;
    }

    /** A whole number from a fractional amount: the fraction rounds up by chance (r in [0, 1)), so 0.5 XP a hit
     *  averages out to a point every two hits. */
    public static int share(double amount, double r) {
        if (amount <= 0) return 0;
        int whole = (int) Math.floor(amount);
        return whole + (r < amount - whole ? 1 : 0);
    }

    /** Points of wear left after Sturdy: each one is skipped with this chance (r supplies one roll per point). */
    public static int sturdy(int damage, double chance, Random r) {
        int left = 0;
        for (int i = 0; i < damage; i++) if (r.nextDouble() >= chance) left++;
        return left;
    }

    /** The keepsakes on offer for roll number `roll` of a tool: `count` of the pool, none of `exclude`. The same tool
     *  (seed) and roll always give the same offer, so the anvil's preview is what you get and re-opening it can't
     *  re-roll. */
    public static List<String> offer(long seed, int roll, List<String> pool, Collection<String> exclude, int count) {
        List<String> left = new ArrayList<>(pool);
        left.removeAll(exclude);
        Collections.shuffle(left, new Random(seed ^ (roll + 1) * 0x9E3779B97F4A7C15L));
        return List.copyOf(left.subList(0, Math.min(count, left.size())));
    }

    /**
     * A tool's title at level 10: what it did most. Slaying the dragon or the wither outranks everything; otherwise
     * the largest weighted count, rarer work counting more (an ore 4 blocks, a kill 10). Ties go to the first listed.
     * Armor counts where it took its hits and weathered (deep, nether, end, water, plain) the same way, an elytra where
     * it flew (sky for the Overworld: the Skyfarer, nether, end), a block flown each.
     * Plain work (stone above the deep, say) keeps "the Trusty" unless something else beats it; a record from before
     * the counters (1.2 and older) has only its block total, which counts as plain work.
     */
    public static String epithet(ToolRecord r) {
        if (r.hasDeed("boss/minecraft:ender_dragon")) return "dragonslayer";
        if (r.hasDeed("boss/minecraft:wither")) return "witherbane";
        ToolRecord.Story s = r.story();
        String[] kinds = {"deep", "nether", "end", "water", "ores", "logs", "crops", "earth", "kills", "sky"};
        long[] scores = {s.count("deep"), s.count("nether"), s.count("end"), s.count("water"), 4L * s.count("ores"), s.count("logs"), s.count("crops"),
            s.count("earth"), 10L * r.kills(), s.count("sky")};
        String best = "trusty";
        long top = s.counts().isEmpty() ? r.blocks() : s.count("plain");
        for (int i = 0; i < kinds.length; i++) if (scores[i] > top) {
            top = scores[i];
            best = kinds[i];
        }
        return best;
    }

    /** The last few block positions a player broke: is this spot one of them, broken again within the window? That's a
     *  cobblestone generator or a place-and-break loop, not mining. */
    public static final class Recent {
        private final long[] pos, time;
        private int next;

        public Recent(int size) {
            pos = new long[size];
            time = new long[size];
            Arrays.fill(time, Long.MIN_VALUE / 2); // empty slots: long ago, never a repeat
        }

        /** Remembers this break; true if the same spot was broken within `window` ticks before. */
        public boolean repeat(long at, long now, long window) {
            boolean seen = false;
            for (int i = 0; i < pos.length; i++) seen |= pos[i] == at && now - time[i] <= window;
            pos[next] = at;
            time[next] = now;
            next = (next + 1) % pos.length;
            return seen;
        }
    }
}
