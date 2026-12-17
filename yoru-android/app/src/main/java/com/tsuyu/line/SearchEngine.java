package com.tsuyu.line;

import java.util.*;
import java.util.regex.*;

public final class SearchEngine {
    private static final String EN_CHARS = "`~qwertyuiop[]asdfghjkl;'zxcvbnm,./QWERTYUIOP{}ASDFGHJKL:\"ZXCVBNM<>?";
    private static final String RU_CHARS = "ёЁйцукенгшщзхъфывапролджэячсмитьбю.ЙЦУКЕНГШЩЗХЪФЫВАПРОЛДЖЭЯЧСМИТЬБЮ,";

    private static final String[][] LAT_TO_CYR = {
        {"shch", "щ"}, {"sch", "щ"}, {"yo", "ё"}, {"zh", "ж"}, {"ts", "ц"}, {"ch", "ч"},
        {"sh", "ш"}, {"yu", "ю"}, {"ya", "я"}, {"ye", "е"}, {"je", "е"}, {"ee", "и"},
        {"ea", "и"}, {"oo", "у"}, {"kh", "х"}, {"th", "т"}, {"ph", "ф"},
        {"a", "а"}, {"b", "б"}, {"v", "в"}, {"w", "в"}, {"g", "г"}, {"d", "д"},
        {"e", "е"}, {"z", "з"}, {"i", "и"}, {"j", "й"}, {"k", "к"}, {"l", "л"},
        {"m", "м"}, {"n", "н"}, {"o", "о"}, {"p", "п"}, {"r", "р"}, {"s", "с"},
        {"t", "т"}, {"u", "у"}, {"f", "ф"}, {"h", "х"}, {"c", "к"}, {"y", "и"},
        {"x", "кс"}, {"q", "к"}
    };

    private static final String[][] CYR_TO_LAT = {
        {"щ", "shch"}, {"ш", "sh"}, {"ч", "ch"}, {"ц", "ts"}, {"ж", "zh"},
        {"ю", "yu"}, {"я", "ya"}, {"ё", "yo"}, {"х", "kh"},
        {"а", "a"}, {"б", "b"}, {"в", "v"}, {"г", "g"}, {"д", "d"}, {"е", "e"},
        {"з", "z"}, {"и", "i"}, {"й", "y"}, {"к", "k"}, {"л", "l"}, {"м", "m"},
        {"н", "n"}, {"о", "o"}, {"п", "p"}, {"р", "r"}, {"с", "s"}, {"т", "t"},
        {"у", "u"}, {"ф", "f"}, {"ы", "y"}, {"э", "e"}, {"ъ", ""}, {"ь", ""}
    };

    public static final class ParsedQuery {
        public final String raw;
        public final String clean;
        public final String cleanQuery;
        public final int targetYear;
        public final int year;
        public final int targetSeason;
        public final int season;

        public ParsedQuery(String raw, String clean, int targetYear, int targetSeason) {
            this.raw = raw != null ? raw : "";
            this.clean = clean != null ? clean.trim() : "";
            this.cleanQuery = this.clean;
            this.targetYear = targetYear;
            this.year = targetYear;
            this.targetSeason = targetSeason;
            this.season = targetSeason;
        }

        public boolean hasFilters() {
            return targetYear > 0 || targetSeason > 0;
        }
    }

    private static final Pattern YEAR_PATTERN = Pattern.compile("\\b(19[7-9]\\d|20[0-3]\\d)(?:\\s*(?:год[а-я]*|г\\.?))?\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern SEASON_PREFIX_PATTERN = Pattern.compile("\\b(?:сезон[а-я]*|season|сез|s)\\s*(\\d+)\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern SEASON_SUFFIX_PATTERN = Pattern.compile("\\b(\\d+)\\s*(?:й|ой|ий|ый|-й|-ый)?\\s*(?:сезон[а-я]*|season|сез|s)\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern PART_PATTERN = Pattern.compile("\\b(\\d+)\\s*(?:часть|ч|part|pt)\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern TRAILING_NUM_PATTERN = Pattern.compile("(?:\\s+|^)([1-9]|10|i{1,3}|iv|v|vi|vii|viii|ix|x)$", Pattern.CASE_INSENSITIVE);

    public static ParsedQuery parseQuery(String raw) {
        if (raw == null) return new ParsedQuery("", "", 0, 0);
        String s = raw.trim();
        if (s.isEmpty()) return new ParsedQuery("", "", 0, 0);

        int year = 0;
        int season = 0;

        // 1. Extract 4-digit Year
        Matcher ym = YEAR_PATTERN.matcher(s);
        if (ym.find()) {
            try {
                int parsed = Integer.parseInt(ym.group(1));
                if (parsed >= 1970 && parsed <= 2035) {
                    year = parsed;
                    s = ym.replaceFirst(" ").trim().replaceAll("\\s+", " ");
                }
            } catch (Exception ignored) {}
        }

        // 2. Extract Season ("3 сезон", "сезон 3", "season 3", "3rd season")
        Matcher sm1 = SEASON_PREFIX_PATTERN.matcher(s);
        if (sm1.find()) {
            try {
                season = Integer.parseInt(sm1.group(1));
                s = sm1.replaceFirst(" ").trim().replaceAll("\\s+", " ");
            } catch (Exception ignored) {}
        } else {
            Matcher sm2 = SEASON_SUFFIX_PATTERN.matcher(s);
            if (sm2.find()) {
                try {
                    season = Integer.parseInt(sm2.group(1));
                    s = sm2.replaceFirst(" ").trim().replaceAll("\\s+", " ");
                } catch (Exception ignored) {}
            }
        }

        if (season == 0) {
            Matcher pm = PART_PATTERN.matcher(s);
            if (pm.find()) {
                try {
                    season = Integer.parseInt(pm.group(1));
                    s = pm.replaceFirst(" ").trim().replaceAll("\\s+", " ");
                } catch (Exception ignored) {}
            }
        }

        // 3. Trailing number (e.g. "мастера меча онлайн 3", "магическая битва 2")
        if (season == 0) {
            Matcher tm = TRAILING_NUM_PATTERN.matcher(s);
            if (tm.find()) {
                String val = tm.group(1).toLowerCase(Locale.ROOT);
                int parsedSeason = parseRomanOrDecimal(val);
                if (parsedSeason > 0 && parsedSeason <= 10) {
                    // Check if the remaining title has enough substance (at least 3 characters)
                    String rem = s.substring(0, tm.start()).trim();
                    if (rem.length() >= 3) {
                        season = parsedSeason;
                        s = rem;
                    }
                }
            }
        }

        return new ParsedQuery(raw, s.replaceAll("\\s+", " ").trim(), year, season);
    }

    private static int parseRomanOrDecimal(String str) {
        if (str == null || str.isEmpty()) return 0;
        try {
            return Integer.parseInt(str);
        } catch (Exception ignored) {}
        switch (str.toLowerCase(Locale.ROOT)) {
            case "i": return 1;
            case "ii": return 2;
            case "iii": return 3;
            case "iv": return 4;
            case "v": return 5;
            case "vi": return 6;
            case "vii": return 7;
            case "viii": return 8;
            case "ix": return 9;
            case "x": return 10;
            default: return 0;
        }
    }

    private static String roman(int n) {
        switch (n) {
            case 1: return "i";
            case 2: return "ii";
            case 3: return "iii";
            case 4: return "iv";
            case 5: return "v";
            case 6: return "vi";
            case 7: return "vii";
            case 8: return "viii";
            case 9: return "ix";
            case 10: return "x";
            default: return "";
        }
    }

    public static String layoutSwitch(String input) {
        if (input == null || input.isEmpty()) return "";
        boolean hasLatin = false, hasCyrillic = false;
        for (int i = 0; i < input.length(); i++) {
            char c = input.charAt(i);
            if ((c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z')) hasLatin = true;
            else if ((c >= 'а' && c <= 'я') || (c >= 'А' && c <= 'Я') || c == 'ё' || c == 'Ё') hasCyrillic = true;
        }
        StringBuilder sb = new StringBuilder(input.length());
        if (hasLatin && !hasCyrillic) {
            for (int i = 0; i < input.length(); i++) {
                char c = input.charAt(i);
                int idx = EN_CHARS.indexOf(c);
                sb.append(idx >= 0 ? RU_CHARS.charAt(idx) : c);
            }
            return sb.toString();
        } else if (hasCyrillic && !hasLatin) {
            for (int i = 0; i < input.length(); i++) {
                char c = input.charAt(i);
                int idx = RU_CHARS.indexOf(c);
                sb.append(idx >= 0 ? EN_CHARS.charAt(idx) : c);
            }
            return sb.toString();
        }
        return input;
    }

    public static boolean isCyrillic(String input) {
        if (input == null) return false;
        for (int i = 0; i < input.length(); i++) {
            char c = input.charAt(i);
            if ((c >= 'а' && c <= 'я') || (c >= 'А' && c <= 'Я') || c == 'ё' || c == 'Ё') return true;
        }
        return false;
    }

    public static boolean isLatin(String input) {
        if (input == null) return false;
        for (int i = 0; i < input.length(); i++) {
            char c = input.charAt(i);
            if ((c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z')) return true;
        }
        return false;
    }

    public static String latinToCyrillic(String input) {
        if (input == null || input.isEmpty()) return "";
        String s = input.toLowerCase(Locale.ROOT);
        for (String[] pair : LAT_TO_CYR) {
            s = s.replace(pair[0], pair[1]);
        }
        return s;
    }

    public static String cyrillicToLatin(String input) {
        if (input == null || input.isEmpty()) return "";
        String s = input.toLowerCase(Locale.ROOT);
        for (String[] pair : CYR_TO_LAT) {
            s = s.replace(pair[0], pair[1]);
        }
        return s;
    }

    public static String normalize(String text) {
        if (text == null) return "";
        return text.toLowerCase(Locale.ROOT)
                .replace('ё', 'е')
                .replaceAll("[^\\p{L}\\p{N}]+", " ")
                .trim();
    }

    public static int levenshtein(String s1, String s2) {
        if (s1 == null) s1 = "";
        if (s2 == null) s2 = "";
        int len1 = s1.length();
        int len2 = s2.length();
        if (Math.abs(len1 - len2) > 2) return 99;
        int[] prev = new int[len2 + 1];
        int[] curr = new int[len2 + 1];
        for (int j = 0; j <= len2; j++) prev[j] = j;
        for (int i = 1; i <= len1; i++) {
            curr[0] = i;
            char c1 = s1.charAt(i - 1);
            for (int j = 1; j <= len2; j++) {
                char c2 = s2.charAt(j - 1);
                int cost = (c1 == c2 || (c1 == 'е' && c2 == 'ё') || (c1 == 'ё' && c2 == 'е')) ? 0 : 1;
                curr[j] = Math.min(Math.min(curr[j - 1] + 1, prev[j] + 1), prev[j - 1] + cost);
            }
            int[] temp = prev;
            prev = curr;
            curr = temp;
        }
        return prev[len2];
    }

    public static boolean tokenMatches(String[] queryTokens, String[] targetTokens) {
        if (queryTokens == null || queryTokens.length == 0) return true;
        if (targetTokens == null || targetTokens.length == 0) return false;
        for (String qw : queryTokens) {
            if (qw.isEmpty()) continue;
            boolean hit = false;
            for (String tw : targetTokens) {
                if (tw.equals(qw) || tw.startsWith(qw)) {
                    hit = true;
                    break;
                }
                if (qw.length() >= 4 && levenshtein(qw, tw) <= 1) {
                    hit = true;
                    break;
                }
                if (qw.length() >= 7 && levenshtein(qw, tw) <= 2) {
                    hit = true;
                    break;
                }
            }
            if (!hit) return false;
        }
        return true;
    }

    public static int matchScore(Anime a, String rawQuery) {
        if (a == null || rawQuery == null) return 0;
        ParsedQuery parsed = parseQuery(rawQuery);
        String baseNeedle = parsed.clean.isEmpty() ? rawQuery : parsed.clean;
        String q = normalize(baseNeedle);
        if (q.isEmpty() && !parsed.hasFilters()) return 100;

        String title = normalize(a.title);
        String orig = normalize(a.original);
        String alias = normalize(a.alias);
        String all = title + " " + orig + " " + alias;

        int score = 0;

        if (!q.isEmpty()) {
            // Exact match
            if (title.equals(q) || orig.equals(q)) score += 12000;
            else if (title.startsWith(q) || orig.startsWith(q)) score += 8000;
            else if (all.contains(q)) score += 5000;

            // Word tokens
            String[] qWords = q.split("\\s+");
            String[] tWords = all.split("\\s+");
            if (score == 0 && tokenMatches(qWords, tWords)) {
                score += 3500;
            }

            // Layout switch check
            String alt = normalize(layoutSwitch(baseNeedle));
            if (score == 0 && !alt.isEmpty() && !alt.equals(q)) {
                if (title.equals(alt) || orig.equals(alt)) score += 9000;
                else if (title.startsWith(alt) || orig.startsWith(alt)) score += 6000;
                else if (all.contains(alt)) score += 4000;
                else {
                    String[] altWords = alt.split("\\s+");
                    if (tokenMatches(altWords, tWords)) score += 3000;
                }
            }

            // Transliteration check
            if (score == 0) {
                String tr = isCyrillic(baseNeedle) ? cyrillicToLatin(baseNeedle) : latinToCyrillic(baseNeedle);
                tr = normalize(tr);
                if (!tr.isEmpty() && !tr.equals(q) && !tr.equals(alt)) {
                    if (title.contains(tr) || orig.contains(tr)) score += 3500;
                    else {
                        String[] trWords = tr.split("\\s+");
                        if (tokenMatches(trWords, tWords)) score += 2500;
                    }
                }
            }
        } else {
            // Only filters specified (e.g. year or season)
            score = 1000;
        }

        // If no match was found for the title tokens, do not boost
        if (score == 0 && !q.isEmpty()) return 0;

        // --- SMART YEAR RECOGNITION ---
        if (parsed.targetYear > 0) {
            if (a.year == parsed.targetYear) {
                score += 90000; // Direct hit on requested year
            } else if (Math.abs(a.year - parsed.targetYear) == 1) {
                score += 35000; // Close hit (seasons spanning winter/spring)
            } else if (a.year > 0) {
                score -= 15000; // Penalty for wrong year
            }
        }

        // --- SMART SEASON RECOGNITION ---
        if (parsed.targetSeason > 0) {
            int sNum = parsed.targetSeason;
            String rom = roman(sNum);
            boolean seasonMatched = false;

            // Direct season keyword matching in title or orig
            String checkText = " " + all + " ";
            if (checkText.contains(" " + sNum + " сезон") || checkText.contains(" сезон " + sNum)
                    || checkText.contains(" season " + sNum) || checkText.contains(" " + sNum + "nd season")
                    || checkText.contains(" " + sNum + "rd season") || checkText.contains(" " + sNum + "th season")
                    || checkText.contains(" part " + sNum) || checkText.contains(" часть " + sNum)) {
                seasonMatched = true;
            } else if (!rom.isEmpty() && (checkText.contains(" " + rom + " ") || all.endsWith(" " + rom))) {
                seasonMatched = true;
            } else if (checkText.contains(" " + sNum + " ") || all.endsWith(" " + sNum)) {
                seasonMatched = true;
            }

            // Sword Art Online franchise specific canonical intelligence
            if (all.contains("sword art online") || all.contains("мастера меча онлайн")) {
                if (sNum == 3 && (all.contains("алисизац") || all.contains("alicization"))) {
                    seasonMatched = true;
                } else if (sNum == 2 && (all.contains("ii") || all.contains(" 2") || a.year == 2014)) {
                    seasonMatched = true;
                } else if (sNum == 1 && (!all.contains("ii") && !all.contains("alicization") && !all.contains("алисизац") && (a.year == 2012 || !all.contains(" 2")))) {
                    seasonMatched = true;
                }
            }

            // Attack on Titan specific
            if (all.contains("атака титанов") || all.contains("shingeki no kyojin") || all.contains("attack on titan")) {
                if (sNum == 4 && (all.contains("финал") || all.contains("final"))) seasonMatched = true;
            }

            // Demon Slayer specific
            if (all.contains("клинок рассекающий демонов") || all.contains("kimetsu no yaiba")) {
                if (sNum == 2 && (all.contains("квартал") || all.contains("поезд") || all.contains("yuukaku"))) seasonMatched = true;
                if (sNum == 3 && (all.contains("деревня") || all.contains("кузнецов") || all.contains("katanakaji"))) seasonMatched = true;
                if (sNum == 4 && (all.contains("тренировка") || all.contains("hashira"))) seasonMatched = true;
            }

            // Jujutsu Kaisen specific
            if (all.contains("магическая битва") || all.contains("jujutsu kaisen")) {
                if (sNum == 2 && (all.contains("сибуя") || all.contains(" 2") || a.year == 2023)) seasonMatched = true;
            }

            // Bleach specific
            if (all.contains("блич") || all.contains("bleach")) {
                if (sNum == 2 && (all.contains("тысячелетняя") || all.contains("thousand year"))) seasonMatched = true;
            }

            if (seasonMatched) {
                score += 95000;
            } else {
                score -= 10000;
            }
        }

        // --- FRESHNESS BOOST ("по свежести, то есть сначала самое новое") ---
        if (parsed.targetYear == 0) {
            // When no specific year is demanded, prefer newest releases
            if (a.year > 0) {
                score += (a.year - 1970) * 80; // 2026 gets +4480, 2024 gets +4320, 2010 gets +3200
            }
            if (a.ongoing()) {
                score += 1500; // On-air currently = brand new
            }
            if (a.episodesAired > 0) {
                score += Math.min(400, a.episodesAired * 10);
            }
            if (a.score > 0) {
                score += (int) (a.score * 30);
            }
        }

        return Math.max(1, score);
    }

    public static boolean matches(Anime a, String rawQuery) {
        return matchScore(a, rawQuery) > 0;
    }
}
