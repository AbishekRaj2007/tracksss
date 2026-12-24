"""Mirror Android's merchant catalog for backup imports on macOS."""
import json
import re
from pathlib import Path

desktop = Path(__file__).resolve().parent
source = desktop.parent / "core/src/main/kotlin/app/tracksss/core/categorise/Categoriser.kt"
brands, shops = source.read_text().split("private val shopWords", 1)
brands = brands.split("private val brands", 1)[1]
shops = shops.split("private fun Map", 1)[0]
catalog = []
for block, joined in [(brands, True), (shops, False)]:
    for category, literals in re.findall(
        r'BuiltInCategory\.(\w+) to\s*((?:"[^"]*"\s*(?:\+\s*)?)+)', block
    ):
        for word in "".join(re.findall(r'"([^"]*)"', literals)).split(", "):
            catalog.append({"name": word, "category": category, "joined": joined})
path = desktop / "Sources/TracksssLedger/Resources/merchant-rules.json"
path.write_text(json.dumps(catalog, indent=2) + "\n")
