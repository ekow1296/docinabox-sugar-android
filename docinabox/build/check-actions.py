#!/usr/bin/env python3
"""Supply-chain rule, second pass: parse every workflow as YAML and check each `uses`.

    check-actions.py [workflows dir]        # default: .github/workflows

The text pass (check-actions.sh) reads lines; this one reads what YAML means, so a key written any
other way is still found: quoted ("uses":, 'uses':), escaped ("\\x75ses":), an explicit key (? uses),
a merge key (<<: *anchor) or an anchor and alias. Every mapping key that means `uses` (any case,
surrounding spaces ignored) must have a value that is exactly actions/<name>[/<path>]@<40 hex>.
Fails safe: a file that does not parse, a duplicate key (YAML parsers disagree on which one wins),
a key that is not a plain string (a list or mapping as a key) or no `uses` at all fails.
Needs PyYAML (pinned with its hash in actions-guard-requirements.txt).
"""

import pathlib
import re
import sys

import yaml

OK = re.compile(r"actions/[A-Za-z0-9._-]+(/[A-Za-z0-9._-]+)*@[0-9a-f]{40}")


class StrictLoader(yaml.SafeLoader):
    """SafeLoader that refuses duplicate and non-string keys."""


def _mapping(loader: StrictLoader, node: yaml.MappingNode, deep: bool = False) -> dict:
    loader.flatten_mapping(node)   # resolves << merge keys into the mapping
    seen = set()
    out = {}
    for key_node, value_node in node.value:
        key = loader.construct_object(key_node, deep=True)
        if not isinstance(key, (str, bool, int, float)) and key is not None:
            raise yaml.constructor.ConstructorError(None, None, f"a key that is not a plain value: {key!r}",
                                                    key_node.start_mark)
        if key in seen:
            raise yaml.constructor.ConstructorError(None, None, f"duplicate key {key!r}", key_node.start_mark)
        seen.add(key)
        out[key] = loader.construct_object(value_node, deep=True)
    return out


StrictLoader.add_constructor(yaml.resolver.BaseResolver.DEFAULT_MAPPING_TAG, _mapping)


def uses_values(node, path="") -> list[tuple[str, object]]:
    found = []
    if isinstance(node, dict):
        for k, v in node.items():
            if isinstance(k, str) and k.strip().lower() == "uses":
                found.append((f"{path}/{k}", v))
            found += uses_values(v, f"{path}/{k}")
    elif isinstance(node, list):
        for i, v in enumerate(node):
            found += uses_values(v, f"{path}[{i}]")
    return found


def check(directory: str) -> int:
    files = sorted(p for p in pathlib.Path(directory).rglob("*") if p.suffix in (".yml", ".yaml"))
    bad, total = 0, 0
    for f in files:
        try:
            docs = list(yaml.load_all(f.read_text(encoding="utf-8"), Loader=StrictLoader))
        except (yaml.YAMLError, UnicodeDecodeError) as e:
            print(f"{f}: cannot be read as YAML: {e}".replace("\n", " "))
            bad += 1
            continue
        for doc in docs:
            for where, value in uses_values(doc):
                total += 1
                if not (isinstance(value, str) and OK.fullmatch(value)):
                    print(f"{f}: {where}: {value!r}")
                    bad += 1
    if total == 0 and not bad:
        print(f"::error::no actions found in {directory}: is the guard looking in the right place?")
        return 1
    if bad:
        print("::error::Use only actions/* pinned to a full 40-character commit SHA (YAML check)")
        return 1
    print(f"All {total} actions are GitHub-made and pinned to a commit SHA (YAML check).")
    return 0


if __name__ == "__main__":
    sys.exit(check(sys.argv[1] if len(sys.argv) > 1 else ".github/workflows"))
