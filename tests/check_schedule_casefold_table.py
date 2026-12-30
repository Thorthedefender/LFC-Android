"""Read-only reproducibility check for the public schedule search table."""
from pathlib import Path
import re
import unicodedata

def main():
    if unicodedata.unidata_version != "15.0.0":
        raise SystemExit("Unicode 15.0.0 data is required for this exact table check.")
    path = Path(__file__).resolve().parents[1] / "src/main/java/lfc/android/ScheduleSearchFold.java"
    source = path.read_text(encoding="utf-8")
    keys = re.search(r"int\[\] KEYS=\{(.*?)\};", source, re.S).group(1)
    values = re.search(r"String\[\] VALUES=\{(.*?)\};", source, re.S).group(1)
    actual_keys = [int(item, 16) for item in re.findall(r"0x[0-9a-f]+", keys)]
    actual_values = [bytes.fromhex(item.replace(r"\u", "")).decode("utf-16-be")
                     for item in re.findall(r'"((?:\\u[0-9a-f]{4})+)"', values)]
    expected = [(cp, chr(cp).casefold()) for cp in range(0x110000)
                if chr(cp).casefold() != chr(cp)]
    if list(zip(actual_keys, actual_values)) != expected or len(actual_keys) != len(actual_values):
        raise SystemExit("Public schedule casefold table differs from exact Unicode 15.0.0 data.")
    print(f"{len(expected)} exact Unicode 15.0.0 full case-fold mappings verified.")

if __name__ == "__main__":
    main()
