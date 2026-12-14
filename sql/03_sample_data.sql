-- All GSTINs / names below are FAKE sample data (check digits are valid, so they pass validation). GST rates are samples: verify current rates.
INSERT INTO business VALUES (1, '33ABCDE1234F1Z7', 'ASGBAK Traders', '33', 'Coimbatore, Tamil Nadu');

INSERT INTO customer (name, gstin, state_code, address) VALUES ('Kovai Stationers', '33AAAPK1111A1ZY', '33', 'Coimbatore');
INSERT INTO customer (name, gstin, state_code, address) VALUES ('Bangalore Office Supplies', '29AAACB2222B1ZF', '29', 'Bengaluru');
INSERT INTO customer (name, gstin, state_code, address) VALUES ('Kerala Mart', '32AAACK3333C1ZB', '32', 'Kochi');
INSERT INTO customer (name, gstin, state_code, address) VALUES ('Walk-in Customer', NULL, '33', 'Coimbatore');
INSERT INTO customer (name, gstin, state_code, address) VALUES ('Delhi Retail Hub', '07AAACD4444D1Z3', '07', 'New Delhi');

INSERT INTO product (name, hsn_code, unit_price, gst_rate) VALUES ('Notebook (200 pages)', '4820', 60, 5);
INSERT INTO product (name, hsn_code, unit_price, gst_rate) VALUES ('Ball Pen (box of 10)', '9608', 100, 18);
INSERT INTO product (name, hsn_code, unit_price, gst_rate) VALUES ('Printer Paper A4 (ream)', '4802', 350, 18);
INSERT INTO product (name, hsn_code, unit_price, gst_rate) VALUES ('Desk Organizer', '3926', 450, 18);
INSERT INTO product (name, hsn_code, unit_price, gst_rate) VALUES ('Exercise Book (exempt sample)', '4901', 40, 0);
COMMIT;
