-- Run as GSTAPP user (SQL Developer: "Run Script" F5; SQL*Plus: @02_plsql.sql)

-- 1) Trigger: auto invoice number  INV/2026/00001
CREATE OR REPLACE TRIGGER trg_invoice_no
BEFORE INSERT ON invoice
FOR EACH ROW
WHEN (NEW.inv_no IS NULL)
BEGIN
  :NEW.inv_no := 'INV/' || TO_CHAR(SYSDATE,'YYYY') || '/' ||
                 LPAD(inv_seq.NEXTVAL, 5, '0');
END;
/

-- 2) Procedure: core GST calculation (CGST+SGST vs IGST)
CREATE OR REPLACE PROCEDURE calc_invoice_tax (p_invoice_id IN NUMBER) AS
  v_seller_state business.state_code%TYPE;
  v_pos          invoice.place_of_supply%TYPE;
BEGIN
  SELECT state_code INTO v_seller_state FROM business WHERE business_id = 1;
  SELECT place_of_supply INTO v_pos FROM invoice WHERE invoice_id = p_invoice_id;

  UPDATE invoice_item
     SET taxable_value = ROUND(qty * rate, 2),
         cgst = CASE WHEN v_seller_state = v_pos
                     THEN ROUND(qty * rate * gst_rate / 200, 2) ELSE 0 END,
         sgst = CASE WHEN v_seller_state = v_pos
                     THEN ROUND(qty * rate * gst_rate / 200, 2) ELSE 0 END,
         igst = CASE WHEN v_seller_state <> v_pos
                     THEN ROUND(qty * rate * gst_rate / 100, 2) ELSE 0 END
   WHERE invoice_id = p_invoice_id;

  UPDATE invoice
     SET (taxable_total, cgst, sgst, igst) =
         (SELECT NVL(SUM(taxable_value),0), NVL(SUM(cgst),0),
                 NVL(SUM(sgst),0), NVL(SUM(igst),0)
            FROM invoice_item WHERE invoice_id = p_invoice_id)
   WHERE invoice_id = p_invoice_id;

  UPDATE invoice
     SET grand_total = taxable_total + cgst + sgst + igst
   WHERE invoice_id = p_invoice_id;
END;
/

-- 3) Procedure: GSTR-3B style summary for a month ('YYYY-MM')
CREATE OR REPLACE PROCEDURE generate_gstr3b (p_period IN VARCHAR2) AS
  v_out NUMBER;
  v_itc NUMBER;
BEGIN
  SELECT NVL(SUM(cgst + sgst + igst), 0) INTO v_out
    FROM invoice WHERE TO_CHAR(inv_date,'YYYY-MM') = p_period;

  SELECT NVL(SUM(cgst + sgst + igst), 0) INTO v_itc
    FROM purchase WHERE TO_CHAR(purchase_date,'YYYY-MM') = p_period;

  DELETE FROM gst_return WHERE period = p_period AND return_type = 'GSTR-3B';
  INSERT INTO gst_return (period, return_type, output_tax, itc, net_payable)
  VALUES (p_period, 'GSTR-3B', v_out, v_itc, v_out - v_itc);
  COMMIT;
END;
/

-- 4) View: GSTR-1 style outward supply summary (B2B / B2C)
CREATE OR REPLACE VIEW v_gstr1_summary AS
SELECT TO_CHAR(i.inv_date,'YYYY-MM') AS period,
       CASE WHEN c.gstin IS NOT NULL THEN 'B2B' ELSE 'B2C' END AS supply_type,
       COUNT(*)            AS invoice_count,
       SUM(i.taxable_total) AS taxable_value,
       SUM(i.cgst)         AS cgst,
       SUM(i.sgst)         AS sgst,
       SUM(i.igst)         AS igst,
       SUM(i.grand_total)  AS invoice_value
  FROM invoice i JOIN customer c ON c.customer_id = i.customer_id
 GROUP BY TO_CHAR(i.inv_date,'YYYY-MM'),
          CASE WHEN c.gstin IS NOT NULL THEN 'B2B' ELSE 'B2C' END;
/
