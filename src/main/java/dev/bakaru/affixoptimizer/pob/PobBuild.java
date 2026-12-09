package dev.bakaru.affixoptimizer.pob;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Objects;

/**
 * A build as PoB stores it: the XML behind a PoB build code. The id is a hash of the XML, so workers can tell
 * whether they already have this build loaded.
 */
public record PobBuild(String id, String xml) {

    public PobBuild {
        Objects.requireNonNull(xml, "xml");
    }

    public static PobBuild ofXml(String xml) {
        return new PobBuild(sha256(xml), xml);
    }

    /** Accepts either a PoB build code (what PoB's "Export" button gives) or the raw XML. */
    public static PobBuild parse(String codeOrXml) {
        return ofXml(PobBuildCodes.toXml(codeOrXml));
    }

    /**
     * The same build with another main skill: PoB calculates DPS for skill group {@code group} (1-based, as in
     * PoB's "Main Skill" list and in {@link LoadedBuild#skills()}). The id changes with it.
     */
    public PobBuild withMainSocketGroup(int group) {
        if (group < 1) {
            throw new IllegalArgumentException("skill group numbers start at 1");
        }
        return ofXml(PobXml.withBuildAttribute(xml, "mainSocketGroup", String.valueOf(group)));
    }

    /** {@link #withMainSocketGroup} when {@code group} is given, else this build. */
    public PobBuild withMainSocketGroup(Integer group) {
        return group == null ? this : withMainSocketGroup(group.intValue());
    }

    private static String sha256(String text) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest, 0, 8);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    @Override
    public String toString() {
        return "PobBuild[" + id + ", " + xml.length() + " chars]";
    }
}
