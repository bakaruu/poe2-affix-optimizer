package dev.bakaru.affixoptimizer.pob;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Small edits on a PoB build XML: take a top-level section (Tree, Skills, Items, Config...) from one build and put
 * it in another, or change an attribute of {@code <Build>}. Enough to build "your build with their tree" and see
 * what that one part is worth.
 */
public final class PobXml {

    private PobXml() {
    }

    /** The whole {@code <tag ...>...</tag>} (or self-closing) element, or null when the build has none. */
    public static String section(String xml, String tag) {
        Matcher m = pattern(tag).matcher(xml);
        return m.find() ? m.group() : null;
    }

    /**
     * {@code xml} with its {@code tag} element replaced by {@code element}: removed when element is null, added at
     * the end when the build has none.
     */
    public static String withSection(String xml, String tag, String element) {
        Matcher m = pattern(tag).matcher(xml);
        if (m.find()) {
            return xml.substring(0, m.start()) + (element == null ? "" : element) + xml.substring(m.end());
        }
        if (element == null) {
            return xml;
        }
        int end = xml.lastIndexOf("</PathOfBuilding2>");
        if (end < 0) {
            throw new IllegalArgumentException("not a PoB build: no </PathOfBuilding2>");
        }
        return xml.substring(0, end) + element + "\n" + xml.substring(end);
    }

    /** The value of an attribute of {@code <Build>}, or null. */
    public static String buildAttribute(String xml, String name) {
        String tag = buildTag(xml);
        Matcher m = Pattern.compile("\\b" + Pattern.quote(name) + "=\"([^\"]*)\"").matcher(tag);
        return m.find() ? m.group(1) : null;
    }

    /** {@code xml} with an attribute of {@code <Build>} set (added when missing). */
    public static String withBuildAttribute(String xml, String name, String value) {
        Matcher tagMatcher = Pattern.compile("<Build\\b[^>]*>").matcher(xml);
        if (!tagMatcher.find()) {
            throw new IllegalArgumentException("the build XML has no <Build> element");
        }
        String tag = tagMatcher.group();
        String attr = name + "=\"" + value + "\"";
        Matcher m = Pattern.compile("\\b" + Pattern.quote(name) + "=\"[^\"]*\"").matcher(tag);
        String newTag = m.find() ? tag.substring(0, m.start()) + attr + tag.substring(m.end())
                : "<Build " + attr + tag.substring("<Build".length());
        return xml.substring(0, tagMatcher.start()) + newTag + xml.substring(tagMatcher.end());
    }

    private static String buildTag(String xml) {
        Matcher m = Pattern.compile("<Build\\b[^>]*>").matcher(xml);
        if (!m.find()) {
            throw new IllegalArgumentException("the build XML has no <Build> element");
        }
        return m.group();
    }

    private static Pattern pattern(String tag) {
        String t = Pattern.quote(tag);
        return Pattern.compile("<" + t + "(?:\\s[^>]*)?/>|<" + t + "(?:\\s[^>]*)?>.*?</" + t + ">", Pattern.DOTALL);
    }
}
