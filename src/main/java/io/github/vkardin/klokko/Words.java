package io.github.vkardin.klokko;

import java.util.Locale;

/** Spells the time out in words (Russian, Ukrainian, English). */
final class Words {
    private static final String[] RU = {"ноль", "один", "два", "три", "четыре", "пять", "шесть", "семь", "восемь",
            "девять", "десять", "одиннадцать", "двенадцать", "тринадцать", "четырнадцать", "пятнадцать",
            "шестнадцать", "семнадцать", "восемнадцать", "девятнадцать"};
    private static final String[] RU_T = {"", "", "двадцать", "тридцать", "сорок", "пятьдесят"};
    private static final String[] UK = {"нуль", "один", "два", "три", "чотири", "п'ять", "шість", "сім", "вісім",
            "дев'ять", "десять", "одинадцять", "дванадцять", "тринадцять", "чотирнадцять", "п'ятнадцять",
            "шістнадцять", "сімнадцять", "вісімнадцять", "дев'ятнадцять"};
    private static final String[] UK_T = {"", "", "двадцять", "тридцять", "сорок", "п'ятдесят"};
    private static final String[] EN = {"zero", "one", "two", "three", "four", "five", "six", "seven", "eight",
            "nine", "ten", "eleven", "twelve", "thirteen", "fourteen", "fifteen", "sixteen", "seventeen",
            "eighteen", "nineteen"};
    private static final String[] EN_T = {"", "", "twenty", "thirty", "forty", "fifty"};

    /** Returns lines: hours, then minutes. */
    static String[] time(Locale l, int hour, int minute) {
        String lang = l.getLanguage();
        boolean uk = "uk".equals(lang);
        boolean ru = "ru".equals(lang) || "be".equals(lang);
        boolean en = !uk && !ru;
        String h = number(hour, uk, ru, false);
        String m;
        if (minute == 0) {
            m = uk ? "рівно" : ru ? "ровно" : "o'clock";
        } else if (minute < 10) {
            m = (uk ? "нуль " : ru ? "ноль " : "oh ") + number(minute, uk, ru, true);
        } else {
            m = number(minute, uk, ru, true);
        }
        if (en) return new String[]{h, m};
        return new String[]{h, m};
    }

    private static String number(int n, boolean uk, boolean ru, boolean feminine) {
        String[] ones = uk ? UK : ru ? RU : EN;
        String[] tens = uk ? UK_T : ru ? RU_T : EN_T;
        if (n < 20) return fem(ones[n], n, uk, ru, feminine);
        String t = tens[n / 10];
        int o = n % 10;
        if (o == 0) return t;
        String sep = (!uk && !ru) ? "-" : " ";
        return t + sep + fem(ones[o], o, uk, ru, feminine);
    }

    private static String fem(String w, int n, boolean uk, boolean ru, boolean feminine) {
        if (!feminine) return w;
        if (n == 1) return uk ? "одна" : ru ? "одна" : w;
        if (n == 2) return uk ? "дві" : ru ? "две" : w;
        return w;
    }

    private Words() {}
}
