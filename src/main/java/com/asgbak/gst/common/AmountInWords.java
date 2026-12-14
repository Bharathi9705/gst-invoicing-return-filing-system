package com.asgbak.gst.common;

import java.math.BigDecimal;
import java.math.RoundingMode;

/** Rupees in words using the Indian system (Thousand, Lakh, Crore). */
public final class AmountInWords {
    private static final String[] ONES = {"", "One", "Two", "Three", "Four", "Five", "Six", "Seven", "Eight",
        "Nine", "Ten", "Eleven", "Twelve", "Thirteen", "Fourteen", "Fifteen", "Sixteen", "Seventeen",
        "Eighteen", "Nineteen"};
    private static final String[] TENS = {"", "", "Twenty", "Thirty", "Forty", "Fifty", "Sixty", "Seventy",
        "Eighty", "Ninety"};

    private AmountInWords() {
    }

    private static String two(long n) {
        if (n < 20) {
            return ONES[(int) n];
        }
        return TENS[(int) (n / 10)] + (n % 10 != 0 ? " " + ONES[(int) (n % 10)] : "");
    }

    private static String three(long n) {
        long h = n / 100;
        long r = n % 100;
        String out = h > 0 ? ONES[(int) h] + " Hundred" : "";
        if (r > 0) {
            out += (out.isEmpty() ? "" : " ") + two(r);
        }
        return out;
    }

    static String intWords(long n) {
        if (n == 0) {
            return "Zero";
        }
        StringBuilder sb = new StringBuilder();
        long crore = n / 10_000_000L;
        n %= 10_000_000L;
        long lakh = n / 100_000L;
        n %= 100_000L;
        long thousand = n / 1000L;
        n %= 1000L;
        if (crore > 0) {
            sb.append(intWords(crore)).append(" Crore ");
        }
        if (lakh > 0) {
            sb.append(two(lakh)).append(" Lakh ");
        }
        if (thousand > 0) {
            sb.append(two(thousand)).append(" Thousand ");
        }
        if (n > 0) {
            sb.append(three(n));
        }
        return sb.toString().trim();
    }

    public static String of(BigDecimal value) {
        BigDecimal d = (value == null ? BigDecimal.ZERO : value).setScale(2, RoundingMode.HALF_UP);
        long rupees = d.longValue();
        int paise = d.subtract(BigDecimal.valueOf(rupees)).movePointRight(2).intValue();
        String out = "Rupees " + intWords(rupees);
        if (paise > 0) {
            out += " and " + two(paise) + " Paise";
        }
        return out + " Only";
    }
}
