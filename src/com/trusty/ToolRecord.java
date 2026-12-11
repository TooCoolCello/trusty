package com.trusty;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Everything Trusty knows about one tool, stored on the stack as the trusty:record component: its XP, the stat ranks
 * bought with its points, its family perk, its keepsakes and the open keepsake offer, and its history. Level, stars
 * and unspent points are worked out from these (Rules), never stored twice. Immutable, as data components must be.
 *
 * @param rolls how many keepsake offers were rolled so far; with seed it makes each offer repeatable (Rules.offer)
 * @param saved points of wear Sturdy has skipped so far
 * @param sharpened strokes of Honed's whetstone that mended it (HonedSharpenMixin)
 * @param madeDay world day the tool was made (or first earned XP); madeDate the real date, as an epoch day
 * @param story what it is made of, its title, its engravings and what it did most (Story)
 */
public record ToolRecord(int xp, Map<String, Integer> ranks, String perk, List<String> keepsakes, List<String> offer,
                         int rolls, long seed, int blocks, int kills, int saved, int sharpened, String maker, long madeDay, long madeDate,
                         List<Deed> deeds, Story story) {
    public record Deed(String id, long day) {
        static final Codec<Deed> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.STRING.fieldOf("id").forGetter(Deed::id),
            Codec.LONG.fieldOf("day").forGetter(Deed::day)
        ).apply(i, Deed::new));
    }

    /**
     * The tool's story beyond its numbers. form: what it is made of now (a Melded tool's head material, else the item),
     * for the reforge deeds; epithet: its title, fixed at level 10 from what it did most (Xp.epithet); engravings: lines
     * carved at the anvil (kept here, not as lore: Melded's tooltip drops lore lines); counts: what it did, by kind;
     * masterwork: "" until it is made a Masterwork at the anvil, then MASTERWORK_OPEN until its second family perk is
     * chosen, then that perk's id; seen: the last milestone (Rules.milestone) its owner has looked at, so the slot's "!"
     * shows only for a new one. (Here rather than in the record: a record codec takes at most 16 fields.)
     */
    public record Story(String form, String epithet, List<String> engravings, Map<String, Integer> counts, String masterwork, String seen) {
        public static final String MASTERWORK_OPEN = "*";
        public static final Story EMPTY = new Story("", "", List.of(), Map.of(), "", "");
        static final Codec<Story> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.STRING.optionalFieldOf("form", "").forGetter(Story::form),
            Codec.STRING.optionalFieldOf("epithet", "").forGetter(Story::epithet),
            Codec.STRING.listOf().optionalFieldOf("engravings", List.of()).forGetter(Story::engravings),
            Codec.unboundedMap(Codec.STRING, Codec.INT).optionalFieldOf("counts", Map.of()).forGetter(Story::counts),
            Codec.STRING.optionalFieldOf("masterwork", "").forGetter(Story::masterwork),
            Codec.STRING.optionalFieldOf("seen", "").forGetter(Story::seen)
        ).apply(i, Story::new));

        public Story {
            engravings = List.copyOf(engravings);
            counts = Map.copyOf(counts);
        }

        public int count(String kind) {
            return counts.getOrDefault(kind, 0);
        }

        public Story withForm(String newForm) {
            return new Story(newForm, epithet, engravings, counts, masterwork, seen);
        }

        public Story withEpithet(String newEpithet) {
            return new Story(form, newEpithet, engravings, counts, masterwork, seen);
        }

        public Story withEngravings(List<String> newEngravings) {
            return new Story(form, epithet, newEngravings, counts, masterwork, seen);
        }

        public Story withCount(String kind, int more) {
            if (more == 0) return this;
            Map<String, Integer> m = new HashMap<>(counts);
            m.merge(kind, more, Integer::sum);
            return new Story(form, epithet, engravings, m, masterwork, seen);
        }

        public Story withMasterwork(String newMasterwork) {
            return new Story(form, epithet, engravings, counts, newMasterwork, seen);
        }

        public Story withSeen(String milestone) {
            return new Story(form, epithet, engravings, counts, masterwork, milestone);
        }
    }

    public static final Codec<ToolRecord> CODEC = RecordCodecBuilder.create(i -> i.group(
        Codec.INT.optionalFieldOf("xp", 0).forGetter(ToolRecord::xp),
        Codec.unboundedMap(Codec.STRING, Codec.INT).optionalFieldOf("ranks", Map.of()).forGetter(ToolRecord::ranks),
        Codec.STRING.optionalFieldOf("perk", "").forGetter(ToolRecord::perk),
        Codec.STRING.listOf().optionalFieldOf("keepsakes", List.of()).forGetter(ToolRecord::keepsakes),
        Codec.STRING.listOf().optionalFieldOf("offer", List.of()).forGetter(ToolRecord::offer),
        Codec.INT.optionalFieldOf("rolls", 0).forGetter(ToolRecord::rolls),
        Codec.LONG.optionalFieldOf("seed", 0L).forGetter(ToolRecord::seed),
        Codec.INT.optionalFieldOf("blocks", 0).forGetter(ToolRecord::blocks),
        Codec.INT.optionalFieldOf("kills", 0).forGetter(ToolRecord::kills),
        Codec.INT.optionalFieldOf("saved", 0).forGetter(ToolRecord::saved),
        Codec.INT.optionalFieldOf("sharpened", 0).forGetter(ToolRecord::sharpened),
        Codec.STRING.optionalFieldOf("maker", "").forGetter(ToolRecord::maker),
        Codec.LONG.optionalFieldOf("made_day", 0L).forGetter(ToolRecord::madeDay),
        Codec.LONG.optionalFieldOf("made_date", 0L).forGetter(ToolRecord::madeDate),
        Deed.CODEC.listOf().optionalFieldOf("deeds", List.of()).forGetter(ToolRecord::deeds),
        Story.CODEC.optionalFieldOf("story", Story.EMPTY).forGetter(ToolRecord::story)
    ).apply(i, ToolRecord::new));

    public ToolRecord {
        ranks = Map.copyOf(ranks);
        keepsakes = List.copyOf(keepsakes);
        offer = List.copyOf(offer);
        deeds = List.copyOf(deeds);
    }

    public static ToolRecord fresh(String maker, long seed, long madeDay, long madeDate) {
        return new ToolRecord(0, Map.of(), "", List.of(), List.of(), 0, seed, 0, 0, 0, 0, maker, madeDay, madeDate, List.of(), Story.EMPTY);
    }

    public int rank(String stat) {
        return ranks.getOrDefault(stat, 0);
    }

    public int spentRanks() {
        int sum = 0;
        for (int r : ranks.values()) sum += r;
        return sum;
    }

    public boolean has(String perkId) {
        return perk.equals(perkId) || keepsakes.contains(perkId) || story.masterwork().equals(perkId);
    }

    /** Made a Masterwork at the anvil: a second family perk and one more rank for every stat. */
    public boolean masterwork() {
        return !story.masterwork().isEmpty();
    }

    public boolean hasDeed(String id) {
        for (Deed d : deeds) if (d.id().equals(id)) return true;
        return false;
    }

    public ToolRecord withProgress(int addXp, int addBlocks, int addKills) {
        return new ToolRecord((int) Math.min(Integer.MAX_VALUE, (long) xp + addXp), ranks, perk, keepsakes, offer, rolls, seed,
            blocks + addBlocks, kills + addKills, saved, sharpened, maker, madeDay, madeDate, deeds, story);
    }

    public ToolRecord withRanks(Map<String, Integer> newRanks) {
        return new ToolRecord(xp, newRanks, perk, keepsakes, offer, rolls, seed, blocks, kills, saved, sharpened, maker, madeDay, madeDate, deeds, story);
    }

    public ToolRecord withRank(String stat, int rank) {
        Map<String, Integer> m = new HashMap<>(ranks);
        m.put(stat, rank);
        return withRanks(m);
    }

    public ToolRecord withPerk(String newPerk) {
        return new ToolRecord(xp, ranks, newPerk, keepsakes, offer, rolls, seed, blocks, kills, saved, sharpened, maker, madeDay, madeDate, deeds, story);
    }

    public ToolRecord withKeepsakes(List<String> newKeepsakes, List<String> newOffer, int newRolls) {
        return new ToolRecord(xp, ranks, perk, newKeepsakes, newOffer, newRolls, seed, blocks, kills, saved, sharpened, maker, madeDay, madeDate, deeds, story);
    }

    public ToolRecord withSaved(int more) {
        return new ToolRecord(xp, ranks, perk, keepsakes, offer, rolls, seed, blocks, kills, saved + more, sharpened, maker, madeDay, madeDate, deeds, story);
    }

    public ToolRecord withSharpened() {
        return new ToolRecord(xp, ranks, perk, keepsakes, offer, rolls, seed, blocks, kills, saved, sharpened + 1, maker, madeDay, madeDate, deeds, story);
    }

    public ToolRecord withStory(Story newStory) {
        return new ToolRecord(xp, ranks, perk, keepsakes, offer, rolls, seed, blocks, kills, saved, sharpened, maker, madeDay, madeDate, deeds, newStory);
    }

    public ToolRecord withDeed(String id, long day) {
        if (hasDeed(id)) return this;
        List<Deed> d = new ArrayList<>(deeds);
        d.add(new Deed(id, day));
        return new ToolRecord(xp, ranks, perk, keepsakes, offer, rolls, seed, blocks, kills, saved, sharpened, maker, madeDay, madeDate, d, story);
    }
}
