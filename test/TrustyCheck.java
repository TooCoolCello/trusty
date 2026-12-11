import com.google.gson.JsonElement;
import com.mojang.serialization.JsonOps;
import com.trusty.Anvil;
import com.trusty.Family;
import com.trusty.Perk;
import com.trusty.Rules;
import com.trusty.Stat;
import com.trusty.ToolRecord;
import com.trusty.Tools;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

// Trusty's numbers: the level curve and stars from DESIGN.txt, fraction rounding, Sturdy's odds, keepsake offers that
// repeat for the same tool and roll and never show what's excluded, the record surviving a save and load, and the
// families' stats and perks, armor's stats, titles and keepsakes, and every family's anvil materials differing.
public class TrustyCheck {
    public static void main(String[] args) {
        int base = 250;
        long[] stars = {25_000, 40_000, 60_000};
        long[] totals = {0, 250, 750, 1_500, 2_500, 3_750, 5_250, 7_000, 9_000, 11_250, 13_750};
        for (int l = 0; l <= 10; l++) {
            check(Rules.xpFor(l, base) == totals[l], "xp for level " + l + " = " + Rules.xpFor(l, base));
            check(Rules.level(totals[l], base) == l, "level at " + totals[l]);
            if (l > 0) check(Rules.level(totals[l] - 1, base) == l - 1, "level just below " + totals[l]);
        }
        check(Rules.level(5_000_000, base) == 10, "level caps at 10");
        check(Rules.stars(24_999, stars) == 0 && Rules.stars(25_000, stars) == 1 && Rules.stars(59_999, stars) == 2 && Rules.stars(60_000, stars) == 3, "stars");
        check(Rules.progress(500, base, stars) == 0.5, "halfway from level 1 to 2: " + Rules.progress(500, base, stars));
        check(Rules.progress(13_750, base, stars) == 0.0, "level 10, no star yet");
        check(Rules.progress(32_500, base, stars) == 0.5, "halfway from star 1 to 2: " + Rules.progress(32_500, base, stars));
        check(Rules.progress(70_000, base, stars) == 1.0, "every star earned");
        int[] tiers = {1, 3, 5};
        check(Rules.materialTier(1, tiers) == 0 && Rules.materialTier(2, tiers) == 0 && Rules.materialTier(3, tiers) == 1
            && Rules.materialTier(4, tiers) == 1 && Rules.materialTier(5, tiers) == 2 && Rules.materialTier(9, new int[] {1}) == 0, "material tiers");
        check(Rules.unspent(10, 3, 13) == 0 && Rules.unspent(4, 0, 1) == 3 && Rules.unspent(2, 0, 5) == 0, "unspent points");

        check(Rules.share(0.5, 0.4) == 1 && Rules.share(0.5, 0.6) == 0 && Rules.share(2.25, 0.1) == 3 && Rules.share(2.25, 0.3) == 2 && Rules.share(-1, 0) == 0, "share");
        Random random = new Random(42);
        check(Rules.sturdy(5, 0.0, random) == 5 && Rules.sturdy(5, 1.0, random) == 0, "sturdy 0% / 100%");
        int kept = 0;
        for (int i = 0; i < 100_000; i++) kept += Rules.sturdy(1, 0.25, random);
        check(Math.abs(kept - 75_000) < 1_000, "sturdy 25% skips about a quarter: " + kept + " of 100000 points worn");

        Rules.Recent recent = new Rules.Recent(4);
        check(!recent.repeat(0, 0, 600), "an empty memory holds no spot, not even 0,0,0");
        check(!recent.repeat(7, 10, 600) && recent.repeat(7, 100, 600), "same spot again within 30 s is a repeat");
        check(!recent.repeat(7, 800, 600), "same spot after 30 s is fine");
        for (long spot = 20; spot < 24; spot++) recent.repeat(spot, 801, 600);
        check(!recent.repeat(7, 802, 600), "a spot pushed out by 4 newer ones is forgotten");

        List<String> pool = Perk.keepsakeIds(Family.DIGGER);
        check(pool.size() == 7, "keepsake pool " + pool);
        check(Perk.keepsakeIds(Family.HELMET).equals(List.of("bound", "everlasting", "mentor", "unshaken", "tireless")), "armor keepsakes " + Perk.keepsakeIds(Family.HELMET));
        check(Perk.keepsakeIds(Family.ELYTRA).equals(List.of("bound", "everlasting", "mentor", "unshaken")), "elytra keepsakes " + Perk.keepsakeIds(Family.ELYTRA));
        List<String> a = Rules.offer(123L, 0, pool, List.of(), 3);
        check(a.size() == 3 && Set.copyOf(a).size() == 3, "offer of 3 different: " + a);
        check(a.equals(Rules.offer(123L, 0, pool, List.of(), 3)), "same tool and roll: same offer");
        boolean differs = false;
        for (int roll = 1; roll < 10; roll++) differs |= !a.equals(Rules.offer(123L, roll, pool, List.of(), 3));
        check(differs, "rerolls bring other offers");
        for (int roll = 0; roll < 50; roll++) {
            List<String> o = Rules.offer(9L, roll, pool, List.of("bound", "mentor"), 3);
            check(!o.contains("bound") && !o.contains("mentor") && o.size() == 3, "excluded keepsakes never offered: " + o);
        }
        check(Rules.offer(1L, 0, pool, pool.subList(0, 5), 3).size() == 2, "only 2 left to offer");

        ToolRecord r = ToolRecord.fresh("Carson", 77L, 12, 20_383)
            .withProgress(14_000, 3_214, 87).withRank("speed", 3).withRank("reach", 2).withPerk("momentum")
            .withKeepsakes(List.of("bound"), List.of("mentor", "veteran", "tireless"), 2).withDeed("blocks/1000", 40).withDeed("blocks/1000", 99).withSaved(200).withSaved(14)
            .withSharpened().withSharpened()
            .withStory(ToolRecord.Story.EMPTY.withForm("material:melded:iron").withEpithet("ores").withEngravings(List.of("Old Bess", "for Ma")).withCount("ores", 40).withCount("ores", 2));
        check(r.story().count("ores") == 42 && r.story().count("logs") == 0, "work counters add up");
        check(r.saved() == 214, "Sturdy's saved points add up");
        check(r.sharpened() == 2 && r.saved() == 214 && r.deeds().size() == 1, "whetstone strokes counted, nothing else touched");
        check(r.deeds().size() == 1 && r.deeds().get(0).day() == 40, "a deed is written once");
        check(r.spentRanks() == 5 && r.has("momentum") && r.has("bound") && !r.has("mentor"), "ranks and perks");
        JsonElement saved = ToolRecord.CODEC.encodeStart(JsonOps.INSTANCE, r).getOrThrow();
        ToolRecord loaded = ToolRecord.CODEC.parse(JsonOps.INSTANCE, saved).getOrThrow();
        check(loaded.equals(r), "record round trip: " + saved);
        ToolRecord empty = ToolRecord.CODEC.parse(JsonOps.INSTANCE, JsonOps.INSTANCE.createMap(Map.of())).getOrThrow();
        check(empty.xp() == 0 && empty.story().equals(ToolRecord.Story.EMPTY), "empty record (and a 1.2 one, without a story) loads");

        ToolRecord plain = ToolRecord.fresh("Carson", 1L, 0, 0);
        check(Rules.epithet(plain).equals("trusty"), "nothing done: the Trusty");
        check(Rules.epithet(plain.withProgress(0, 500, 20)).equals("trusty"), "a 1.2 record (no counters): 500 blocks beat 20 kills (200)");
        check(Rules.epithet(plain.withStory(ToolRecord.Story.EMPTY.withCount("plain", 100)).withProgress(0, 0, 5)).equals("trusty"), "100 stone beat 5 kills (50)");
        ToolRecord.Story work = ToolRecord.Story.EMPTY.withCount("ores", 100).withCount("logs", 300).withCount("earth", 450);
        check(Rules.epithet(plain.withStory(work)).equals("earth"), "450 dirt beats 100 ores (400) and 300 logs");
        check(Rules.epithet(plain.withStory(work.withCount("ores", 20))).equals("ores"), "120 ores (480) beat 450 dirt");
        check(Rules.epithet(plain.withStory(work).withProgress(0, 0, 50)).equals("kills"), "50 kills (500) beat 450 dirt");
        check(Rules.epithet(plain.withStory(work).withDeed("boss/minecraft:wither", 3)).equals("witherbane"), "the wither outranks the work");
        check(Rules.epithet(plain.withDeed("boss/minecraft:wither", 3).withDeed("boss/minecraft:ender_dragon", 9)).equals("dragonslayer"), "the dragon outranks the wither");

        check(Stat.of(Family.DIGGER).equals(List.of(Stat.SPEED, Stat.REACH, Stat.STURDY)), "digger stats");
        check(Stat.of(Family.BLADE).equals(List.of(Stat.REACH, Stat.STURDY, Stat.POWER, Stat.SWIFTNESS)), "blade stats");
        check(Stat.of(Family.AXE).size() == 5 && Stat.of(Family.HOE).size() == 3, "axe and hoe stats");
        for (Family f : Family.values()) check(Perk.of(f).size() == 3, f + " has 3 perks");
        check(Perk.named(" steady footing ") == Perk.STEADY_FOOTING && Perk.named("BOUND") == Perk.BOUND && Perk.named("Iron Pickaxe") == null, "perk by typed name");
        check(Perk.named("Sure-footed") == Perk.SURE_FOOTED, "a hyphenated name");

        // Armor (1.5.0)
        check(Stat.of(Family.HELMET).equals(List.of(Stat.STURDY, Stat.PLATING, Stat.BREATH)), "helmet stats");
        check(Stat.of(Family.BOOTS).equals(List.of(Stat.STURDY, Stat.PLATING, Stat.SPRING, Stat.STRIDE)), "boots stats");
        check(Stat.of(Family.CHESTPLATE).size() == 3 && Stat.of(Family.LEGGINGS).size() == 3, "chestplate and leggings stats");
        for (Family f : Family.values()) check(f.armor() == (f.ordinal() >= Family.HELMET.ordinal()), f + " armor or tool");
        check(Rules.epithet(plain.withStory(ToolRecord.Story.EMPTY.withCount("hits", 900).withCount("absorbed", 900).withCount("plain", 40).withCount("end", 60))).equals("end"),
            "armor: 60 hits in the End beat 40 at home; hits and absorbed aren't places");
        check(Rules.epithet(plain.withStory(ToolRecord.Story.EMPTY.withCount("water", 5).withCount("plain", 4))).equals("water"), "armor: the Tidewalker");
        check(Rules.epithet(plain.withStory(ToolRecord.Story.EMPTY.withCount("flown", 900).withCount("sky", 600).withCount("end", 300))).equals("sky"),
            "elytra: the Skyfarer; flown isn't a place");
        check(Stat.of(Family.ELYTRA).equals(List.of(Stat.STURDY, Stat.GLIDE, Stat.THRUST)), "elytra stats");
        // Masterwork: open, then its second perk works like the first; saved and loaded with the story.
        ToolRecord open = plain.withPerk("tailwind").withStory(ToolRecord.Story.EMPTY.withMasterwork(ToolRecord.Story.MASTERWORK_OPEN));
        check(open.masterwork() && !open.has("updraft"), "masterwork open, no second perk yet");
        ToolRecord done = open.withStory(open.story().withMasterwork("updraft"));
        check(done.masterwork() && done.has("updraft") && done.has("tailwind") && !done.has("crash_pad"), "masterwork's second perk");
        check(!plain.masterwork(), "not a masterwork by default");
        com.google.gson.JsonElement mwSaved = ToolRecord.CODEC.encodeStart(com.mojang.serialization.JsonOps.INSTANCE, done).getOrThrow();
        check(ToolRecord.CODEC.parse(com.mojang.serialization.JsonOps.INSTANCE, mwSaved).getOrThrow().equals(done), "masterwork round trip: " + mwSaved);
        // Every anvil material of a family (its stats' tiers, its perks, the keepsakes it can take and the anvil's own)
        // must differ, or one would buy the wrong thing.
        for (Family f : Family.values()) {
            List<String> all = new java.util.ArrayList<>(List.of("minecraft:amethyst_shard", "minecraft:glow_ink_sac", "minecraft:ink_sac", "trusty:dragon_scale"));
            for (Stat st : Stat.of(f)) all.addAll(List.of((String[]) field(st, "defaultMaterials")));
            for (Perk pk : Perk.of(f)) all.add((String) field(pk, "defaultMaterial"));
            for (String k : Perk.keepsakeIds(f)) all.add((String) field(Perk.byId(k), "defaultMaterial"));
            check(Set.copyOf(all).size() == all.size(), f + " anvil materials all differ: " + all);
        }
        // Milestones (1.8.0): the level 5 perk, the level 10 keepsake and the last star's keepsake hold the XP until taken.
        check(Rules.milestone(5, false, 0, false).equals("perk") && Rules.milestone(4, false, 0, false).isEmpty(), "perk milestone at level 5");
        check(Rules.milestone(10, true, 0, true).equals("keepsake") && Rules.milestone(10, true, 1, true).equals("second_keepsake")
            && Rules.milestone(10, true, 1, false).isEmpty(), "keepsake milestones");
        check(Rules.milestoneXp("perk", base, stars) == 3_750 && Rules.milestoneXp("keepsake", base, stars) == 13_750
            && Rules.milestoneXp("second_keepsake", base, stars) == 60_000 && Rules.milestoneXp("", base, stars) == Long.MAX_VALUE, "milestone caps");
        check(Rules.held(3_700, 80, 3_750) == 50 && Rules.held(3_750, 80, 3_750) == 0 && Rules.held(5_000, 80, 3_750) == 0
            && Rules.held(100, 80, Long.MAX_VALUE) == 80, "XP held at a milestone; a tool already past one keeps its XP and earns none");
        ToolRecord five = ToolRecord.fresh("Carson", 7L, 0, 0).withProgress(3_750, 0, 0);
        check(Tools.unseen(five) && !Tools.unseen(five.withStory(five.story().withSeen("perk"))), "a new milestone is unseen until hovered");
        ToolRecord ten = five.withPerk("momentum").withProgress(10_000, 0, 0).withKeepsakes(List.of(), List.of("bound", "mentor", "quickdraw"), 1)
            .withStory(ToolRecord.Story.EMPTY.withSeen("perk"));
        check(Tools.milestone(ten).equals("keepsake") && Tools.unseen(ten), "the keepsake offer is a new milestone after the perk was seen");

        // What a right-slot material would do (Anvil.choose: the server's AnvilUpdateEvent and the client's panel).
        String n = "Iron Pickaxe";
        Anvil.Choice c = Anvil.choose(Family.DIGGER, five, k -> k.equals("momentum"), 1, n, n, 0);
        check(c != null && c.kind() == Anvil.Kind.PERK && c.id().equals("momentum") && c.levels() == 5 && c.record().perk().equals("momentum"), "sugar buys Momentum");
        check(Anvil.choose(Family.DIGGER, five, k -> k.equals("leaf_cutter"), 1, n, n, 0) == null, "an axe perk's material does nothing on a pickaxe");
        check(Anvil.choose(Family.DIGGER, five.withProgress(-3_000, 0, 0), k -> k.equals("momentum"), 1, n, n, 0) == null, "no perk below level 5");
        c = Anvil.choose(Family.DIGGER, five, k -> k.equals("speed"), 2, n, n, 0);
        check(c != null && c.kind() == Anvil.Kind.RANK && c.id().equals("speed") && c.items() == 2 && c.record().rank("speed") == 1, "2 redstone buy Speed 1");
        check(Anvil.choose(Family.DIGGER, five, k -> k.equals("speed"), 1, n, n, 0) == null, "one redstone isn't enough");
        check(Anvil.choose(Family.DIGGER, five, k -> k.equals("speed_2"), 2, n, n, 0) == null, "the Nether material can't buy rank 1");
        check(Anvil.choose(Family.DIGGER, ToolRecord.fresh("Carson", 7L, 0, 0), k -> k.equals("speed"), 2, n, n, 0) == null, "no points, no rank");
        c = Anvil.choose(Family.DIGGER, ten, k -> k.equals("bound"), 1, n, n, 0);
        check(c != null && c.kind() == Anvil.Kind.KEEPSAKE && c.record().keepsakes().equals(List.of("bound")) && c.record().offer().isEmpty(), "lead takes the offered Bound");
        check(Anvil.choose(Family.DIGGER, ten, k -> k.equals("veteran"), 1, n, n, 0) == null, "a keepsake not on offer does nothing");
        check(Anvil.choose(Family.DIGGER, five, k -> k.equals("masterwork"), 1, n, n, 0) == null, "no Masterwork below level 10");
        c = Anvil.choose(Family.DIGGER, ten, k -> k.equals("masterwork"), 1, n, n, 0);
        check(c != null && c.kind() == Anvil.Kind.MASTERWORK && c.levels() == 20 && c.record().masterwork(), "a Dragon Scale makes a Masterwork at level 10");
        ToolRecord mw = c.record();
        check(Anvil.choose(Family.DIGGER, mw, k -> k.equals("momentum"), 1, n, n, 0) == null, "the second perk can't be the first");
        c = Anvil.choose(Family.DIGGER, mw, k -> k.equals("prospector"), 1, n, n, 0);
        check(c != null && c.kind() == Anvil.Kind.SECOND_PERK && c.record().has("prospector") && c.record().has("momentum"), "raw gold buys a second perk");
        check(Anvil.choose(Family.DIGGER, five, k -> k.equals("respec"), 1, n, n, 0) == null, "respec needs spent ranks");
        c = Anvil.choose(Family.DIGGER, five.withRank("speed", 2), k -> k.equals("respec"), 1, n, n, 0);
        check(c != null && c.kind() == Anvil.Kind.RESPEC && c.record().spentRanks() == 0, "amethyst gives the points back");
        ToolRecord two = ten.withKeepsakes(List.of("bound", "mentor"), List.of(), 2);
        c = Anvil.choose(Family.DIGGER, two, k -> k.equals("reroll"), 1, "Bound", n, 0);
        check(c != null && c.kind() == Anvil.Kind.REROLL && c.id().equals("bound") && c.keepName() && c.record().keepsakes().equals(List.of("mentor"))
            && c.record().offer().size() == 3 && !c.record().offer().contains("bound") && !c.record().offer().contains("mentor"), "Echoing Breath with \"Bound\" typed forgets Bound");
        c = Anvil.choose(Family.DIGGER, two, k -> k.equals("reroll"), 1, n, n, 0);
        check(c != null && c.id().equals("mentor") && !c.keepName(), "nothing typed: the newer keepsake goes");
        c = Anvil.choose(Family.DIGGER, ten, k -> k.equals("reroll"), 1, n, n, 0);
        check(c != null && c.id().isEmpty() && !c.record().offer().equals(ten.offer()), "an open offer is rerolled");
        check(Anvil.choose(Family.DIGGER, five, k -> k.equals("engrave"), 1, n, n, 0) == null, "glow ink with nothing typed does nothing");
        c = Anvil.choose(Family.DIGGER, five, k -> k.equals("engrave"), 1, "for Ma", n, 0);
        check(c != null && c.kind() == Anvil.Kind.ENGRAVE && c.keepName() && c.record().story().engravings().equals(List.of("for Ma")), "glow ink carves the typed line");
        System.out.println("TrustyCheck ok: level 10 at 13,750 XP, stars at 25k/40k/60k, offers repeat and exclude, epithets, record round trip " + saved.toString().length() + " chars");
    }

    // The defaults are package-private (Config reads them); this check lives outside the package.
    static Object field(Object owner, String name) {
        try {
            java.lang.reflect.Field f = owner.getClass().getDeclaredField(name);
            f.setAccessible(true);
            return f.get(owner);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
    }

    static void check(boolean ok, String what) {
        if (!ok) throw new AssertionError(what);
    }
}
