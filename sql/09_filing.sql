-- Filing status tracking, monthly tax liability and client-aware GSTR-3B for the legacy returns page.
-- SAFE and incremental. Requires 01-08.
-- Filing status is a RECORD KEPT BY THE FIRM. The application does not file returns on the GST portal.

CREATE TABLE return_filing (
  filing_id    NUMBER GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  client_id    NUMBER NOT NULL REFERENCES client (client_id),
  return_type  VARCHAR2(10) NOT NULL,
  period       VARCHAR2(7)  NOT NULL,
  due_date     DATE NOT NULL,
  status       VARCHAR2(12) DEFAULT 'NOT_STARTED' NOT NULL,
  filed_on     DATE,
  reference_no VARCHAR2(40),
  remarks      VARCHAR2(250),
  updated_on   DATE DEFAULT SYSDATE NOT NULL,
  updated_by   VARCHAR2(50),
  CONSTRAINT uq_return_filing UNIQUE (client_id, return_type, period),
  CONSTRAINT ck_filing_type   CHECK (return_type IN ('GSTR-1', 'GSTR-3B')),
  CONSTRAINT ck_filing_status CHECK (status IN ('NOT_STARTED', 'IN_PROGRESS', 'PREPARED', 'FILED'))
)
/
CREATE INDEX ix_return_filing_due ON return_filing (due_date, status)
/

CREATE TABLE gst_liability (
  liability_id NUMBER GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  client_id    NUMBER NOT NULL REFERENCES client (client_id),
  period       VARCHAR2(7) NOT NULL,
  output_cgst  NUMBER(14,2) DEFAULT 0 NOT NULL,
  output_sgst  NUMBER(14,2) DEFAULT 0 NOT NULL,
  output_igst  NUMBER(14,2) DEFAULT 0 NOT NULL,
  output_tax   NUMBER(14,2) DEFAULT 0 NOT NULL,
  eligible_itc NUMBER(14,2) DEFAULT 0 NOT NULL,
  itc_at_risk  NUMBER(14,2) DEFAULT 0 NOT NULL,
  net_payable  NUMBER(14,2) DEFAULT 0 NOT NULL,
  computed_on  DATE DEFAULT SYSDATE NOT NULL,
  CONSTRAINT uq_gst_liability UNIQUE (client_id, period)
)
/

-- Effective status adds OVERDUE: not filed and past the due date
CREATE OR REPLACE VIEW v_filing_status AS
SELECT r.filing_id, r.client_id, c.business_name, c.gstin, r.return_type, r.period, r.due_date,
       TO_CHAR(r.due_date, 'DD-MM-YYYY') AS due_date_s,
       r.status,
       CASE WHEN r.status <> 'FILED' AND r.due_date < TRUNC(SYSDATE) THEN 'OVERDUE' ELSE r.status END AS effective_status,
       TRUNC(r.due_date) - TRUNC(SYSDATE) AS days_left,
       TO_CHAR(r.filed_on, 'DD-MM-YYYY') AS filed_on_s,
       r.reference_no, r.remarks, r.updated_by,
       TO_CHAR(r.updated_on, 'DD-MM-YYYY') AS updated_on_s
  FROM return_filing r
  JOIN client c ON c.client_id = r.client_id
/

CREATE OR REPLACE TRIGGER trg_filing_audit
AFTER UPDATE ON return_filing
FOR EACH ROW
WHEN (OLD.status <> NEW.status)
BEGIN
  log_audit('FILING', 'STATUS', :NEW.filing_id,
    'client=' || :OLD.client_id || ', ' || :OLD.return_type || ' ' || :OLD.period || ': ' || :OLD.status,
    'client=' || :NEW.client_id || ', ' || :NEW.return_type || ' ' || :NEW.period || ': ' || :NEW.status);
END;
/

-- One row per active client and return for a tax period. Safe to run again (NOT EXISTS).
-- Due dates: day GSTR1_DUE_DAY / GSTR3B_DUE_DAY (settings) of the month after the tax period.
CREATE OR REPLACE PROCEDURE generate_filing_calendar (p_period IN VARCHAR2) IS
  v_ok NUMBER;
  v_d1 NUMBER;
  v_d3 NUMBER;
BEGIN
  SELECT CASE WHEN REGEXP_LIKE(p_period, '^[0-9]{4}-(0[1-9]|1[0-2])$') THEN 1 ELSE 0 END INTO v_ok FROM dual;
  IF v_ok = 0 THEN
    RAISE_APPLICATION_ERROR(-20003, 'Period must be in YYYY-MM format: ' || p_period);
  END IF;
  SELECT NVL(MAX(TO_NUMBER(setting_value)), 11) INTO v_d1 FROM app_setting WHERE setting_key = 'GSTR1_DUE_DAY';
  SELECT NVL(MAX(TO_NUMBER(setting_value)), 20) INTO v_d3 FROM app_setting WHERE setting_key = 'GSTR3B_DUE_DAY';

  INSERT INTO return_filing (client_id, return_type, period, due_date)
  SELECT c.client_id, f.rt, p_period,
         ADD_MONTHS(TO_DATE(p_period || '-01', 'YYYY-MM-DD'), 1) + f.day_off
    FROM client c
   CROSS JOIN (SELECT 'GSTR-1' rt, v_d1 - 1 day_off FROM dual
               UNION ALL
               SELECT 'GSTR-3B', v_d3 - 1 FROM dual) f
   WHERE c.status = 'ACTIVE'
     AND NOT EXISTS (SELECT 1 FROM return_filing r
                      WHERE r.client_id = c.client_id AND r.return_type = f.rt AND r.period = p_period);
  COMMIT;
EXCEPTION
  WHEN OTHERS THEN
    log_error('generate_filing_calendar', SQLERRM);
    RAISE;
END generate_filing_calendar;
/

-- Monthly tax liability for one client:
--   output tax from the client's sales invoices
--   eligible ITC = purchase tax whose invoice is MATCHED in the ITC ledger (simplified rule)
--   ITC at risk  = purchase tax that is missing or mismatched
CREATE OR REPLACE PROCEDURE compute_monthly_liability (p_client_id IN NUMBER, p_period IN VARCHAR2) IS
  v_ok   NUMBER;
  v_cnt  NUMBER;
  v_cgst NUMBER;
  v_sgst NUMBER;
  v_igst NUMBER;
  v_elig NUMBER;
  v_risk NUMBER;
BEGIN
  SELECT CASE WHEN REGEXP_LIKE(p_period, '^[0-9]{4}-(0[1-9]|1[0-2])$') THEN 1 ELSE 0 END INTO v_ok FROM dual;
  IF v_ok = 0 THEN
    RAISE_APPLICATION_ERROR(-20003, 'Period must be in YYYY-MM format: ' || p_period);
  END IF;
  SELECT COUNT(*) INTO v_cnt FROM client WHERE client_id = p_client_id;
  IF v_cnt = 0 THEN
    RAISE_APPLICATION_ERROR(-20004, 'Client not found: ' || p_client_id);
  END IF;

  SELECT NVL(SUM(cgst), 0), NVL(SUM(sgst), 0), NVL(SUM(igst), 0)
    INTO v_cgst, v_sgst, v_igst
    FROM invoice
   WHERE client_id = p_client_id AND TO_CHAR(inv_date, 'YYYY-MM') = p_period;

  SELECT NVL(SUM(CASE WHEN status = 'MATCHED' THEN book_tax ELSE 0 END), 0),
         NVL(SUM(CASE WHEN status <> 'MATCHED' THEN book_tax ELSE 0 END), 0)
    INTO v_elig, v_risk
    FROM v_itc_recon
   WHERE client_id = p_client_id AND period = p_period AND purchase_id IS NOT NULL;

  MERGE INTO gst_liability t
  USING (SELECT p_client_id AS client_id, p_period AS period FROM dual) s
     ON (t.client_id = s.client_id AND t.period = s.period)
   WHEN MATCHED THEN UPDATE SET
        output_cgst = v_cgst, output_sgst = v_sgst, output_igst = v_igst,
        output_tax = v_cgst + v_sgst + v_igst, eligible_itc = v_elig, itc_at_risk = v_risk,
        net_payable = (v_cgst + v_sgst + v_igst) - v_elig, computed_on = SYSDATE
   WHEN NOT MATCHED THEN INSERT
        (client_id, period, output_cgst, output_sgst, output_igst, output_tax,
         eligible_itc, itc_at_risk, net_payable)
        VALUES (p_client_id, p_period, v_cgst, v_sgst, v_igst, v_cgst + v_sgst + v_igst,
                v_elig, v_risk, (v_cgst + v_sgst + v_igst) - v_elig);
  COMMIT;
EXCEPTION
  WHEN OTHERS THEN
    log_error('compute_monthly_liability', SQLERRM);
    RAISE;
END compute_monthly_liability;
/

CREATE OR REPLACE PROCEDURE compute_liability_all (p_period IN VARCHAR2) IS
BEGIN
  FOR c IN (SELECT client_id FROM client WHERE status = 'ACTIVE' ORDER BY client_id) LOOP
    compute_monthly_liability(c.client_id, p_period);
  END LOOP;
END compute_liability_all;
/

-- The original Returns page belongs to client 1. This keeps its GSTR-3B summary correct now that
-- other clients can have purchases (same calculation as before, limited to client 1).
CREATE OR REPLACE PROCEDURE generate_gstr3b (p_period IN VARCHAR2) AS
  v_ok  NUMBER;
  v_out NUMBER;
  v_itc NUMBER;
BEGIN
  SELECT CASE WHEN REGEXP_LIKE(p_period, '^[0-9]{4}-(0[1-9]|1[0-2])$') THEN 1 ELSE 0 END INTO v_ok FROM dual;
  IF v_ok = 0 THEN
    RAISE_APPLICATION_ERROR(-20003, 'Period must be in YYYY-MM format: ' || p_period);
  END IF;
  SELECT NVL(SUM(cgst + sgst + igst), 0) INTO v_out
    FROM invoice WHERE client_id = 1 AND TO_CHAR(inv_date, 'YYYY-MM') = p_period;
  SELECT NVL(SUM(cgst + sgst + igst), 0) INTO v_itc
    FROM purchase WHERE client_id = 1 AND TO_CHAR(purchase_date, 'YYYY-MM') = p_period;
  DELETE FROM gst_return WHERE period = p_period AND return_type = 'GSTR-3B' AND client_id = 1;
  INSERT INTO gst_return (period, return_type, output_tax, itc, net_payable, client_id)
  VALUES (p_period, 'GSTR-3B', v_out, v_itc, v_out - v_itc, 1);
  COMMIT;
EXCEPTION
  WHEN OTHERS THEN
    log_error('generate_gstr3b', SQLERRM);
    RAISE;
END generate_gstr3b;
/
