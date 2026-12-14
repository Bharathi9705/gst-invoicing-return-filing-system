package com.asgbak.gst.common;

import java.time.YearMonth;
import java.util.regex.Pattern;

/** Tax period helpers ("YYYY-MM"). */
public final class Periods {
    private static final Pattern PERIOD = Pattern.compile("^\\d{4}-(0[1-9]|1[0-2])$");

    private Periods() {
    }

    public static boolean valid(String p) {
        return p != null && PERIOD.matcher(p).matches();
    }

    /** The given period when valid, otherwise the current month. */
    public static String orCurrent(String p) {
        return valid(p) ? p : YearMonth.now().toString();
    }
}
