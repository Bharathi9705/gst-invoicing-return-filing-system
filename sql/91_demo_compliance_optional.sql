-- OPTIONAL demo data (fictitious): purchases, suppliers, ITC ledger entries and filing statuses for the
-- demo clients created by 90_demo_clients_optional.sql. Not part of the normal setup. Safe to re-run
-- (a client that already has DEMO-* purchase bills is skipped).
-- Run:  python setup_db.py --only 91_demo_compliance_optional.sql
DECLARE
  v_prev  VARCHAR2(7) := TO_CHAR(ADD_MONTHS(SYSDATE, -1), 'YYYY-MM');
  v_prev2 VARCHAR2(7) := TO_CHAR(ADD_MONTHS(SYSDATE, -2), 'YYYY-MM');
  v_first DATE := TRUNC(ADD_MONTHS(SYSDATE, -1), 'MM');
  v_i     NUMBER := 0;
  v_cnt   NUMBER;
  v_sup1  VARCHAR2(15);
  v_sup2  VARCHAR2(15);

  FUNCTION mk_gstin (p_state VARCHAR2, p_seq NUMBER) RETURN VARCHAR2 IS
    v_base VARCHAR2(14);
  BEGIN
    v_base := p_state || 'SUP' || CHR(65 + MOD(p_seq, 26)) || 'E' || LPAD(p_seq, 4, '0') || 'M1Z';
    RETURN v_base || gst_pkg.gstin_check_char(v_base);
  END mk_gstin;

  PROCEDURE add_purchase (p_client NUMBER, p_cstate VARCHAR2, p_gstin VARCHAR2, p_bill VARCHAR2,
                          p_day NUMBER, p_taxable NUMBER) IS
    v_half NUMBER := ROUND(p_taxable * 18 / 200, 2);
    v_full NUMBER := ROUND(p_taxable * 18 / 100, 2);
  BEGIN
    INSERT INTO supplier (client_id, name, gstin, state_code)
    SELECT p_client, 'Demo Supplier ' || SUBSTR(p_gstin, 6, 4), p_gstin, SUBSTR(p_gstin, 1, 2) FROM dual
     WHERE NOT EXISTS (SELECT 1 FROM supplier s WHERE s.client_id = p_client AND s.gstin = p_gstin);
    IF SUBSTR(p_gstin, 1, 2) = p_cstate THEN
      INSERT INTO purchase (client_id, supplier_name, supplier_gstin, bill_no, purchase_date, taxable_value, cgst, sgst, igst)
      VALUES (p_client, 'Demo Supplier ' || SUBSTR(p_gstin, 6, 4), p_gstin, p_bill, v_first + p_day, p_taxable, v_half, v_half, 0);
    ELSE
      INSERT INTO purchase (client_id, supplier_name, supplier_gstin, bill_no, purchase_date, taxable_value, cgst, sgst, igst)
      VALUES (p_client, 'Demo Supplier ' || SUBSTR(p_gstin, 6, 4), p_gstin, p_bill, v_first + p_day, p_taxable, 0, 0, v_full);
    END IF;
  END add_purchase;

  PROCEDURE add_ledger (p_client NUMBER, p_cstate VARCHAR2, p_gstin VARCHAR2, p_bill VARCHAR2,
                        p_day NUMBER, p_taxable NUMBER, p_tax NUMBER) IS
  BEGIN
    IF SUBSTR(p_gstin, 1, 2) = p_cstate THEN
      INSERT INTO itc_ledger (client_id, supplier_gstin, invoice_no, invoice_date, taxable_value, cgst, sgst, igst, source)
      VALUES (p_client, p_gstin, p_bill, v_first + p_day, p_taxable, ROUND(p_tax / 2, 2), p_tax - ROUND(p_tax / 2, 2), 0, 'MANUAL');
    ELSE
      INSERT INTO itc_ledger (client_id, supplier_gstin, invoice_no, invoice_date, taxable_value, cgst, sgst, igst, source)
      VALUES (p_client, p_gstin, p_bill, v_first + p_day, p_taxable, 0, 0, p_tax, 'MANUAL');
    END IF;
  END add_ledger;
BEGIN
  FOR c IN (SELECT client_id, state_code FROM client
             WHERE business_name LIKE 'Demo Client%' AND status = 'ACTIVE'
             ORDER BY client_id FETCH FIRST 12 ROWS ONLY) LOOP
    SELECT COUNT(*) INTO v_cnt FROM purchase WHERE client_id = c.client_id AND bill_no LIKE 'DEMO-%';
    IF v_cnt = 0 THEN
      v_i := v_i + 1;
      v_sup1 := mk_gstin(c.state_code, c.client_id);   -- same state as the client: CGST + SGST
      v_sup2 := mk_gstin('27', c.client_id + 100);     -- Maharashtra supplier: IGST for most clients

      add_purchase(c.client_id, c.state_code, v_sup1, 'DEMO-001', 2, 10000);
      add_ledger  (c.client_id, c.state_code, v_sup1, 'DEMO-001', 2, 10000, 1800);          -- matched
      add_purchase(c.client_id, c.state_code, v_sup1, 'DEMO-002', 4, 25000);
      add_ledger  (c.client_id, c.state_code, v_sup1, 'DEMO-002', 4, 25000, 4500);          -- matched
      add_purchase(c.client_id, c.state_code, v_sup2, 'DEMO-003', 6, 18000);
      add_ledger  (c.client_id, c.state_code, v_sup2, 'DEMO-003', 6, 18500, 3330);          -- taxable differs
      add_purchase(c.client_id, c.state_code, v_sup2, 'DEMO-004', 8, 12000);
      add_ledger  (c.client_id, c.state_code, v_sup2, 'DEMO-004', 8, 12000, 2110);          -- tax differs
      add_purchase(c.client_id, c.state_code, v_sup1, 'DEMO-005', 10, 7000);
      IF MOD(v_i, 2) = 0 THEN
        add_ledger(c.client_id, c.state_code, v_sup1, 'DEMO-005', 10, 7000, 1260);          -- matched for some clients
      END IF;                                                                                -- otherwise missing in ledger
      add_purchase(c.client_id, c.state_code, v_sup2, 'DEMO-006', 12, 9000);
      add_ledger  (c.client_id, c.state_code, v_sup2, 'DEMO-006X', 12, 9000, 1620);         -- different invoice number
      add_ledger  (c.client_id, c.state_code, v_sup1, 'DEMO-L07', 14, 5000, 900);           -- not in books
    END IF;
  END LOOP;

  UPDATE purchase p
     SET supplier_id = (SELECT s.supplier_id FROM supplier s WHERE s.client_id = p.client_id AND s.gstin = p.supplier_gstin)
   WHERE p.supplier_id IS NULL;

  -- filing calendar for the last two months, then a realistic spread of statuses
  generate_filing_calendar(v_prev2);
  generate_filing_calendar(v_prev);
  UPDATE return_filing SET status = 'FILED', filed_on = SYSDATE - 5, reference_no = 'DEMO-ACK-' || filing_id, updated_by = 'demo'
   WHERE period = v_prev2 AND MOD(client_id, 3) = 0;
  UPDATE return_filing SET status = 'IN_PROGRESS', updated_by = 'demo'
   WHERE period = v_prev2 AND MOD(client_id, 3) = 1 AND return_type = 'GSTR-3B';
  UPDATE return_filing SET status = 'PREPARED', updated_by = 'demo'
   WHERE period = v_prev AND MOD(client_id, 4) = 0;
  UPDATE return_filing SET status = 'FILED', filed_on = SYSDATE - 1, reference_no = 'DEMO-ACK-' || filing_id, updated_by = 'demo'
   WHERE period = v_prev AND MOD(client_id, 5) = 0 AND return_type = 'GSTR-1';
  COMMIT;
END;
/
