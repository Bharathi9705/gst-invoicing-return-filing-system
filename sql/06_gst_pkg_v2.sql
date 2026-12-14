-- Module 1: gst_pkg v2 = existing package + e_invalid_gstin, gstin_error, validate_gstin, gst_split.
-- calc_invoice_tax and generate_gstr3b are UNCHANGED (copied from 04_advanced.sql).

CREATE OR REPLACE PACKAGE gst_pkg AS
  -- user-defined exception, mapped to ORA-20010
  e_invalid_gstin EXCEPTION;
  PRAGMA EXCEPTION_INIT (e_invalid_gstin, -20010);

  TYPE t_split IS RECORD (cgst NUMBER, sgst NUMBER, igst NUMBER);

  FUNCTION gstin_check_char (p_first14 IN VARCHAR2) RETURN VARCHAR2;
  FUNCTION gstin_error      (p_gstin   IN VARCHAR2) RETURN VARCHAR2;   -- NULL = format OK
  FUNCTION is_valid_gstin   (p_gstin   IN VARCHAR2) RETURN NUMBER;     -- 1 / 0
  PROCEDURE validate_gstin  (p_gstin   IN VARCHAR2);                   -- raises e_invalid_gstin

  FUNCTION gst_split (p_taxable IN NUMBER, p_rate IN NUMBER,
                      p_seller_state IN VARCHAR2, p_pos IN VARCHAR2) RETURN t_split;

  PROCEDURE calc_invoice_tax (p_invoice_id IN NUMBER);
  PROCEDURE generate_gstr3b  (p_period     IN VARCHAR2);
END gst_pkg;
/

CREATE OR REPLACE PACKAGE BODY gst_pkg AS
  c_chars CONSTANT VARCHAR2(36) := '0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ';

  -- private helper: regular-expression test usable from PL/SQL
  FUNCTION matches (p_val IN VARCHAR2, p_re IN VARCHAR2) RETURN BOOLEAN IS
    v_ok NUMBER;
  BEGIN
    SELECT CASE WHEN REGEXP_LIKE(p_val, p_re) THEN 1 ELSE 0 END INTO v_ok FROM dual;
    RETURN v_ok = 1;
  END matches;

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

  -- Returns a readable reason when the GSTIN is wrong, NULL when format and check digit are fine.
  -- This is format validation only: it does NOT confirm an official GST registration.
  FUNCTION gstin_error (p_gstin IN VARCHAR2) RETURN VARCHAR2 IS
    v_g   VARCHAR2(100) := UPPER(TRIM(p_gstin));
    v_exp VARCHAR2(1);
  BEGIN
    IF v_g IS NULL THEN
      RETURN 'GSTIN is required';
    END IF;
    IF LENGTH(v_g) <> 15 THEN
      RETURN 'GSTIN must be exactly 15 characters (found ' || LENGTH(v_g) || ')';
    END IF;
    IF NOT matches(SUBSTR(v_g, 1, 2), '^[0-9]{2}$') THEN
      RETURN 'The first 2 characters must be digits (state code)';
    END IF;
    IF TO_NUMBER(SUBSTR(v_g, 1, 2)) NOT BETWEEN 1 AND 38 THEN
      RETURN 'State code must be between 01 and 38';
    END IF;
    IF NOT matches(SUBSTR(v_g, 3, 10), '^[A-Z]{5}[0-9]{4}[A-Z]$') THEN
      RETURN 'Characters 3 to 12 must follow the PAN pattern (5 letters, 4 digits, 1 letter)';
    END IF;
    IF NOT matches(SUBSTR(v_g, 13, 1), '^[1-9A-Z]$') THEN
      RETURN 'The 13th character (entity number) must be 1-9 or A-Z';
    END IF;
    IF SUBSTR(v_g, 14, 1) <> 'Z' THEN
      RETURN 'The 14th character must be Z';
    END IF;
    v_exp := gstin_check_char(SUBSTR(v_g, 1, 14));
    IF v_exp IS NULL OR SUBSTR(v_g, 15, 1) <> v_exp THEN
      RETURN 'Check digit mismatch: expected ' || NVL(v_exp, '?') || ' but found ' || SUBSTR(v_g, 15, 1);
    END IF;
    RETURN NULL;
  END gstin_error;

  FUNCTION is_valid_gstin (p_gstin IN VARCHAR2) RETURN NUMBER IS
  BEGIN
    IF gstin_error(p_gstin) IS NULL THEN
      RETURN 1;
    END IF;
    RETURN 0;
  END is_valid_gstin;

  PROCEDURE validate_gstin (p_gstin IN VARCHAR2) IS
    v_err VARCHAR2(200);
  BEGIN
    v_err := gstin_error(p_gstin);
    IF v_err IS NOT NULL THEN
      RAISE e_invalid_gstin;
    END IF;
  EXCEPTION
    WHEN e_invalid_gstin THEN
      log_error('gst_pkg.validate_gstin', v_err);
      RAISE_APPLICATION_ERROR(-20010, v_err);
  END validate_gstin;

  -- GST split by place of supply: same state -> CGST + SGST (half each), different state -> IGST
  FUNCTION gst_split (p_taxable IN NUMBER, p_rate IN NUMBER,
                      p_seller_state IN VARCHAR2, p_pos IN VARCHAR2) RETURN t_split IS
    v t_split;
  BEGIN
    v.cgst := 0;
    v.sgst := 0;
    v.igst := 0;
    IF p_seller_state = p_pos THEN
      v.cgst := ROUND(p_taxable * p_rate / 200, 2);
      v.sgst := ROUND(p_taxable * p_rate / 200, 2);
    ELSE
      v.igst := ROUND(p_taxable * p_rate / 100, 2);
    END IF;
    RETURN v;
  END gst_split;

  -- ===== unchanged from 04_advanced.sql =====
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

-- SQL-callable wrapper: SELECT gst_split_amount(3500, 18, '33', '29', 'IGST') FROM dual  ->  630
CREATE OR REPLACE FUNCTION gst_split_amount (
  p_taxable IN NUMBER, p_rate IN NUMBER, p_seller_state IN VARCHAR2,
  p_pos IN VARCHAR2, p_component IN VARCHAR2) RETURN NUMBER DETERMINISTIC IS
  v gst_pkg.t_split;
BEGIN
  v := gst_pkg.gst_split(p_taxable, p_rate, p_seller_state, p_pos);
  RETURN CASE UPPER(p_component)
           WHEN 'CGST' THEN v.cgst
           WHEN 'SGST' THEN v.sgst
           WHEN 'IGST' THEN v.igst
           ELSE NULL
         END;
END gst_split_amount;
/

ALTER PROCEDURE calc_invoice_tax COMPILE
/
ALTER PROCEDURE generate_gstr3b COMPILE
/
