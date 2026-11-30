#!/usr/bin/env python3
"""Affiche en Markdown la couverture de lignes de chaque rapport déjà généré.

Usage : python3 scripts/coverage_summary.py   (depuis la racine du dépôt)
Les rapports absents sont simplement ignorés. Objectif indicatif : 70 %.
"""
import csv
import json
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
TARGET = 70.0

JACOCO = {
    "Back-end — tests unitaires": "backend/build/reports/jacoco/unit/jacoco.csv",
    "Back-end — tests d'intégration": "backend/build/reports/jacoco/integration/jacoco.csv",
    "Back-end — unitaires + intégration": "backend/build/reports/jacoco/all/jacoco.csv",
    "Back-end — bout en bout": "backend/build/reports/jacoco/e2e/jacoco.csv",
}
ISTANBUL = {
    "Front-end — tests unitaires": "frontend/coverage/unit/coverage-summary.json",
    "Front-end — bout en bout": "frontend/coverage/e2e/coverage-summary.json",
}


def jacoco_lines(path: Path) -> tuple[int, int]:
    covered = total = 0
    with path.open(newline="") as handle:
        for row in csv.DictReader(handle):
            covered += int(row["LINE_COVERED"])
            total += int(row["LINE_COVERED"]) + int(row["LINE_MISSED"])
    return covered, total


def istanbul_lines(path: Path) -> tuple[int, int]:
    lines = json.loads(path.read_text())["total"]["lines"]
    return lines["covered"], lines["total"]


def main() -> int:
    rows = []
    for label, relative in JACOCO.items():
        if (ROOT / relative).exists():
            rows.append((label, *jacoco_lines(ROOT / relative)))
    for label, relative in ISTANBUL.items():
        if (ROOT / relative).exists():
            rows.append((label, *istanbul_lines(ROOT / relative)))
    if not rows:
        print("Aucun rapport de couverture trouvé.", file=sys.stderr)
        return 1
    print("| Rapport | Lignes couvertes | Couverture | Objectif 70 % |")
    print("|---|---|---|---|")
    for label, covered, total in rows:
        percent = 100 * covered / total if total else 0.0
        status = "atteint" if percent >= TARGET else "non atteint"
        print(f"| {label} | {covered} / {total} | {percent:.1f} % | {status} |")
    return 0


if __name__ == "__main__":
    sys.exit(main())
