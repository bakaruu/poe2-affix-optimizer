package dev.bakaru.affixoptimizer.pob;

/**
 * Passive points: allocated on the tree, and what the character level plus quests give (PoB's estimate).
 */
public record PassivePoints(int used, int available) {

    public int unspent() {
        return Math.max(0, available - used);
    }
}
