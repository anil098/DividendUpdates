import csv
import json
import re
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]

NSE_PATH = Path("/Users/anilkumar/Downloads/EQUITY_L.csv")
BSE_PATH = Path("/Users/anilkumar/Downloads/List_of_companies.csv")
OUT_PATH = ROOT / "app" / "src" / "main" / "assets" / "symbols.json"

def normalize_name(name: str) -> str:
    name = name.lower()
    name = re.sub(r"[^a-z0-9 ]", " ", name)
    name = re.sub(r"\b(limited|ltd|ltd\.|private|pvt|pvt\.|india|industries|industry|co|company|corp|corporation|plc)\b", "", name)
    name = re.sub(r"\s+", " ", name).strip()
    return name

def read_nse(path: Path):
    rows = []
    with path.open(newline="", encoding="utf-8") as f:
        reader = csv.DictReader(f)
        for r in reader:
            symbol = r.get("SYMBOL", "").strip()
            name = r.get("NAME OF COMPANY", "").strip()
            if not symbol or not name:
                continue
            rows.append({
                "symbol": symbol,
                "name": name,
                "exchange": "NSE"
            })
    return rows

def read_bse(path: Path):
    rows = []
    with path.open(newline="", encoding="utf-8") as f:
        reader = csv.DictReader(f)
        for r in reader:
            name = (r.get("Security Name") or "").strip()
            scrip = (r.get("Scrip code") or "").strip()
            if not name or not scrip:
                continue
            rows.append({
                "symbol": scrip,
                "name": name,
                "exchange": "BSE"
            })
    return rows

def main():
    nse = read_nse(NSE_PATH)
    bse = read_bse(BSE_PATH)
    all_rows = nse + bse
    output = []
    for r in all_rows:
        output.append({
            "symbol": r["symbol"],
            "name": r["name"],
            "exchange": r["exchange"],
            "norm": normalize_name(r["name"])
        })

    OUT_PATH.parent.mkdir(parents=True, exist_ok=True)
    OUT_PATH.write_text(json.dumps(output, ensure_ascii=False))
    print(f"Wrote {len(output)} records to {OUT_PATH}")

if __name__ == "__main__":
    main()
