-- OPTIONAL: fictitious demo clients (valid check digits) to try pagination and filters.
-- Not part of the normal setup. Safe to re-run (existing GSTINs are skipped).
-- Run:  python setup_db.py --only 90_demo_clients_optional.sql
DECLARE
  TYPE t_states IS TABLE OF VARCHAR2(2);
  v_states t_states := t_states('33', '29', '32', '27', '07', '36', '37', '24', '06', '09');
  v_state  VARCHAR2(2);
  v_pan    VARCHAR2(10);
  v_base   VARCHAR2(14);
  v_gstin  VARCHAR2(15);
BEGIN
  FOR i IN 1 .. 40 LOOP
    v_state := v_states(MOD(i, 10) + 1);
    v_pan   := 'AB' || CHR(65 + MOD(i, 26)) || CHR(65 + MOD(i * 7, 26)) || 'F' || LPAD(i, 4, '0') || 'K';
    v_base  := v_state || v_pan || '1Z';
    v_gstin := v_base || gst_pkg.gstin_check_char(v_base);
    BEGIN
      INSERT INTO client (business_name, gstin, state_code, address, contact_name, contact_phone, contact_email)
      VALUES ('Demo Client ' || LPAD(i, 3, '0'), v_gstin, v_state, 'Fictitious address ' || i,
              'Contact ' || i, '90000' || LPAD(i, 5, '0'), 'client' || i || '@example.com');
    EXCEPTION
      WHEN DUP_VAL_ON_INDEX THEN
        NULL;
    END;
  END LOOP;
  COMMIT;
END;
/
