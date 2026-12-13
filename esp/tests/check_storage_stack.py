"""Check actual GCC storage stack frames, not source-level buffer guesses."""
import argparse
from pathlib import Path

def check(build):
    files = list(Path(build).rglob("*storage*.su"))
    if not files:
        raise ValueError("Missing GCC storage stack-usage report")
    frames = {}
    for path in files:
        for line in path.read_text(encoding="utf-8", errors="replace").splitlines():
            parts = line.rsplit("\t", 2)
            if len(parts) != 3 or not parts[1].isdigit():
                continue
            for name in ("validateGzip(", "Storage::commit(", "Storage::read(", "Storage::Storage("):
                if name in parts[0]:
                    if "dynamic" in parts[2] and "bounded" not in parts[2]:
                        raise ValueError("Unbounded storage stack frame: " + name)
                    frames[name] = max(frames.get(name, 0), int(parts[1]))
    for name in ("validateGzip(", "Storage::commit(", "Storage::read(", "Storage::Storage("):
        if name not in frames:
            raise ValueError("Missing measured function: " + name)
        if frames[name] > 2048:
            raise ValueError(f"Storage stack budget exceeded: {name} {frames[name]} > 2048 bytes")
    print("PASS measured storage stack budgets: " + ", ".join(f"{k}{v} B" for k, v in frames.items()))

if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--build-dir", required=True)
    check(parser.parse_args().build_dir)
