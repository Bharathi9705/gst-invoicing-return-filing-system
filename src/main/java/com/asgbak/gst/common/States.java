package com.asgbak.gst.common;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** GST state codes. */
public final class States {
    public static final Map<String, String> MAP = new LinkedHashMap<>();

    static {
        String[] data = {
            "01", "Jammu & Kashmir", "02", "Himachal Pradesh", "03", "Punjab", "04", "Chandigarh",
            "05", "Uttarakhand", "06", "Haryana", "07", "Delhi", "08", "Rajasthan",
            "09", "Uttar Pradesh", "10", "Bihar", "11", "Sikkim", "12", "Arunachal Pradesh",
            "13", "Nagaland", "14", "Manipur", "15", "Mizoram", "16", "Tripura",
            "17", "Meghalaya", "18", "Assam", "19", "West Bengal", "20", "Jharkhand",
            "21", "Odisha", "22", "Chhattisgarh", "23", "Madhya Pradesh", "24", "Gujarat",
            "27", "Maharashtra", "29", "Karnataka", "30", "Goa", "31", "Lakshadweep",
            "32", "Kerala", "33", "Tamil Nadu", "34", "Puducherry",
            "35", "Andaman & Nicobar", "36", "Telangana", "37", "Andhra Pradesh", "38", "Ladakh"
        };
        for (int i = 0; i < data.length; i += 2) {
            MAP.put(data[i], data[i + 1]);
        }
    }

    private States() {
    }

    public static List<Map<String, String>> asList() {
        List<Map<String, String>> out = new ArrayList<>();
        for (Map.Entry<String, String> e : MAP.entrySet()) {
            Map<String, String> m = new LinkedHashMap<>();
            m.put("code", e.getKey());
            m.put("name", e.getValue());
            out.add(m);
        }
        return out;
    }
}
