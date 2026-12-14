package com.asgbak.gst.settings;

import com.asgbak.gst.common.ApiException;
import com.asgbak.gst.common.Db;
import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;

/** Firm settings stored in app_setting. They drive the filing calendar and the ITC match tolerance. */
@Service
public class SettingsService {
    public static final String DEFAULT_FIRM = "GST Compliance Suite";
    private static final Map<String, String> DEFAULTS = new LinkedHashMap<>();

    static {
        DEFAULTS.put("FIRM_NAME", DEFAULT_FIRM);
        DEFAULTS.put("GSTR1_DUE_DAY", "11");
        DEFAULTS.put("GSTR3B_DUE_DAY", "20");
        DEFAULTS.put("ITC_TOLERANCE", "1");
    }

    private final Db db;

    public SettingsService(Db db) {
        this.db = db;
    }

    public Map<String, Object> get() {
        Map<String, Object> out = new LinkedHashMap<>(DEFAULTS);
        try {
            for (Map<String, Object> r : db.list("SELECT setting_key, setting_value FROM app_setting")) {
                if (DEFAULTS.containsKey((String) r.get("setting_key"))) {
                    out.put((String) r.get("setting_key"), r.get("setting_value"));
                }
            }
        } catch (DataAccessException e) {
            // table not created yet: defaults are shown
        }
        return out;
    }

    public String firmName() {
        return String.valueOf(get().get("FIRM_NAME"));
    }

    public Map<String, Object> update(Map<String, String> in) {
        for (Map.Entry<String, String> e : in.entrySet()) {
            if (!DEFAULTS.containsKey(e.getKey())) {
                throw ApiException.bad("Unknown setting: " + e.getKey());
            }
        }
        for (Map.Entry<String, String> e : in.entrySet()) {
            String key = e.getKey();
            String value = e.getValue() == null ? "" : e.getValue().trim();
            switch (key) {
                case "FIRM_NAME" -> {
                    if (value.isEmpty() || value.length() > 80) {
                        throw ApiException.bad("Firm name must be 1 to 80 characters");
                    }
                }
                case "GSTR1_DUE_DAY", "GSTR3B_DUE_DAY" -> {
                    int day;
                    try {
                        day = Integer.parseInt(value);
                    } catch (NumberFormatException ex) {
                        throw ApiException.bad("Due day must be a whole number between 1 and 28");
                    }
                    if (day < 1 || day > 28) {
                        throw ApiException.bad("Due day must be between 1 and 28");
                    }
                    value = String.valueOf(day);
                }
                default -> {
                    BigDecimal tol;
                    try {
                        tol = new BigDecimal(value);
                    } catch (NumberFormatException ex) {
                        throw ApiException.bad("ITC tolerance must be a number");
                    }
                    if (tol.signum() < 0 || tol.compareTo(BigDecimal.valueOf(100)) > 0) {
                        throw ApiException.bad("ITC tolerance must be between 0 and 100 rupees");
                    }
                    value = tol.stripTrailingZeros().toPlainString();
                }
            }
            int n = db.update("UPDATE app_setting SET setting_value = ?, updated_on = SYSDATE WHERE setting_key = ?",
                    value, key);
            if (n == 0) {
                db.update("INSERT INTO app_setting (setting_key, setting_value) VALUES (?, ?)", key, value);
            }
        }
        return Db.map("message", "Settings saved", "settings", get());
    }

    public List<String> keys() {
        return List.copyOf(DEFAULTS.keySet());
    }
}
