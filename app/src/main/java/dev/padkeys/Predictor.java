package dev.padkeys;

import android.content.Context;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Word completion, simple typo correction and next-word prediction.
 * Uses a bundled list of common words (assets/words.txt, roughly most common first)
 * plus the words and word pairs the user actually types, kept in files/learned.txt.
 */
final class Predictor {

    private static final String LEARNED_FILE = "learned.txt";
    private static final int MAX_BIGRAM_PREVS = 3000;

    private final File learnedFile;
    /** lowercase -> how the word should be shown ("i" -> "I"). */
    private final HashMap<String, String> display = new HashMap<>();
    /** lowercase -> 0..100, higher = more common. */
    private final HashMap<String, Double> base = new HashMap<>();
    /** Dictionary words in alphabetical order, for prefix lookups. */
    private String[] sorted = new String[0];
    private final HashMap<String, Integer> learned = new HashMap<>();
    private final HashMap<String, HashMap<String, Integer>> bigrams = new HashMap<>();
    private boolean dirty;

    Predictor(Context context) {
        learnedFile = new File(context.getFilesDir(), LEARNED_FILE);
        loadDictionary(context);
        loadLearned();
    }

    // ---------------------------------------------------------------- suggestions

    /** Up to three suggestions, best first. {@code prefix} is the partly typed word ("" after a space). */
    List<String> suggest(String prevWord, String prefix) {
        String p = prefix.toLowerCase(Locale.ROOT);
        String prev = prevWord == null ? null : prevWord.toLowerCase(Locale.ROOT);
        HashMap<String, Integer> next = prev == null ? null : bigrams.get(prev);
        HashMap<String, Double> scores = new HashMap<>();

        if (p.isEmpty()) {
            // Next-word prediction: only from what the user has typed before.
            if (next != null) {
                for (Map.Entry<String, Integer> e : next.entrySet()) {
                    scores.put(e.getKey(), 1000.0 + 100.0 * e.getValue() + score(e.getKey()));
                }
            }
        } else {
            // Dictionary words with this prefix: a binary search in the sorted list, not a full scan.
            int from = Arrays.binarySearch(sorted, p);
            if (from < 0) from = -from - 1;
            for (int i = from; i < sorted.length && sorted[i].startsWith(p); i++) {
                String w = sorted[i];
                double s = score(w);
                if (next != null && next.containsKey(w)) s += 200.0 * next.get(w);
                if (w.length() == p.length()) s += 5; // the exact word, if it is one
                scores.put(w, s);
            }
            for (String w : learned.keySet()) {
                if (!base.containsKey(w) && w.startsWith(p) && knownEnough(w)) {
                    double s = score(w);
                    if (next != null && next.containsKey(w)) s += 200.0 * next.get(w);
                    scores.put(w, s);
                }
            }
            // A few typo fixes when completions are thin.
            if (scores.size() < 3 && p.length() >= 2) {
                for (String w : candidates()) {
                    if (!scores.containsKey(w) && knownEnough(w) && withinOneEdit(p, w)) {
                        scores.put(w, score(w) * 0.5);
                    }
                }
            }
        }

        ArrayList<Map.Entry<String, Double>> ranked = new ArrayList<>(scores.entrySet());
        Collections.sort(ranked, (a, b) -> Double.compare(b.getValue(), a.getValue()));
        ArrayList<String> out = new ArrayList<>();
        for (int i = 0; i < ranked.size() && out.size() < 3; i++) {
            out.add(matchCase(show(ranked.get(i).getKey()), prefix));
        }
        return out;
    }

    /** Remember that {@code word} was typed, after {@code prevWord} (may be null). */
    void learn(String prevWord, String word) {
        if (word == null || word.isEmpty() || !isWordText(word)) return;
        String w = word.toLowerCase(Locale.ROOT);
        Integer c = learned.get(w);
        learned.put(w, c == null ? 1 : c + 1);
        if (prevWord != null && !prevWord.isEmpty()) {
            String pv = prevWord.toLowerCase(Locale.ROOT);
            HashMap<String, Integer> m = bigrams.get(pv);
            if (m == null) {
                if (bigrams.size() >= MAX_BIGRAM_PREVS) bigrams.clear(); // crude cap, keeps the file small
                m = new HashMap<>();
                bigrams.put(pv, m);
            }
            Integer bc = m.get(w);
            m.put(w, bc == null ? 1 : bc + 1);
        }
        if (!display.containsKey(w) && !w.equals(word)) display.put(w, word);
        dirty = true;
    }

    void clearLearned() {
        learned.clear();
        bigrams.clear();
        learnedFile.delete();
        dirty = false;
    }

    // ---------------------------------------------------------------- scoring helpers

    private Iterable<String> candidates() {
        ArrayList<String> all = new ArrayList<>(base.keySet());
        for (String w : learned.keySet()) if (!base.containsKey(w)) all.add(w);
        return all;
    }

    private double score(String w) {
        Double b = base.get(w);
        Integer l = learned.get(w);
        return (b == null ? 0 : b) + (l == null ? 0 : Math.min(l, 20) * 30.0);
    }

    /** Words not in the dictionary must be typed twice before they're suggested (keeps typos out). */
    private boolean knownEnough(String w) {
        if (base.containsKey(w)) return true;
        Integer l = learned.get(w);
        return l != null && l >= 2;
    }

    private String show(String lower) {
        String d = display.get(lower);
        return d == null ? lower : d;
    }

    private static String matchCase(String word, String typed) {
        if (typed.isEmpty() || word.isEmpty()) return word;
        boolean firstUpper = Character.isUpperCase(typed.charAt(0));
        boolean allUpper = typed.length() > 1 && typed.equals(typed.toUpperCase(Locale.ROOT))
                && !typed.equals(typed.toLowerCase(Locale.ROOT));
        if (allUpper) return word.toUpperCase(Locale.ROOT);
        if (firstUpper) return Character.toUpperCase(word.charAt(0)) + word.substring(1);
        return word;
    }

    static boolean isWordChar(char c) {
        return Character.isLetter(c) || c == '\'';
    }

    private static boolean isWordText(String s) {
        for (int i = 0; i < s.length(); i++) if (!isWordChar(s.charAt(i))) return false;
        return true;
    }

    /** True if a and b differ by exactly one insert, delete or substitution. */
    private static boolean withinOneEdit(String a, String b) {
        int la = a.length(), lb = b.length();
        if (Math.abs(la - lb) > 1 || a.equals(b)) return false;
        int i = 0, j = 0, edits = 0;
        while (i < la && j < lb) {
            if (a.charAt(i) == b.charAt(j)) {
                i++;
                j++;
                continue;
            }
            if (++edits > 1) return false;
            if (la > lb) i++;
            else if (lb > la) j++;
            else {
                i++;
                j++;
            }
        }
        return edits + (la - i) + (lb - j) <= 1;
    }

    // ---------------------------------------------------------------- storage

    private void loadDictionary(Context context) {
        ArrayList<String> words = new ArrayList<>();
        try (BufferedReader r = new BufferedReader(new InputStreamReader(
                context.getAssets().open("words.txt"), StandardCharsets.UTF_8))) {
            String line;
            while ((line = r.readLine()) != null) {
                if (line.startsWith("#")) continue;
                for (String w : line.trim().split("\\s+")) {
                    if (w.isEmpty()) continue;
                    String lower = w.toLowerCase(Locale.ROOT);
                    // A later capitalised spelling ("I", "I'm") still sets how the word is shown.
                    if (!w.equals(lower)) display.put(lower, w);
                    if (base.containsKey(lower)) continue;
                    base.put(lower, 0.0);
                    words.add(lower);
                }
            }
        } catch (Exception ignored) {
            // No dictionary: predictions still come from learned words.
        }
        int n = words.size();
        for (int i = 0; i < n; i++) base.put(words.get(i), 100.0 * (n - i) / n);
        sorted = words.toArray(new String[0]);
        Arrays.sort(sorted);
    }

    private void loadLearned() {
        if (!learnedFile.exists()) return;
        try (BufferedReader r = new BufferedReader(new InputStreamReader(
                new java.io.FileInputStream(learnedFile), StandardCharsets.UTF_8))) {
            String line;
            while ((line = r.readLine()) != null) {
                String[] f = line.split("\t");
                if (f.length == 3 && f[0].equals("u")) {
                    learned.put(f[1], Integer.parseInt(f[2]));
                } else if (f.length == 4 && f[0].equals("b")) {
                    HashMap<String, Integer> m = bigrams.get(f[1]);
                    if (m == null) {
                        m = new HashMap<>();
                        bigrams.put(f[1], m);
                    }
                    m.put(f[2], Integer.parseInt(f[3]));
                }
            }
        } catch (Exception ignored) {
            // Corrupt file: start fresh.
        }
    }

    void saveIfDirty() {
        if (!dirty) return;
        try (Writer w = new OutputStreamWriter(new FileOutputStream(learnedFile), StandardCharsets.UTF_8)) {
            for (Map.Entry<String, Integer> e : learned.entrySet()) {
                w.write("u\t" + e.getKey() + "\t" + e.getValue() + "\n");
            }
            for (Map.Entry<String, HashMap<String, Integer>> e : bigrams.entrySet()) {
                for (Map.Entry<String, Integer> n : e.getValue().entrySet()) {
                    w.write("b\t" + e.getKey() + "\t" + n.getKey() + "\t" + n.getValue() + "\n");
                }
            }
            dirty = false;
        } catch (Exception ignored) {
            // Try again next time.
        }
    }
}
