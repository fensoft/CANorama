"""Check actual legacy TWAI ELF placement, not linker-fragment spelling.

Usage: python check_iram.py firmware.elf path/to/riscv32-esp-elf-objdump.exe
Indirect application callbacks and their data remain the caller's responsibility.
"""
import re
import subprocess
import sys


def check(elf, objdump):
    def dump(*args):
        return subprocess.check_output([objdump, *args, elf], text=True)

    symbols = {}
    for line in dump("-t").splitlines():
        fields = line.split()
        if len(fields) >= 6 and fields[2] == "F":
            symbols[fields[-1]] = fields[3]

    required = ("_node_isr_main", "_node_start_trans", "_node_parse_rx",
                "twai_node_receive_from_isr")
    errors = []
    for name in required:
        section = symbols.get(name)
        if section != ".iram0.text":
            errors.append(f"{name}: expected .iram0.text, got {section!r}")
        # Inspect actual direct callees, including any compiler-emitted helpers.
        # Register-indirect callbacks cannot be resolved from static disassembly.
        disassembly = dump("-d", f"--disassemble={name}")
        for line in disassembly.splitlines():
            if re.search(r"\b(?:jalr?|jr?|tail|call)\s", line):
                target = re.search(r"<([^>+]+)(?:\+[^>]*)?>", line)
                if target and symbols.get(target[1], "").startswith(".flash"):
                    errors.append(f"{name}: flash callee {target[1]}")
    helper = symbols.get("rt3_twai_tx_status_is_success")
    if helper is not None and helper != ".iram0.text":
        errors.append(f"TX result helper was not inlined and is in {helper}")
    if errors:
        raise SystemExit("TWAI IRAM check failed:\n" + "\n".join(errors))
    print("TWAI IRAM check passed: four entry points and direct callees")


if __name__ == "__main__":
    if len(sys.argv) != 3:
        raise SystemExit(__doc__)
    check(*sys.argv[1:])
