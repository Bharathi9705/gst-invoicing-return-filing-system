"""Runs sql/01_schema.sql, 02_plsql.sql, 03_sample_data.sql as GSTAPP.
Usage:  python setup_db.py --reset                    (drops everything, rebuilds 01-09: DATA IS LOST)
        python setup_db.py --only 04_advanced.sql     (runs just that file, keeps your data)
        python setup_db.py --dry                      (only shows how SQL is split, no DB)"""
import os
import re
import sys
import oracledb

USER = os.getenv("ORA_USER", "gstapp")
PASSWORD = os.getenv("ORA_PASSWORD", "gstapp123")
DSN = os.getenv("ORA_DSN", "localhost:1521/XEPDB1")
HERE = os.path.dirname(os.path.abspath(__file__))
FILES = ["01_schema.sql", "02_plsql.sql", "03_sample_data.sql", "04_advanced.sql",
         "05_multiclient.sql", "06_gst_pkg_v2.sql", "07_auth.sql",
         "08_suppliers_itc.sql", "09_filing.sql"]
# Oracle errors that only mean "this was already applied": safe to skip on a re-run
SKIP_CODES = ("ORA-00955", "ORA-01430", "ORA-02275", "ORA-02260", "ORA-02264", "ORA-01408")
PLSQL_START = re.compile(r"^\s*(CREATE\s+(OR\s+REPLACE\s+)?(EDITIONABLE\s+)?(TRIGGER|PROCEDURE|FUNCTION|PACKAGE|TYPE)\b|BEGIN\b|DECLARE\b)", re.I)


def clean(text):
    return "\n".join(l for l in text.splitlines() if not l.strip().startswith("--"))


def split_statements(text):
    text = clean(text)
    if any(l.strip() == "/" for l in text.splitlines()):      # PL/SQL style file
        chunks, cur = [], []
        for line in text.splitlines():
            if line.strip() == "/":
                chunks.append("\n".join(cur).strip()); cur = []
            else:
                cur.append(line)
        out = []
        for c in chunks:
            if not c:
                continue
            if not PLSQL_START.match(c):          # tables, views, sequences...: drop trailing ;
                c = c.rstrip().rstrip(";")
            out.append(c)
        return out
    return [s.strip() for s in text.split(";") if s.strip()]  # plain SQL file


def reset(cur):
    for kind, q in (("TABLE", "select table_name from user_tables"),
                    ("VIEW", "select view_name from user_views"),
                    ("PACKAGE", "select object_name from user_objects where object_type='PACKAGE'"),
                    ("PROCEDURE", "select object_name from user_objects where object_type='PROCEDURE'"),
                    ("FUNCTION", "select object_name from user_objects where object_type='FUNCTION'"),
                    ("SEQUENCE", "select sequence_name from user_sequences")):
        names = [r[0] for r in cur.execute(q).fetchall()]
        for n in names:
            extra = " cascade constraints purge" if kind == "TABLE" else ""
            cur.execute(f'drop {kind} "{n}"{extra}')
            print(f"  dropped {kind} {n}")


def main():
    dry = "--dry" in sys.argv
    conn = None if dry else oracledb.connect(user=USER, password=PASSWORD, dsn=DSN)
    cur = None if dry else conn.cursor()
    if conn:
        print("Connected as", cur.execute("select user from dual").fetchone()[0])
        if "--reset" in sys.argv:
            print("Resetting...")
            reset(cur)
    errors = 0
    files = FILES
    if "--only" in sys.argv:
        files = [sys.argv[sys.argv.index("--only") + 1]]
    for f in files:
        with open(os.path.join(HERE, "sql", f), encoding="utf-8") as fh:
            text = fh.read()
        if f == "01_schema.sql" and "CREATE TABLE" not in text.upper():
            sys.exit("STOP: sql/01_schema.sql has no CREATE TABLE statements - the file was overwritten. "
                     "Restore it from the zip.")
        stmts = split_statements(text)
        print(f"\n== {f}: {len(stmts)} statements")
        for s in stmts:
            first = " ".join(s.split())[:70]
            if dry:
                print("  -", first); continue
            try:
                cur.execute(s)
                print("  OK  ", first)
            except oracledb.Error as e:
                if any(code in str(e) for code in SKIP_CODES):
                    print("  SKIP (already applied)", first)
                    continue
                errors += 1
                print("  FAIL", first, "\n       ->", str(e).strip())
    if conn:
        conn.commit()
        bad = cur.execute("select object_name, status from user_objects where status <> 'VALID'").fetchall()
        tabs = [r[0] for r in cur.execute("select table_name from user_tables order by 1").fetchall()]
        print("\nTables:", tabs)
        print("Invalid objects:", bad or "none")
        print("Customers:", cur.execute("select count(*) from customer").fetchone()[0])
        try:
            print("Clients:", cur.execute("select count(*) from client").fetchone()[0])
        except oracledb.Error:
            pass
        print("DONE with", errors, "error(s)")
        conn.close()


if __name__ == "__main__":
    main()
