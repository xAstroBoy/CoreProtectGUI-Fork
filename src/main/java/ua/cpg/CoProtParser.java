package ua.cpg;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class CoProtParser {
    private static final Pattern COLOURS = Pattern.compile("§[0-9a-fk-orA-FK-OR]");
    private static final Pattern CHAT_TIMESTAMP = Pattern.compile("^\\s*\\d{1,2}:\\d{2}(:\\d{2})?\\s+");
    private static final Pattern HEAD_PLACEHOLDER = Pattern.compile("\\[[^\\]]{1,20} head\\]");
    private static final Pattern HEADER = Pattern.compile("^-{3,}\\s*(.+?)\\s*-{3,}\\s*\\(x(-?\\d+)/y(-?\\d+)/z(-?\\d+)\\)\\s*$");
    private static final Pattern HEADER_NO_COORDS = Pattern.compile("^-{3,}\\s*(.+?)\\s*-{3,}\\s*$");
    private static final Pattern LOCATION = Pattern.compile("^\\^\\s*\\(x(-?\\d+)/y(-?\\d+)/z(-?\\d+)(?:/([^)]+))?\\)(?:\\s*\\(a:([^)]+)\\))?(?:\\s*\\[TP])?\\s*$");
    private static final Pattern FOOTER = Pattern.compile("^-{3,}\\s*$");
    private static final int FLAGS = 66;
    private static Pattern page;
    private static Pattern pageAfter;
    private static Pattern entry;
    private static Pattern sign;
    private static List<CoProtParser.VerbFinal> verbFinal;
    private static int builtForRevision = -1;
    private static final Pattern UNREAD_MARKER = Pattern.compile("^\\s*\\[!]\\s*");
    private static final Pattern PAGE_NUMBERS = Pattern.compile("(?<![\\d.])(\\d{1,5})\\s*/\\s*(\\d{1,5})(?![\\d.])");

    private CoProtParser() {
    }

    private static synchronized void rebuildIfStale() {
        int revision = Config.get().revision;
        if (page == null || revision != builtForRevision) {
            builtForRevision = revision;
            page = Pattern.compile("^[^\\p{L}\\p{N}]*(?:" + Vocabulary.pagePattern() + ")\\s+(\\d+)\\s*/\\s*(\\d+).*$", 66);
            pageAfter = Pattern.compile("^[^\\p{L}\\p{N}]*(\\d+)\\s*/\\s*(\\d+)\\s*(?:" + Vocabulary.pageAfterPattern() + ").*$", 66);
            String ago = "(?:" + Vocabulary.agoPattern() + ")";
            String when = "(?:" + ago + "\\s+)?(\\d+(?:[.,]\\d+)?)\\s*(?:(" + Vocabulary.timeUnitPattern() + ")(?![A-Za-z]))(?:\\s*" + ago + ")?";
            entry = Pattern.compile(
                "^"
                    + when
                    + "\\s+([+-])\\s+([^\\s:]+?)\\s+("
                    + Vocabulary.verbPattern()
                    + ")(?:\\s+(?:x(\\d+)\\s+)?([A-Za-z0-9_.:#]+?))?[.。]?(?:\\s*\\(x(\\d+)\\))?\\s*$",
                66
            );
            sign = Pattern.compile("^" + when + "\\s+([+-])\\s+(\\S+?):\\s?(.*?)(?:\\s*\\(x(\\d+)\\))?\\s*$", 66);
            String namedWhen = "(?:"
                + ago
                + "\\s+)?(?<time>\\d+(?:[.,]\\d+)?)\\s*(?<unit>"
                + Vocabulary.timeUnitPattern()
                + ")(?![A-Za-z])(?:\\s*"
                + ago
                + ")?";
            List<CoProtParser.VerbFinal> shapes = new ArrayList<>();

            for (Grammar.Body body : Grammar.bodies()) {
                shapes.add(
                    new CoProtParser.VerbFinal(
                        Pattern.compile("^" + namedWhen + "\\s+(?<sign>[+-])\\s+" + body.regex() + "[.。]?(?:\\s*\\(x(?<repeat>\\d+)\\))?\\s*$", 66),
                        body.counted(),
                        body.targeted()
                    )
                );
            }

            verbFinal = List.copyOf(shapes);
        }
    }

    public static String clean(String raw) {
        String s = COLOURS.matcher(raw).replaceAll("");
        s = HEAD_PLACEHOLDER.matcher(s).replaceAll("");

        for (int i = 0; i < 4; i++) {
            String before = s;
            s = UNREAD_MARKER.matcher(s).replaceAll("");
            s = CHAT_TIMESTAMP.matcher(s).replaceAll("");
            if (s.equals(before)) {
                break;
            }
        }

        return s.strip();
    }

    public static CoProtParser.Header parseHeader(String cleaned) {
        Matcher m = HEADER.matcher(cleaned);
        if (m.matches()) {
            return new CoProtParser.Header(cleanType(m.group(1)), Integer.parseInt(m.group(2)), Integer.parseInt(m.group(3)), Integer.parseInt(m.group(4)));
        }

        Matcher wide = HEADER_NO_COORDS.matcher(cleaned);
        return wide.matches()
                && !wide.group(1).isBlank()
                && !isFooter(cleaned)
                && wide.group(1).toLowerCase(Locale.ROOT).contains(Config.get().headerKeyword.toLowerCase(Locale.ROOT))
            ? new CoProtParser.Header(cleanType(wide.group(1)), 0, 0, 0, false)
            : null;
    }

    public static boolean isBanner(String cleaned) {
        Matcher wide = HEADER_NO_COORDS.matcher(cleaned);
        if (wide.matches() && !isFooter(cleaned) && !HEADER.matcher(cleaned).matches()) {
            String text = wide.group(1).strip();
            return text.indexOf(124) < 0 && text.toLowerCase(Locale.ROOT).contains(Config.get().headerKeyword.toLowerCase(Locale.ROOT));
        } else {
            return false;
        }
    }

    private static String cleanType(String raw) {
        String text = raw.strip();
        int bar = text.lastIndexOf(124);
        if (bar >= 0) {
            text = text.substring(bar + 1).strip();
        }

        return text;
    }

    public static CoProtParser.Location parseLocation(String cleaned) {
        Matcher m = LOCATION.matcher(cleaned);
        return !m.matches()
            ? null
            : new CoProtParser.Location(
                Integer.parseInt(m.group(1)),
                Integer.parseInt(m.group(2)),
                Integer.parseInt(m.group(3)),
                m.group(4) == null ? "" : m.group(4),
                m.group(5) == null ? "" : m.group(5)
            );
    }

    public static boolean isFooter(String cleaned) {
        return FOOTER.matcher(cleaned).matches();
    }

    public static CoProtParser.Page parsePage(String cleaned) {
        rebuildIfStale();
        Matcher m = page.matcher(cleaned);
        if (!m.matches()) {
            m = pageAfter.matcher(cleaned);
            if (!m.matches()) {
                return null;
            }
        }

        return new CoProtParser.Page(Integer.parseInt(m.group(1)), Integer.parseInt(m.group(2)));
    }

    public static CoProtParser.Page parsePageNumbers(String cleaned) {
        Matcher m = PAGE_NUMBERS.matcher(cleaned);
        if (!m.find()) {
            return null;
        }

        int current = Integer.parseInt(m.group(1));
        int total = Integer.parseInt(m.group(2));
        return current >= 1 && total >= 1 && current <= total ? new CoProtParser.Page(current, total) : null;
    }

    public static LogEntry parseEntry(String cleaned) {
        rebuildIfStale();
        Matcher m = entry.matcher(cleaned);
        if (m.matches()) {
            boolean counted = m.group(6) != null;
            return new LogEntry(
                Double.parseDouble(m.group(1).replace(',', '.')),
                Vocabulary.timeUnit(m.group(2)),
                "+".equals(m.group(3)),
                m.group(4),
                Vocabulary.canonical(m.group(5), counted),
                counted ? Integer.parseInt(m.group(6)) : 1,
                m.group(7),
                null,
                m.group(8) == null ? 1 : Integer.parseInt(m.group(8))
            );
        }

        Matcher s = sign.matcher(cleaned);
        if (s.matches()) {
            return new LogEntry(
                Double.parseDouble(s.group(1).replace(',', '.')),
                Vocabulary.timeUnit(s.group(2)),
                "+".equals(s.group(3)),
                s.group(4),
                "sign",
                1,
                null,
                s.group(5),
                s.group(6) == null ? 1 : Integer.parseInt(s.group(6))
            );
        }

        for (CoProtParser.VerbFinal shape : verbFinal) {
            Matcher v = shape.pattern().matcher(cleaned);
            if (v.matches()) {
                String repeat = v.group("repeat");
                return new LogEntry(
                    Double.parseDouble(v.group("time").replace(',', '.')),
                    Vocabulary.timeUnit(v.group("unit")),
                    "+".equals(v.group("sign")),
                    v.group("actor"),
                    Vocabulary.canonical(v.group("verb"), shape.counted()),
                    shape.counted() ? Integer.parseInt(v.group("count")) : 1,
                    shape.targeted() ? v.group("target") : null,
                    null,
                    repeat == null ? 1 : Integer.parseInt(repeat)
                );
            }
        }

        return null;
    }

    public static boolean isStatusLine(String cleaned) {
        for (String prefix : Config.get().statusPrefixes) {
            if (!prefix.isBlank() && cleaned.startsWith(prefix)) {
                return true;
            }
        }

        return false;
    }

    public static String statusBody(String cleaned) {
        for (String prefix : Config.get().statusPrefixes) {
            if (!prefix.isBlank() && cleaned.startsWith(prefix)) {
                return cleaned.substring(prefix.length()).strip();
            }
        }

        return cleaned;
    }

    public record Header(String type, int x, int y, int z, boolean located) {
        public Header(String type, int x, int y, int z) {
            this(type, x, y, z, true);
        }
    }

    public record Location(int x, int y, int z, String world, String action) {
        @Override
        public String toString() {
            return this.x + ", " + this.y + ", " + this.z;
        }
    }

    public record Page(int current, int total) {
    }

    private record VerbFinal(Pattern pattern, boolean counted, boolean targeted) {
    }
}
