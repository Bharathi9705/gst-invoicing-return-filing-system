package com.asgbak.gst.user;

import com.asgbak.gst.common.ApiException;
import com.asgbak.gst.common.Db;
import com.asgbak.gst.security.PasswordPolicy;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

/** User administration (ADMIN only, enforced in SecurityConfig). */
@Service
public class UserService {
    private static final Pattern USERNAME = Pattern.compile("^[a-z0-9._-]{3,30}$");
    private static final Pattern EMAIL = Pattern.compile("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$");

    public record UserRequest(String username, String fullName, String email, String role,
                              String password, Boolean enabled) {
    }

    private final Db db;
    private final PasswordEncoder encoder;

    public UserService(Db db, PasswordEncoder encoder) {
        this.db = db;
        this.encoder = encoder;
    }

    public List<Map<String, Object>> list() {
        return db.list("SELECT user_id, username, full_name, email, role, enabled, "
                + "TO_CHAR(last_login,'DD-MM-YYYY HH24:MI') last_login_s, "
                + "TO_CHAR(created_on,'DD-MM-YYYY') created_on_s FROM app_user ORDER BY user_id");
    }

    private static String role(String r) {
        String v = r == null ? "" : r.trim().toUpperCase();
        if (!v.equals("ADMIN") && !v.equals("ACCOUNTANT")) {
            throw ApiException.bad("Role must be ADMIN or ACCOUNTANT");
        }
        return v;
    }

    private static String name(String n) {
        if (n == null || n.isBlank()) {
            throw ApiException.bad("Full name is required");
        }
        return n.trim();
    }

    private static String email(String e) {
        if (e == null || !EMAIL.matcher(e.trim()).matches()) {
            throw ApiException.bad("Enter a valid email address");
        }
        return e.trim().toLowerCase();
    }

    public Map<String, Object> create(UserRequest r) {
        String username = r.username() == null ? "" : r.username().trim().toLowerCase();
        if (!USERNAME.matcher(username).matches()) {
            throw ApiException.bad("Username must be 3 to 30 characters: letters, digits, dot, dash or underscore");
        }
        String err = PasswordPolicy.check(r.password());
        if (err != null) {
            throw ApiException.bad(err);
        }
        try {
            db.update("INSERT INTO app_user (username, full_name, email, password_hash, role) VALUES (?, ?, ?, ?, ?)",
                    username, name(r.fullName()), email(r.email()), encoder.encode(r.password()), role(r.role()));
        } catch (DuplicateKeyException e) {
            throw ApiException.bad("That username or email is already in use");
        }
        return Db.map("message", "User created");
    }

    public Map<String, Object> update(long id, UserRequest r, String currentUsername) {
        Map<String, Object> target = db.one("SELECT username, role, enabled FROM app_user WHERE user_id = ?", id);
        if (target == null) {
            throw ApiException.notFound("User not found");
        }
        String newRole = role(r.role());
        boolean enabled = r.enabled() == null || r.enabled();
        if (target.get("username").equals(currentUsername)
                && (!newRole.equals(target.get("role")) || !enabled)) {
            throw ApiException.bad("You cannot change your own role or disable your own account");
        }
        try {
            db.update("UPDATE app_user SET full_name = ?, email = ?, role = ?, enabled = ? WHERE user_id = ?",
                    name(r.fullName()), email(r.email()), newRole, enabled ? "Y" : "N", id);
        } catch (DuplicateKeyException e) {
            throw ApiException.bad("That email is already in use");
        }
        return Db.map("message", "User updated");
    }

    public Map<String, Object> resetPassword(long id, String newPassword) {
        String err = PasswordPolicy.check(newPassword);
        if (err != null) {
            throw ApiException.bad(err);
        }
        int n = db.update("UPDATE app_user SET password_hash = ? WHERE user_id = ?", encoder.encode(newPassword), id);
        if (n == 0) {
            throw ApiException.notFound("User not found");
        }
        return Db.map("message", "Password reset");
    }
}
