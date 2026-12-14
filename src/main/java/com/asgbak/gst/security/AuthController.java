package com.asgbak.gst.security;

import com.asgbak.gst.common.ApiException;
import com.asgbak.gst.common.Db;
import java.security.Principal;
import java.util.Map;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Current user and self-service password change. Login and logout are handled by Spring Security. */
@RestController
@RequestMapping("/api/auth")
public class AuthController {

    public record ChangePasswordRequest(String currentPassword, String newPassword) {
    }

    private final Db db;
    private final PasswordEncoder encoder;

    public AuthController(Db db, PasswordEncoder encoder) {
        this.db = db;
        this.encoder = encoder;
    }

    @GetMapping("/me")
    public Map<String, Object> me(Principal principal) {
        Map<String, Object> u = db.one(
                "SELECT user_id, username, full_name, email, role, "
                + "TO_CHAR(last_login,'DD-MM-YYYY HH24:MI') last_login_s FROM app_user WHERE username = ?",
                principal.getName());
        if (u == null) {
            throw new ApiException(401, "Please sign in to continue");
        }
        return u;
    }

    @PostMapping("/change-password")
    public Map<String, Object> changePassword(Principal principal, @RequestBody ChangePasswordRequest r) {
        Map<String, Object> u = db.one("SELECT password_hash FROM app_user WHERE username = ?", principal.getName());
        if (u == null || r.currentPassword() == null
                || !encoder.matches(r.currentPassword(), (String) u.get("password_hash"))) {
            throw ApiException.bad("Current password is incorrect");
        }
        String err = PasswordPolicy.check(r.newPassword());
        if (err != null) {
            throw ApiException.bad(err);
        }
        if (r.newPassword().equals(r.currentPassword())) {
            throw ApiException.bad("The new password must be different from the current one");
        }
        db.update("UPDATE app_user SET password_hash = ? WHERE username = ?",
                encoder.encode(r.newPassword()), principal.getName());
        return Db.map("message", "Password changed");
    }
}
