"""Verifies the Module 1 database objects and prints a PASS/FAIL line for each check.
Run with the Python that has oracledb installed:  python check_module1.py"""
import os
import oracledb

conn = oracledb.connect(user=os.getenv("ORA_USER", "gstapp"), password=os.getenv("ORA_PASSWORD", "gstapp123"),
                        dsn=os.getenv("ORA_DSN", "localhost:1521/XEPDB1"))
cur = conn.cursor()
fails = 0


def check(name, ok, detail=""):
    global fails
    fails += 0 if ok else 1
    print(("PASS  " if ok else "FAIL  ") + name + ("  -> " + str(detail) if detail != "" else ""))


def one(sql, *a):
    return cur.execute(sql, a).fetchone()[0]


print("Connected as", one("select user from dual"))
check("table CLIENT exists", one("select count(*) from user_tables where table_name='CLIENT'") == 1)
check("client 1 migrated from business", one("select count(*) from client where client_id = 1") == 1,
      cur.execute("select business_name, gstin from client where client_id = 1").fetchone())
for t in ("CUSTOMER", "INVOICE", "PURCHASE", "GST_RETURN"):
    check(f"{t}.CLIENT_ID column", one("select count(*) from user_tab_columns where table_name=:1 and column_name='CLIENT_ID'", t) == 1)
check("existing invoices all linked to a client", one("select count(*) from invoice where client_id is null") == 0)
check("trigger TRG_CLIENT_AUDIT", one("select count(*) from user_triggers where trigger_name='TRG_CLIENT_AUDIT'") == 1)
check("gst_pkg valid", one("select count(*) from user_objects where object_name='GST_PKG' and status='VALID'") == 2)
check("gstin_error(valid GSTIN) is NULL", cur.execute("select gst_pkg.gstin_error('33AAAPS5555E1ZU') from dual").fetchone()[0] is None)
check("gstin_error(bad check digit)", cur.execute("select gst_pkg.gstin_error('33AAAPS5555E1Z1') from dual").fetchone()[0],
      cur.execute("select gst_pkg.gstin_error('33AAAPS5555E1Z1') from dual").fetchone()[0])
check("gstin_error(short GSTIN)", cur.execute("select gst_pkg.gstin_error('33AAA') from dual").fetchone()[0],
      cur.execute("select gst_pkg.gstin_error('33AAA') from dual").fetchone()[0])
check("gst_split intra-state CGST", one("select gst_split_amount(3500, 18, '33', '33', 'CGST') from dual") == 315)
check("gst_split intra-state IGST is 0", one("select gst_split_amount(3500, 18, '33', '33', 'IGST') from dual") == 0)
check("gst_split inter-state IGST", one("select gst_split_amount(3500, 18, '33', '29', 'IGST') from dual") == 630)
try:
    cur.execute("begin gst_pkg.validate_gstin('33AAAPS5555E1Z1'); end;")
    check("validate_gstin raises e_invalid_gstin", False)
except oracledb.Error as e:
    check("validate_gstin raises e_invalid_gstin (ORA-20010)", "ORA-20010" in str(e), str(e).splitlines()[0])
bad = cur.execute("select object_name from user_objects where status <> 'VALID'").fetchall()
check("no invalid objects", not bad, bad or "")
print("\nALL CHECKS PASSED" if fails == 0 else f"\n{fails} CHECK(S) FAILED")
conn.close()
