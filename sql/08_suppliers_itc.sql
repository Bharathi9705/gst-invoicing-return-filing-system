-- Suppliers, ITC ledger and ITC reconciliation, plus application settings.
-- SAFE and incremental: keeps all existing data. Requires 01-07.

-- ===== 1. Suppliers (per client) =====
CREATE TABLE supplier (
  supplier_id   NUMBER GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  client_id     NUMBER DEFAULT 1 NOT NULL REFERENCES client (client_id),
  name          VARCHAR2(150) NOT NULL,
  gstin         VARCHAR2(15)  NOT NULL,
  state_code    VARCHAR2(2)   NOT NULL,
  address       VARCHAR2(250),
  contact_name  VARCHAR2(100),
  contact_phone VARCHAR2(20),
  contact_email VARCHAR2(120),
  status        VARCHAR2(10) DEFAULT 'ACTIVE' NOT NULL,
  created_on    DATE DEFAULT SYSDATE NOT NULL,
  CONSTRAINT uq_supplier_client_gstin UNIQUE (client_id, gstin),
  CONSTRAINT ck_supplier_status CHECK (status IN ('ACTIVE', 'INACTIVE'))
)
/

ALTER TABLE purchase ADD (supplier_id NUMBER)
/
ALTER TABLE purchase ADD CONSTRAINT fk_purchase_supplier FOREIGN KEY (supplier_id) REFERENCES supplier (supplier_id)
/
CREATE INDEX ix_supplier_client ON supplier (client_id)
/

-- existing purchase bills become suppliers (no data is changed or removed)
INSERT INTO supplier (client_id, name, gstin, state_code)
SELECT p.client_id, MIN(p.supplier_name), p.supplier_gstin, SUBSTR(p.supplier_gstin, 1, 2)
  FROM purchase p
 WHERE NOT EXISTS (SELECT 1 FROM supplier s WHERE s.client_id = p.client_id AND s.gstin = p.supplier_gstin)
 GROUP BY p.client_id, p.supplier_gstin
/

UPDATE purchase p
   SET supplier_id = (SELECT s.supplier_id FROM supplier s
                       WHERE s.client_id = p.client_id AND s.gstin = p.supplier_gstin)
 WHERE p.supplier_id IS NULL
/

CREATE OR REPLACE TRIGGER trg_supplier_audit
AFTER INSERT OR UPDATE OR DELETE ON supplier
FOR EACH ROW
BEGIN
  IF INSERTING THEN
    log_audit('SUPPLIER', 'INSERT', :NEW.supplier_id, NULL,
      'client=' || :NEW.client_id || ', name=' || :NEW.name || ', gstin=' || :NEW.gstin);
  ELSIF UPDATING THEN
    log_audit('SUPPLIER', 'UPDATE', :NEW.supplier_id,
      'name=' || :OLD.name || ', gstin=' || :OLD.gstin || ', status=' || :OLD.status,
      'name=' || :NEW.name || ', gstin=' || :NEW.gstin || ', status=' || :NEW.status);
  ELSE
    log_audit('SUPPLIER', 'DELETE', :OLD.supplier_id, 'name=' || :OLD.name || ', gstin=' || :OLD.gstin, NULL);
  END IF;
END;
/

-- ===== 2. ITC ledger =====
-- Eligible-credit entries as shown to the client (for example the auto-drafted ITC statement).
-- Entered manually or imported from CSV. The application does not fetch anything from the GST portal.
CREATE TABLE itc_ledger (
  ledger_id      NUMBER GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  client_id      NUMBER NOT NULL REFERENCES client (client_id),
  supplier_gstin VARCHAR2(15) NOT NULL,
  invoice_no     VARCHAR2(30) NOT NULL,
  invoice_date   DATE NOT NULL,
  taxable_value  NUMBER(14,2) NOT NULL,
  cgst           NUMBER(14,2) DEFAULT 0 NOT NULL,
  sgst           NUMBER(14,2) DEFAULT 0 NOT NULL,
  igst           NUMBER(14,2) DEFAULT 0 NOT NULL,
  source         VARCHAR2(12) DEFAULT 'MANUAL' NOT NULL,
  created_on     DATE DEFAULT SYSDATE NOT NULL,
  CONSTRAINT uq_itc_ledger UNIQUE (client_id, supplier_gstin, invoice_no),
  CONSTRAINT ck_itc_source CHECK (source IN ('MANUAL', 'CSV_IMPORT'))
)
/
CREATE INDEX ix_itc_ledger_client ON itc_ledger (client_id)
/

-- ===== 3. Settings =====
CREATE TABLE app_setting (
  setting_key   VARCHAR2(40) PRIMARY KEY,
  setting_value VARCHAR2(200) NOT NULL,
  updated_on    DATE DEFAULT SYSDATE NOT NULL
)
/
INSERT INTO app_setting (setting_key, setting_value)
SELECT k, v FROM (
  SELECT 'FIRM_NAME' k, 'GST Compliance Suite' v FROM dual
  UNION ALL SELECT 'GSTR1_DUE_DAY', '11' FROM dual
  UNION ALL SELECT 'GSTR3B_DUE_DAY', '20' FROM dual
  UNION ALL SELECT 'ITC_TOLERANCE', '1' FROM dual) d
 WHERE NOT EXISTS (SELECT 1 FROM app_setting s WHERE s.setting_key = d.k)
/

-- ===== 4. ITC reconciliation view =====
-- Statuses: MATCHED, MISMATCH_TAXABLE, MISMATCH_TAX (same GSTIN and invoice number, different amounts),
-- MISMATCH_INVOICE_NO (same GSTIN and amounts, different invoice number),
-- MISMATCH_GSTIN (same invoice number and taxable value, different GSTIN),
-- MISSING_IN_LEDGER (purchase with no ledger entry: NOT EXISTS), NOT_IN_BOOKS (ledger entry with no purchase: NOT EXISTS)
CREATE OR REPLACE VIEW v_itc_recon AS
WITH t AS (SELECT NVL(MAX(TO_NUMBER(setting_value)), 1) tol FROM app_setting WHERE setting_key = 'ITC_TOLERANCE')
-- 1) purchases that have a ledger entry with the same supplier GSTIN and invoice number
SELECT p.client_id, p.purchase_id, l.ledger_id, p.supplier_gstin AS gstin, p.bill_no AS invoice_no,
       TO_CHAR(p.purchase_date, 'YYYY-MM') AS period, p.purchase_date AS inv_date,
       p.taxable_value AS book_taxable, (p.cgst + p.sgst + p.igst) AS book_tax,
       l.taxable_value AS ledger_taxable, (l.cgst + l.sgst + l.igst) AS ledger_tax,
       CASE WHEN ABS(p.taxable_value - l.taxable_value) > t.tol THEN 'MISMATCH_TAXABLE'
            WHEN ABS((p.cgst + p.sgst + p.igst) - (l.cgst + l.sgst + l.igst)) > t.tol THEN 'MISMATCH_TAX'
            ELSE 'MATCHED' END AS status
  FROM purchase p
  CROSS JOIN t
  JOIN itc_ledger l ON l.client_id = p.client_id
                   AND UPPER(TRIM(l.supplier_gstin)) = UPPER(TRIM(p.supplier_gstin))
                   AND UPPER(TRIM(l.invoice_no)) = UPPER(TRIM(p.bill_no))
UNION ALL
-- 2) supplier invoices missing from the ITC ledger (NOT EXISTS), with hints for possible mismatches
SELECT p.client_id, p.purchase_id, NULL, p.supplier_gstin, p.bill_no,
       TO_CHAR(p.purchase_date, 'YYYY-MM'), p.purchase_date,
       p.taxable_value, (p.cgst + p.sgst + p.igst), NULL, NULL,
       CASE WHEN EXISTS (SELECT 1 FROM itc_ledger l2
                          WHERE l2.client_id = p.client_id
                            AND UPPER(TRIM(l2.supplier_gstin)) = UPPER(TRIM(p.supplier_gstin))
                            AND ABS(l2.taxable_value - p.taxable_value) <= t.tol
                            AND ABS((l2.cgst + l2.sgst + l2.igst) - (p.cgst + p.sgst + p.igst)) <= t.tol)
            THEN 'MISMATCH_INVOICE_NO'
            WHEN EXISTS (SELECT 1 FROM itc_ledger l3
                          WHERE l3.client_id = p.client_id
                            AND UPPER(TRIM(l3.invoice_no)) = UPPER(TRIM(p.bill_no))
                            AND ABS(l3.taxable_value - p.taxable_value) <= t.tol)
            THEN 'MISMATCH_GSTIN'
            ELSE 'MISSING_IN_LEDGER' END
  FROM purchase p
  CROSS JOIN t
 WHERE NOT EXISTS (SELECT 1 FROM itc_ledger l
                    WHERE l.client_id = p.client_id
                      AND UPPER(TRIM(l.supplier_gstin)) = UPPER(TRIM(p.supplier_gstin))
                      AND UPPER(TRIM(l.invoice_no)) = UPPER(TRIM(p.bill_no)))
UNION ALL
-- 3) ledger entries with no purchase in the books (NOT EXISTS) that are not already explained by a hint above
SELECT l.client_id, NULL, l.ledger_id, l.supplier_gstin, l.invoice_no,
       TO_CHAR(l.invoice_date, 'YYYY-MM'), l.invoice_date,
       NULL, NULL, l.taxable_value, (l.cgst + l.sgst + l.igst), 'NOT_IN_BOOKS'
  FROM itc_ledger l
  CROSS JOIN t
 WHERE NOT EXISTS (SELECT 1 FROM purchase p
                    WHERE p.client_id = l.client_id
                      AND UPPER(TRIM(p.supplier_gstin)) = UPPER(TRIM(l.supplier_gstin))
                      AND UPPER(TRIM(p.bill_no)) = UPPER(TRIM(l.invoice_no)))
   AND NOT EXISTS (SELECT 1 FROM purchase p2
                    WHERE p2.client_id = l.client_id
                      AND UPPER(TRIM(p2.supplier_gstin)) = UPPER(TRIM(l.supplier_gstin))
                      AND ABS(p2.taxable_value - l.taxable_value) <= t.tol
                      AND ABS((p2.cgst + p2.sgst + p2.igst) - (l.cgst + l.sgst + l.igst)) <= t.tol)
   AND NOT EXISTS (SELECT 1 FROM purchase p3
                    WHERE p3.client_id = l.client_id
                      AND UPPER(TRIM(p3.bill_no)) = UPPER(TRIM(l.invoice_no))
                      AND ABS(p3.taxable_value - l.taxable_value) <= t.tol)
/
