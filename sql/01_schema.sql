-- Run as GSTAPP user
CREATE TABLE business (
  business_id NUMBER PRIMARY KEY,
  gstin       VARCHAR2(15) NOT NULL,
  name        VARCHAR2(100) NOT NULL,
  state_code  VARCHAR2(2)  NOT NULL,
  address     VARCHAR2(200)
);

CREATE TABLE customer (
  customer_id NUMBER GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  name        VARCHAR2(100) NOT NULL,
  gstin       VARCHAR2(15),              -- NULL = unregistered (B2C)
  state_code  VARCHAR2(2) NOT NULL,
  address     VARCHAR2(200)
);

CREATE TABLE product (
  product_id  NUMBER GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  name        VARCHAR2(100) NOT NULL,
  hsn_code    VARCHAR2(8)   NOT NULL,
  unit_price  NUMBER(12,2)  NOT NULL CHECK (unit_price >= 0),
  gst_rate    NUMBER(5,2)   NOT NULL CHECK (gst_rate BETWEEN 0 AND 100)
);

CREATE TABLE invoice (
  invoice_id      NUMBER GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  inv_no          VARCHAR2(30) UNIQUE,
  inv_date        DATE DEFAULT SYSDATE NOT NULL,
  customer_id     NUMBER NOT NULL REFERENCES customer(customer_id),
  place_of_supply VARCHAR2(2) NOT NULL,
  taxable_total   NUMBER(14,2) DEFAULT 0,
  cgst            NUMBER(14,2) DEFAULT 0,
  sgst            NUMBER(14,2) DEFAULT 0,
  igst            NUMBER(14,2) DEFAULT 0,
  grand_total     NUMBER(14,2) DEFAULT 0
);

CREATE TABLE invoice_item (
  item_id       NUMBER GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  invoice_id    NUMBER NOT NULL REFERENCES invoice(invoice_id) ON DELETE CASCADE,
  product_id    NUMBER NOT NULL REFERENCES product(product_id),
  qty           NUMBER(10,2) NOT NULL CHECK (qty > 0),
  rate          NUMBER(12,2) NOT NULL,
  gst_rate      NUMBER(5,2)  NOT NULL,
  taxable_value NUMBER(14,2) DEFAULT 0,
  cgst          NUMBER(14,2) DEFAULT 0,
  sgst          NUMBER(14,2) DEFAULT 0,
  igst          NUMBER(14,2) DEFAULT 0
);

CREATE TABLE purchase (
  purchase_id    NUMBER GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  supplier_name  VARCHAR2(100) NOT NULL,
  supplier_gstin VARCHAR2(15)  NOT NULL,
  bill_no        VARCHAR2(30)  NOT NULL,
  purchase_date  DATE NOT NULL,
  taxable_value  NUMBER(14,2) NOT NULL,
  cgst           NUMBER(14,2) DEFAULT 0,
  sgst           NUMBER(14,2) DEFAULT 0,
  igst           NUMBER(14,2) DEFAULT 0
);

CREATE TABLE gst_return (
  return_id   NUMBER GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  period      VARCHAR2(7) NOT NULL,       -- 'YYYY-MM'
  return_type VARCHAR2(10) NOT NULL,
  output_tax  NUMBER(14,2),
  itc         NUMBER(14,2),
  net_payable NUMBER(14,2),               -- negative = credit carried forward
  generated_on DATE DEFAULT SYSDATE
);

CREATE SEQUENCE inv_seq START WITH 1 INCREMENT BY 1 NOCACHE;
