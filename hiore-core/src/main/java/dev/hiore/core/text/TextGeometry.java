package dev.hiore.core.text;

import java.nio.charset.Charset;

public final class TextGeometry {
    public static final String ELLIPSIS = "…";
    private static final String START_FORBIDDEN = "，。、；：？！）】》」』%,.;:?!)]}";
    private static final String END_FORBIDDEN = "（【《「『([{";
    private static final int CJK_PUNCT_START = 12288;
    private static final int CJK_PUNCT_END = 12351;
    private static final int FULLWIDTH_START = 65280;
    private static final int FULLWIDTH_END = 65535;
    private static final int GB2312_FIRST = 45217;
    private static final int GB2312_LAST = 55289;
    private static final int[] PINYIN_BOUNDS = {
            45217, 45253, 45761, 46318, 46826, 47010, 47297, 47614,
            48119, 49062, 49324, 49896, 50371, 50614, 50622, 50906,
            51387, 51446, 52218, 52698, 52980, 53689, 54481
    };
    private static final char[] PINYIN_LETTERS = {
            'A', 'B', 'C', 'D', 'E', 'F', 'G', 'H',
            'J', 'K', 'L', 'M', 'N', 'O', 'P', 'Q',
            'R', 'S', 'T', 'W', 'X', 'Y', 'Z'
    };
    private static final Charset GBK = Charset.forName("GBK");

    private TextGeometry() {
    }

    public static void wrap(String text, float maxWidth, TextMeasure measure, int maxLines, TextLayout out) {
        if (measure == null) {
            throw new NullPointerException("measure");
        }
        if (out == null) {
            throw new NullPointerException("out");
        }
        out.clear();
        if (text == null || text.isEmpty() || !(maxWidth > 0f) || maxLines <= 0) {
            return;
        }
        StringBuilder current = out.buffer();
        int index = 0;
        while (index < text.length()) {
            int codePoint = text.codePointAt(index);
            int charCount = Character.charCount(codePoint);
            current.appendCodePoint(codePoint);
            if (measure.width(current) <= maxWidth) {
                index += charCount;
                continue;
            }
            if (current.length() == charCount) {
                out.add(current.toString());
                current.setLength(0);
                index += charCount;
                if (out.size() >= maxLines) {
                    return;
                }
                continue;
            }
            current.setLength(current.length() - charCount);
            if (out.size() >= maxLines - 1) {
                out.add(truncate(current.toString(), maxWidth, measure, ELLIPSIS));
                return;
            }
            String head = current.toString();
            int lastLength = Character.charCount(head.codePointBefore(head.length()));
            String tail = head.substring(head.length() - lastLength);
            if (START_FORBIDDEN.indexOf(codePoint) >= 0) {
                String trimmed = head.substring(0, head.length() - lastLength);
                if (!trimmed.isEmpty()) {
                    out.add(trimmed);
                }
                current.setLength(0);
                current.append(tail);
            } else if (END_FORBIDDEN.indexOf(head.codePointBefore(head.length())) >= 0) {
                String trimmed = head.substring(0, head.length() - lastLength);
                if (!trimmed.isEmpty()) {
                    out.add(trimmed);
                }
                current.setLength(0);
                current.append(tail);
            } else {
                boolean latin = !isCjk(codePoint) && !isCjk(head.codePointBefore(head.length()));
                int space = latin ? head.lastIndexOf(' ') : -1;
                if (space > 0) {
                    out.add(head.substring(0, space));
                    current.setLength(0);
                    current.append(head.substring(space + 1));
                } else {
                    out.add(head);
                    current.setLength(0);
                }
            }
            current.appendCodePoint(codePoint);
            index += charCount;
        }
        if (current.length() > 0) {
            out.add(current.toString());
        }
    }

    public static boolean isPrintableAscii(String text) {
        if (text == null) return false;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c < ' ' || c > '~') return false;
        }
        return true;
    }

    public static String ellipsize(String text, float maxWidth, TextMeasure measure) {
        return ellipsize(text, maxWidth, measure, ELLIPSIS);
    }

    public static String ellipsize(String text, float maxWidth, TextMeasure measure, String suffix) {
        if (text == null || text.isEmpty()) {
            return "";
        }
        if (measure == null) {
            throw new NullPointerException("measure");
        }
        if (measure.width(text) <= maxWidth) {
            return text;
        }
        return truncate(text, maxWidth, measure, suffix);
    }

    public static String clipToWidth(String text, float maxWidth, TextMeasure measure) {
        if (text == null || text.isEmpty() || !(maxWidth > 0f)) {
            return "";
        }
        if (measure == null) {
            throw new NullPointerException("measure");
        }
        if (measure.width(text) <= maxWidth) {
            return text;
        }
        StringBuilder out = new StringBuilder();
        for (int index = 0; index < text.length(); ) {
            int codePoint = text.codePointAt(index);
            out.appendCodePoint(codePoint);
            if (measure.width(out) > maxWidth) {
                out.setLength(out.length() - Character.charCount(codePoint));
                break;
            }
            index += Character.charCount(codePoint);
        }
        return out.toString();
    }

    private static String truncate(String text, float maxWidth, TextMeasure measure, String suffix) {
        StringBuilder candidate = new StringBuilder(text);
        while (true) {
            String line = candidate + suffix;
            if (measure.width(line) <= maxWidth) {
                return line;
            }
            if (candidate.length() == 0) {
                return suffix;
            }
            candidate.setLength(candidate.length() - Character.charCount(candidate.codePointBefore(candidate.length())));
        }
    }

    /**
     * Returns the A–Z grouping initial for directory headings (ASCII letters directly, GB2312 Level-1
     * Han characters via Pinyin initial lookup, otherwise {@code '#'}).
     */
    public static char initialGroup(String text) {
        if (text == null) {
            return '#';
        }
        int idx = 0;
        int len = text.length();
        while (idx < len && Character.isWhitespace(text.codePointAt(idx))) {
            idx += Character.charCount(text.codePointAt(idx));
        }
        if (idx >= len) {
            return '#';
        }
        int cp = text.codePointAt(idx);
        if (cp >= 'A' && cp <= 'Z') {
            return (char) cp;
        }
        if (cp >= 'a' && cp <= 'z') {
            return Character.toUpperCase((char) cp);
        }
        if (Character.UnicodeScript.of(cp) == Character.UnicodeScript.HAN) {
            byte[] bytes = new String(Character.toChars(cp)).getBytes(GBK);
            if (bytes.length == 2) {
                int code = (bytes[0] & 255) * 256 + (bytes[1] & 255);
                if (code >= GB2312_FIRST && code <= GB2312_LAST) {
                    for (int i = PINYIN_BOUNDS.length - 1; i >= 0; i--) {
                        if (code >= PINYIN_BOUNDS[i]) {
                            return PINYIN_LETTERS[i];
                        }
                    }
                }
            }
        }
        return '#';
    }

    private static boolean isCjk(int codePoint) {
        return Character.UnicodeScript.of(codePoint) == Character.UnicodeScript.HAN
                || (codePoint >= CJK_PUNCT_START && codePoint <= CJK_PUNCT_END)
                || (codePoint >= FULLWIDTH_START && codePoint <= FULLWIDTH_END);
    }
}