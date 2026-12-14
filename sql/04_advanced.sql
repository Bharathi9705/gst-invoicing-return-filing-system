-- Advanced Oracle features: audit log, error log, GST package, HSN summary.
-- Run AFTER 01-03:  python setup_db.py --only 04_advanced.sql
-- Every statement ends with a line containing only "/".

-- ===== 1. Audit + error log tables =====
CREATE TABLE audit_log (
  audit_id    NUMBER GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  table_name  VARCHAR2(30)  NOT NULL,
  action      VARCHAR2(12)  NOT NULL,
  record_id   NUMBER,
  old_values  VARCHAR2(1000),
  new_values  VARCHAR2(1000),
  changed_by  VARCHAR2(120),
  changed_on  TIMESTAMP DEFAULT SYSTIMESTAMP
)
/

CREATE TABLE error_log (
  error_id  NUMBER GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  source    VARCHAR2(60),
  message   VARCHAR2(500),
  logged_on TIMESTAMP DEFAULT SYSTIMESTAMP
)
/

-- ===== 2. Logging procedures =====
CREATE OR REPLACE PROCEDURE log_audit (
  p_table IN VARCHAR2, p_action IN VARCHAR2, p_id IN NUMBER,
  p_old IN VARCHAR2, p_new IN VARCHAR2) IS
BEGIN
  INSERT INTO audit_log (table_name, action, record_id, old_values, new_values, changed_by)
  VALUES (p_table, p_action, p_id, SUBSTR(p_old, 1, 1000), SUBSTR(p_new, 1, 1000),
          SYS_CONTEXT('USERENV', 'SESSION_USER') || '@' || SYS_CONTEXT('USERENV', 'HOST'));
END;
/

-- Autonomous: the error row is kept even when the failing transaction is rolled back
CREATE OR REPLACE PROCEDURE log_error (p_source IN VARCHAR2, p_message IN VARCHAR2) IS
  PRAGMA AUTONOMOUS_TRANSACTION;
BEGIN
  INSERT INTO error_log (source, message) VALUES (p_source, SUBSTR(p_message, 1, 500));
  COMMIT;
END;
/

-- ===== 3. Audit triggers =====
CREATE OR REPLACE TRIGGER trg_invoice_audit
AFTER INSERT OR UPDATE OR DELETE ON invoice
FOR EACH ROW
BEGIN
  IF INSERTING THEN
    log_audit('INVOICE', 'INSERT', :NEW.invoice_id, NULL,
      'inv_no=' || :NEW.inv_no || ', customer_id=' || :NEW.customer_id ||
      ', pos=' || :NEW.place_of_supply);
  ELSIF UPDATING THEN
    IF NVL(:OLD.grand_total, 0) = 0 AND NVL(:NEW.grand_total, 0) > 0 THEN
      log_audit('INVOICE', 'CALCULATED', :NEW.invoice_id, NULL,
        'taxable=' || :NEW.taxable_total || ', cgst=' || :NEW.cgst || ', sgst=' || :NEW.sgst ||
        ', igst=' || :NEW.igst || ', total=' || :NEW.grand_total);
    ELSIF NVL(:OLD.grand_total, 0) <> NVL(:NEW.grand_total, 0)
       OR :OLD.customer_id <> :NEW.customer_id
       OR :OLD.place_of_supply <> :NEW.place_of_supply THEN
      log_audit('INVOICE', 'UPDATE', :NEW.invoice_id,
        'customer_id=' || :OLD.customer_id || ', pos=' || :OLD.place_of_supply || ', total=' || :OLD.grand_total,
        'customer_id=' || :NEW.customer_id || ', pos=' || :NEW.place_of_supply || ', total=' || :NEW.grand_total);
    END IF;
  ELSIF DELETING THEN
    log_audit('INVOICE', 'DELETE', :OLD.invoice_id,
      'inv_no=' || :OLD.inv_no || ', total=' || :OLD.grand_total, NULL);
  END IF;
END;
/

CREATE OR REPLACE TRIGGER trg_product_audit
AFTER UPDATE OF unit_price, gst_rate ON product
FOR EACH ROW
BEGIN
  log_audit('PRODUCT', 'UPDATE', :NEW.product_id,
    :OLD.name || ': price=' || :OLD.unit_price || ', gst_rate=' || :OLD.gst_rate,
    :NEW.name || ': price=' || :NEW.unit_price || ', gst_rate=' || :NEW.gst_rate);
END;
/

CREATE OR REPLACE TRIGGER trg_purchase_audit
AFTER INSERT OR DELETE ON purchase
FOR EACH ROW
BEGIN
  IF INSERTING THEN
    log_audit('PURCHASE', 'INSERT', :NEW.purchase_id, NULL,
      'bill=' || :NEW.bill_no || ', supplier=' || :NEW.supplier_name ||
      ', taxable=' || :NEW.taxable_value || ', tax=' || (:NEW.cgst + :NEW.sgst + :NEW.igst));
  ELSE
    log_audit('PURCHASE', 'DELETE', :OLD.purchase_id,
      'bill=' || :OLD.bill_no || ', supplier=' || :OLD.supplier_name, NULL);
  END IF;
END;
/

-- ===== 4. GST package (tax calc, returns, GSTIN validation) =====
CREATE OR REPLACE PACKAGE gst_pkg AS
  FUNCTION gstin_check_char (p_first14 IN VARCHAR2) RETURN VARCHAR2;
  FUNCTION is_valid_gstin   (p_gstin   IN VARCHAR2) RETURN NUMBER;   -- 1 = valid, 0 = invalid
  PROCEDURE calc_invoice_tax (p_invoice_id IN NUMBER);
  PROCEDURE generate_gstr3b  (p_period     IN VARCHAR2);
END gst_pkg;
/

CREATE OR REPLACE PACKAGE BODY gst_pkg AS
  c_chars CONSTANT VARCHAR2(36) := '0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ';

  -- GSTIN check digit: Luhn mod-36 over the first 14 characters
  FUNCTION gstin_check_char (p_first14 IN VARCHAR2) RETURN VARCHAR2 IS
    v_sum NUMBER := 0;
    v_cp  NUMBER;
    v_dig NUMBER;
  BEGIN
    FOR i IN 1 .. 14 LOOP
      v_cp := INSTR(c_chars, SUBSTR(p_first14, i, 1)) - 1;
      IF v_cp < 0 THEN
        RETURN NULL;
      END IF;
      v_dig := CASE WHEN MOD(i, 2) = 0 THEN 2 ELSE 1 END * v_cp;
      v_sum := v_sum + TRUNC(v_dig / 36) + MOD(v_dig, 36);
    END LOOP;
    RETURN SUBSTR(c_chars, MOD(36 - MOD(v_sum, 36), 36) + 1, 1);
  END gstin_check_char;

  FUNCTION is_valid_gstin (p_gstin IN VARCHAR2) RETURN NUMBER IS
    v_g  VARCHAR2(40) := UPPER(TRIM(p_gstin));
    v_ok NUMBER;
  BEGIN
    SELECT CASE WHEN REGEXP_LIKE(v_g, '^[0-9]{2}[A-Z]{5}[0-9]{4}[A-Z][1-9A-Z]Z[0-9A-Z]$')
                THEN 1 ELSE 0 END
      INTO v_ok FROM dual;
    IF v_ok = 0 THEN
      RETURN 0;
    END IF;
    IF SUBSTR(v_g, 15, 1) = gstin_check_char(SUBSTR(v_g, 1, 14)) THEN
      RETURN 1;
    END IF;
    RETURN 0;
  END is_valid_gstin;

  PROCEDURE calc_invoice_tax (p_invoice_id IN NUMBER) IS
    v_seller business.state_code%TYPE;
    v_pos    invoice.place_of_supply%TYPE;
    v_items  NUMBER;
  BEGIN
    SELECT state_code INTO v_seller FROM business WHERE business_id = 1;
    SELECT place_of_supply INTO v_pos FROM invoice WHERE invoice_id = p_invoice_id;
    SELECT COUNT(*) INTO v_items FROM invoice_item WHERE invoice_id = p_invoice_id;
    IF v_items = 0 THEN
      RAISE_APPLICATION_ERROR(-20002, 'Invoice ' || p_invoice_id || ' has no items');
    END IF;

    UPDATE invoice_item
       SET taxable_value = ROUND(qty * rate, 2),
           cgst = CASE WHEN v_seller = v_pos THEN ROUND(qty * rate * gst_rate / 200, 2) ELSE 0 END,
           sgst = CASE WHEN v_seller = v_pos THEN ROUND(qty * rate * gst_rate / 200, 2) ELSE 0 END,
           igst = CASE WHEN v_seller <> v_pos THEN ROUND(qty * rate * gst_rate / 100, 2) ELSE 0 END
     WHERE invoice_id = p_invoice_id;

    UPDATE invoice
       SET (taxable_total, cgst, sgst, igst) =
           (SELECT NVL(SUM(taxable_value), 0), NVL(SUM(cgst), 0),
                   NVL(SUM(sgst), 0), NVL(SUM(igst), 0)
              FROM invoice_item WHERE invoice_id = p_invoice_id)
     WHERE invoice_id = p_invoice_id;

    UPDATE invoice
       SET grand_total = taxable_total + cgst + sgst + igst
     WHERE invoice_id = p_invoice_id;
  EXCEPTION
    WHEN NO_DATA_FOUND THEN
      log_error('gst_pkg.calc_invoice_tax', 'Business or invoice not found: ' || p_invoice_id);
      RAISE_APPLICATION_ERROR(-20001, 'Business or invoice not found: ' || p_invoice_id);
    WHEN OTHERS THEN
      log_error('gst_pkg.calc_invoice_tax', SQLERRM);
      RAISE;
  END calc_invoice_tax;

  PROCEDURE generate_gstr3b (p_period IN VARCHAR2) IS
    v_out NUMBER;
    v_itc NUMBER;
    v_ok  NUMBER;
  BEGIN
    SELECT CASE WHEN REGEXP_LIKE(p_period, '^[0-9]{4}-(0[1-9]|1[0-2])$') THEN 1 ELSE 0 END
      INTO v_ok FROM dual;
    IF v_ok = 0 THEN
      RAISE_APPLICATION_ERROR(-20003, 'Period must be in YYYY-MM format: ' || p_period);
    END IF;

    SELECT NVL(SUM(cgst + sgst + igst), 0) INTO v_out
      FROM invoice WHERE TO_CHAR(inv_date, 'YYYY-MM') = p_period;
    SELECT NVL(SUM(cgst + sgst + igst), 0) INTO v_itc
      FROM purchase WHERE TO_CHAR(purchase_date, 'YYYY-MM') = p_period;

    DELETE FROM gst_return WHERE period = p_period AND return_type = 'GSTR-3B';
    INSERT INTO gst_return (period, return_type, output_tax, itc, net_payable)
    VALUES (p_period, 'GSTR-3B', v_out, v_itc, v_out - v_itc);
    COMMIT;
  EXCEPTION
    WHEN OTHERS THEN
      log_error('gst_pkg.generate_gstr3b', SQLERRM);
      RAISE;
  END generate_gstr3b;
END gst_pkg;
/

-- Old entry points now delegate to the package, so the app code needs no change
CREATE OR REPLACE PROCEDURE calc_invoice_tax (p_invoice_id IN NUMBER) AS
BEGIN
  gst_pkg.calc_invoice_tax(p_invoice_id);
END;
/

CREATE OR REPLACE PROCEDURE generate_gstr3b (p_period IN VARCHAR2) AS
BEGIN
  gst_pkg.generate_gstr3b(p_period);
END;
/

-- ===== 5. HSN-wise summary (GSTR-1 HSN section) =====
CREATE OR REPLACE VIEW v_hsn_summary AS
SELECT TO_CHAR(i.inv_date, 'YYYY-MM') AS period,
       p.hsn_code,
       MIN(p.name)                  AS description,
       it.gst_rate,
       SUM(it.qty)                  AS total_qty,
       SUM(it.taxable_value)        AS taxable_value,
       SUM(it.cgst)                 AS cgst,
       SUM(it.sgst)                 AS sgst,
       SUM(it.igst)                 AS igst,
       SUM(it.taxable_value + it.cgst + it.sgst + it.igst) AS total_value
  FROM invoice_item it
  JOIN invoice i ON i.invoice_id = it.invoice_id
  JOIN product p ON p.product_id = it.product_id
 GROUP BY TO_CHAR(i.inv_date, 'YYYY-MM'), p.hsn_code, it.gst_rate
/
