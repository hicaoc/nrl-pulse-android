#!/usr/bin/env python3
import re
from pathlib import Path

source = Path("/Users/caocheng/Documents/PTTApp-ios/Packages/PTTInfra/Sources/PTTInfra/Audio/MDC1200Encoder.swift")
target = Path("core/codec/src/main/kotlin/com/nrlptt/pttapp/codec/MdcSineTable.kt")
text = source.read_text(encoding="utf-8")
block = text.split("sineTable = [", 1)[1].split("]", 1)[0]
values = [int(value) for value in re.findall(r"-?\d+", block)]
if len(values) != 256:
    raise ValueError(f"Expected 256 sine values, found {len(values)}")
rows = []
for index in range(0, len(values), 16):
    rows.append("    " + ", ".join(str(value) for value in values[index:index + 16]) + ",")
content = "package com.nrlptt.pttapp.codec\n\ninternal val MDC_SINE_TABLE = shortArrayOf(\n" + "\n".join(rows) + "\n)\n"
target.write_text(content, encoding="utf-8")
print(f"Wrote {target} with {len(values)} reference sine samples.")
