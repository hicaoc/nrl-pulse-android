#!/usr/bin/env python3
import re
from pathlib import Path

SOURCE = Path("/Users/caocheng/Documents/PTTApp-ios/Packages/PTTInfra/Tests/PTTInfraTests/AMBEPlusVocoderTests.swift")
TARGET = Path("core/codec/src/test/cpp/ambe_vectors.inc")


def main():
    text = SOURCE.read_text(encoding="utf-8")
    ambe_block = text.split("private let referenceAMBE", 1)[1].split("private let referenceDecodedPCM", 1)[0]
    ambe_values = [int(value, 16) for value in re.findall(r"0x([0-9a-fA-F]{2})", ambe_block)]
    if len(ambe_values) != 36:
        raise ValueError(f"Expected 36 AMBE bytes, found {len(ambe_values)}")
    decoded_block = text.split("private let referenceDecodedPCM", 1)[1].split("private func referencePCM", 1)[0]
    arrays = re.findall(r"\[([^\[\]]+)\]", decoded_block)
    decoded = [[int(value) for value in re.findall(r"-?\d+", array)] for array in arrays]
    decoded = [array for array in decoded if len(array) > 100]
    if [len(array) for array in decoded] != [160, 160]:
        raise ValueError(f"Unexpected decoded PCM sizes: {[len(array) for array in decoded]}")

    def rows(values, formatter, per_row=12):
        return "\n".join(
            "        " + ",".join(formatter(value) for value in values[index:index + per_row]) + ","
            for index in range(0, len(values), per_row)
        )

    output = ["static const AMBE referenceAMBE[] = {"]
    for frame in range(4):
        output.append("    AMBE{")
        output.append(rows(ambe_values[frame * 9:(frame + 1) * 9], lambda value: f"0x{value:02x}", 9))
        output.append("    },")
    output.append("};\n")
    output.append("static const PCM referenceDecoded[] = {")
    for array in decoded:
        output.append("    PCM{")
        output.append(rows(array, str, 16))
        output.append("    },")
    output.append("};\n")
    TARGET.write_text("\n".join(output), encoding="utf-8")
    print(f"Wrote {TARGET} with 4 AMBE frames and two 160-sample PCM vectors.")


if __name__ == "__main__":
    main()
