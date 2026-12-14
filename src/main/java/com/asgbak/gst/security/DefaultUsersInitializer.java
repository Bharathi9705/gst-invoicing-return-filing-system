package com.asgbak.gst.security;

import com.asgbak.gst.common.Db;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.dao.DataAccessException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

/** Creates the first admin and accountant accounts when app_user is empty. Passwords are BCrypt-hashed. */
@Component
public class DefaultUsersInitializer implements ApplicationRunner {
    private static final Logger LOG = LoggerFactory.getLogger(DefaultUsersInitializer.class);

    private final Db db;
    private final PasswordEncoder encoder;
    private final String adminPassword;
    private final String accountantPassword;

    public DefaultUsersInitializer(Db db, PasswordEncoder encoder,
                                   @Value("${gst.security.admin-password}") String adminPassword,
                                   @Value("${gst.security.accountant-password}") String accountantPassword) {
        this.db = db;
        this.encoder = encoder;
        this.adminPassword = adminPassword;
        this.accountantPassword = accountantPassword;
    }

    @Override
    public void run(ApplicationArguments args) {
        try {
            long count = (long) Db.num(db.one("SELECT COUNT(*) c FROM app_user").get("c"));
            if (count > 0) {
                return;
            }
            insert("admin", "Admin User", "admin@example.com", adminPassword, "ADMIN");
            insert("accountant", "Accountant User", "accountant@example.com", accountantPassword, "ACCOUNTANT");
            LOG.warn("First run: created users 'admin' and 'accountant'. Change their passwords after signing in.");
        } catch (DataAccessException e) {
            LOG.warn("Table app_user not found. Run: python setup_db.py --only 07_auth.sql  ({})",
                    e.getMostSpecificCause().getMessage());
        }
    }

    private void insert(String username, String fullName, String email, String password, String role) {
        db.update("INSERT INTO app_user (username, full_name, email, password_hash, role) VALUES (?, ?, ?, ?, ?)",
                username, fullName, email, encoder.encode(password), role);
    }
}
