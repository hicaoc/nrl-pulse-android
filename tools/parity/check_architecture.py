#!/usr/bin/env python3
import argparse
import re
from pathlib import Path

PROJECT_PATTERN = re.compile(r"project\(\"(:[^\"]+)\"\)")
INCLUDE_PATTERN = re.compile(r"include\(([^)]+)\)", re.S)
QUOTED_MODULE_PATTERN = re.compile(r"\"(:[A-Za-z0-9_:\-]+)\"")
PURE_MODULES = ["core/common", "core/model", "core/protocol"]


def find_cycles(graph):
    cycles = set()
    state = {}
    stack = []

    def canonical(cycle):
        values = cycle[:-1]
        rotations = [tuple(values[index:] + values[:index]) for index in range(len(values))]
        return min(rotations)

    def visit(node):
        state[node] = 1
        stack.append(node)
        for dependency in graph.get(node, []):
            if dependency not in graph:
                continue
            if state.get(dependency, 0) == 0:
                visit(dependency)
            elif state.get(dependency) == 1:
                start = stack.index(dependency)
                cycles.add(canonical(stack[start:] + [dependency]))
        stack.pop()
        state[node] = 2

    for node in graph:
        if state.get(node, 0) == 0:
            visit(node)
    return [list(cycle) for cycle in sorted(cycles)]


def check_pure_sources(android_root, pure_modules):
    root = Path(android_root)
    errors = []
    for module in pure_modules:
        source_root = root / module / "src/main"
        if not source_root.exists():
            continue
        for path in source_root.rglob("*.kt"):
            for line_number, line in enumerate(path.read_text(encoding="utf-8").splitlines(), 1):
                if re.match(r"\s*import\s+android(?:x)?\.", line):
                    errors.append(
                        f"Android dependency in pure module: {path.relative_to(root)}:{line_number}"
                    )
    return errors


def read_project_graph(android_root):
    root = Path(android_root)
    graph = {}
    for build_file in root.glob("**/build.gradle.kts"):
        if any(part in {".tools", "build", ".gradle"} for part in build_file.parts):
            continue
        module_path = build_file.parent.relative_to(root)
        module = ":" + ":".join(module_path.parts) if module_path.parts else ":"
        dependencies = PROJECT_PATTERN.findall(build_file.read_text(encoding="utf-8"))
        graph[module] = dependencies
    return graph


def validate(android_root):
    graph = read_project_graph(android_root)
    errors = ["dependency cycle: " + " -> ".join(cycle) for cycle in find_cycles(graph)]
    errors += check_pure_sources(android_root, PURE_MODULES)
    return errors


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--android-root", default=".")
    args = parser.parse_args()
    errors = validate(args.android_root)
    for error in errors:
        print(error)
    if errors:
        return 1
    print("Architecture dependency and pure-source checks passed.")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
