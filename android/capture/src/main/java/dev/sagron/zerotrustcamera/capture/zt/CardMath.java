package dev.sagron.zerotrustcamera.capture.zt;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads a business card from its scanned text (see DocScanActivity's text dialog): name, job,
 * company, phones, emails and website, by plain rules, on the phone. Free of Android so the JVM
 * tests can pin it. Anything it can't place is left out; the contacts app shows the rest to fix.
 */
public final class CardMath {
    private CardMath() {}

    public static final class Card {
        public String name;
        public String title;
        public String company;
        public final List<String> phones = new ArrayList<>();
        public final List<String> emails = new ArrayList<>();
        public String website;

        /** Whether this looks like a card at all: a way to reach someone. */
        public boolean isCard() {
            return !phones.isEmpty() || !emails.isEmpty();
        }
    }

    private static final Pattern EMAIL = Pattern.compile("[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}");
    private static final Pattern PHONE = Pattern.compile("\\+?\\(?\\d[\\d ()./-]{5,}\\d");
    private static final Pattern WEB = Pattern.compile(
        "(?i)\\b((?:https?://)?(?:www\\.)?[a-z0-9-]+(?:\\.[a-z0-9-]+)*\\.(?:com|net|org|io|co|il|uk|de|fr|bz|me|app|dev|info|biz)(?:\\.[a-z]{2})?(?:/\\S*)?)\\b");
    private static final String[] COMPANY_WORDS = {
        "ltd", "inc", "llc", "gmbh", "corp", "company", "co.", "group", "technologies", "solutions",
        "בע\"מ", "בעמ", "בע״מ", "חברה",
    };
    private static final String[] TITLE_WORDS = {
        "ceo", "cto", "cfo", "coo", "founder", "manager", "director", "engineer", "developer", "designer",
        "consultant", "sales", "head of", "vp", "president", "owner", "partner", "lawyer", "attorney",
        "doctor", "dr.", "advisor", "specialist", "officer", "agent", "architect",
        "מנכ\"ל", "מנכ״ל", "מנהל", "מנהלת", "מהנדס", "מהנדסת", "יועץ", "יועצת", "עו\"ד", "עו״ד", "סמנכ\"ל", "בעלים", "מפתח", "מעצב",
    };
    private static final String[] LABELS = {
        "tel", "phone", "mobile", "mob", "cell", "fax", "office", "email", "e-mail", "mail", "web",
        "טל", "טלפון", "נייד", "פקס", "דוא\"ל", "מייל",
    };

    public static Card parse(String text) {
        Card c = new Card();
        if (text == null) return c;
        List<String> rest = new ArrayList<>();
        for (String raw : text.split("\\r?\\n")) {
            String line = raw.trim();
            if (line.isEmpty()) continue;
            boolean used = false;
            Matcher em = EMAIL.matcher(line);
            while (em.find()) {
                if (!c.emails.contains(em.group())) c.emails.add(em.group());
                used = true;
            }
            String noEmail = EMAIL.matcher(line).replaceAll(" ");
            boolean fax = lower(line).contains("fax") || line.contains("פקס");
            Matcher ph = PHONE.matcher(noEmail);
            while (ph.find()) {
                String p = ph.group().trim();
                int digits = p.replaceAll("\\D", "").length();
                if (digits >= 7 && digits <= 15) {
                    if (!fax && !c.phones.contains(p)) c.phones.add(p);
                    used = true;
                }
            }
            if (!used && c.website == null) {
                Matcher w = WEB.matcher(noEmail);
                if (w.find()) {
                    c.website = w.group(1);
                    used = true;
                }
            }
            if (!used) rest.add(stripLabel(line));
        }
        for (String line : rest) {
            String l = lower(line);
            if (c.company == null && containsAny(l, COMPANY_WORDS)) c.company = line;
            else if (c.title == null && containsAny(l, TITLE_WORDS)) c.title = line;
        }
        for (String line : rest) {
            if (line.equals(c.company) || line.equals(c.title)) continue;
            if (looksLikeName(line)) {
                c.name = line;
                break;
            }
        }
        if (c.company == null) {
            for (String line : rest) {
                if (line.equals(c.name) || line.equals(c.title)) continue;
                if (line.length() >= 2 && line.length() <= 40 && !line.matches(".*\\d.*")) {
                    c.company = line;
                    break;
                }
            }
        }
        return c;
    }

    /** Two to four words of letters (any script), dots, hyphens or apostrophes, and no digits. */
    static boolean looksLikeName(String line) {
        String[] words = line.trim().split("\\s+");
        if (words.length < 2 || words.length > 4 || line.length() > 40) return false;
        for (String w : words) {
            if (!w.matches("[\\p{L}][\\p{L}.'’׳-]*")) return false;
        }
        return true;
    }

    private static String stripLabel(String line) {
        String l = lower(line);
        for (String label : LABELS) {
            if (l.startsWith(label)) {
                String after = line.substring(label.length()).replaceFirst("^[\\s.:'\"-]+", "");
                if (!after.isEmpty()) return after;
            }
        }
        return line;
    }

    private static boolean containsAny(String lowered, String[] words) {
        for (String w : words) if (lowered.contains(w)) return true;
        return false;
    }

    private static String lower(String s) {
        return s.toLowerCase(Locale.ROOT);
    }
}
