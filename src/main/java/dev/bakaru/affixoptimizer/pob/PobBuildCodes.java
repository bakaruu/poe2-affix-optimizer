package dev.bakaru.affixoptimizer.pob;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.zip.DataFormatException;
import java.util.zip.Deflater;
import java.util.zip.Inflater;

/**
 * PoB build codes are the build XML, zlib-compressed, then URL-safe base64. Headless PoB cannot inflate
 * (its Inflate() is a stub without SimpleGraphic), so the Java side decodes the code and sends plain XML.
 */
public final class PobBuildCodes {

    private PobBuildCodes() {
    }

    /** Returns the XML for a build code, or the input itself if it already is XML. */
    public static String toXml(String codeOrXml) {
        String text = codeOrXml == null ? "" : codeOrXml.strip();
        if (text.isEmpty()) {
            throw new IllegalArgumentException("empty build: paste a PoB build code or the build XML");
        }
        if (text.startsWith("<")) {
            return text;
        }
        if (text.startsWith("http://") || text.startsWith("https://")) {
            throw new IllegalArgumentException("links are not supported yet: open the link and copy the build code instead");
        }
        return decode(text);
    }

    public static String decode(String code) {
        byte[] compressed;
        try {
            compressed = Base64.getUrlDecoder().decode(code.replaceAll("\\s+", "").replace('+', '-').replace('/', '_'));
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("not a valid PoB build code (bad base64)", e);
        }
        Inflater inflater = new Inflater();
        inflater.setInput(compressed);
        ByteArrayOutputStream out = new ByteArrayOutputStream(compressed.length * 6);
        byte[] buffer = new byte[16 * 1024];
        try {
            while (!inflater.finished()) {
                int n = inflater.inflate(buffer);
                if (n == 0 && (inflater.needsInput() || inflater.needsDictionary())) {
                    throw new IllegalArgumentException("not a valid PoB build code (truncated data)");
                }
                out.write(buffer, 0, n);
            }
        } catch (DataFormatException e) {
            throw new IllegalArgumentException("not a valid PoB build code (bad zlib data)", e);
        } finally {
            inflater.end();
        }
        return out.toString(StandardCharsets.UTF_8);
    }

    public static String encode(String xml) {
        Deflater deflater = new Deflater(Deflater.BEST_COMPRESSION);
        deflater.setInput(xml.getBytes(StandardCharsets.UTF_8));
        deflater.finish();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[16 * 1024];
        while (!deflater.finished()) {
            out.write(buffer, 0, deflater.deflate(buffer));
        }
        deflater.end();
        return Base64.getUrlEncoder().encodeToString(out.toByteArray());
    }
}
