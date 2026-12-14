-- Authentication: application users (BCrypt password hashes, roles ADMIN / ACCOUNTANT).
-- Safe and incremental: does not touch any existing table or data.
-- The first admin and accountant accounts are created by the application on startup
-- (DefaultUsersInitializer) when this table is empty, so no password hash is stored in this script.

CREATE TABLE app_user (
  user_id       NUMBER GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  username      VARCHAR2(50)  NOT NULL,
  full_name     VARCHAR2(100) NOT NULL,
  email         VARCHAR2(120) NOT NULL,
  password_hash VARCHAR2(100) NOT NULL,
  role          VARCHAR2(12)  NOT NULL,
  enabled       CHAR(1) DEFAULT 'Y' NOT NULL,
  last_login    TIMESTAMP,
  created_on    DATE DEFAULT SYSDATE NOT NULL,
  CONSTRAINT uq_app_user_username UNIQUE (username),
  CONSTRAINT uq_app_user_email UNIQUE (email),
  CONSTRAINT ck_app_user_role CHECK (role IN ('ADMIN', 'ACCOUNTANT')),
  CONSTRAINT ck_app_user_enabled CHECK (enabled IN ('Y', 'N'))
)
/

-- Audit trail for user administration. The password hash is never written to the log.
CREATE OR REPLACE TRIGGER trg_user_audit
AFTER INSERT OR UPDATE OR DELETE ON app_user
FOR EACH ROW
BEGIN
  IF INSERTING THEN
    log_audit('USER', 'INSERT', :NEW.user_id, NULL,
      'username=' || :NEW.username || ', role=' || :NEW.role || ', enabled=' || :NEW.enabled);
  ELSIF UPDATING THEN
    IF :OLD.role <> :NEW.role OR :OLD.enabled <> :NEW.enabled
       OR :OLD.email <> :NEW.email OR :OLD.full_name <> :NEW.full_name THEN
      log_audit('USER', 'UPDATE', :NEW.user_id,
        'role=' || :OLD.role || ', enabled=' || :OLD.enabled || ', email=' || :OLD.email,
        'role=' || :NEW.role || ', enabled=' || :NEW.enabled || ', email=' || :NEW.email);
    ELSIF :OLD.password_hash <> :NEW.password_hash THEN
      log_audit('USER', 'PASSWORD', :NEW.user_id, NULL, 'password changed for ' || :NEW.username);
    END IF;
  ELSE
    log_audit('USER', 'DELETE', :OLD.user_id, 'username=' || :OLD.username, NULL);
  END IF;
END;
/
