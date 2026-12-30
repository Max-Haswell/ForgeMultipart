#!/usr/bin/env python3
"""Compose the body of a GitHub Release.

Usage:  python3 tools/release_notes.py <tag>  > notes.md

The release page always has the same two sections:

    1. "Внесённые изменения" - a table of changes: #, description, link to the commit.
       If release-notes/<tag>.md exists, its content is used instead (that is where a
       hand-written, grouped table lives, e.g. for the first release of a fork, whose
       history reaches back into upstream). Otherwise the table is generated from the
       git history between the previous version tag and <tag>.
    2. "Установка" - how to install the jars from the release.

The page ends with the compare link to the previous release, when there is one.

Environment: GITHUB_REPOSITORY (owner/repo) - defaults to Max-Haswell/ForgeMultipart.
"""

import os
import re
import subprocess
import sys

REPO = os.environ.get("GITHUB_REPOSITORY", "Max-Haswell/ForgeMultipart")
MC_VERSION = "1.7.10"
FORGE_VERSION = "10.13.4.1614"
# The version FML compares dependency ranges against; it deliberately differs from the release name.
MOD_VERSION = "2.0.0"
AUTO_LIMIT = 40  # never list the whole history on the page
FORK_TAG = re.compile(r"^v\d+$")  # fork releases are v1, v2, v3 … (upstream tags look like 2.1.0)


def git(*args: str) -> str:
    return subprocess.check_output(["git", *args], text=True).strip()


def previous_tag(tag: str) -> str:
    """The highest version tag reachable from <tag>, excluding <tag> itself."""
    # The tag may not exist yet when the notes are previewed locally, so resolve it to a commit
    # first and fall back to HEAD.
    target = resolve(tag) or "HEAD"

    try:
        tags = git("tag", "--sort=-v:refname", "--merged", target).splitlines()
    except subprocess.CalledProcessError:
        return ""
    for candidate in tags:
        if candidate and candidate != tag and FORK_TAG.match(candidate):
            return candidate
    return ""


def resolve(revision: str) -> str:
    """The commit a tag points at, or "" when it does not exist (yet)."""
    try:
        return git("rev-parse", "--verify", "--quiet", revision + "^{commit}")
    except subprocess.CalledProcessError:
        return ""


def commit_rows(tag: str, prev: str) -> list[tuple[str, str, str]]:
    # Previewing the notes for a tag that is not created yet lists what HEAD has since the previous release.
    end = resolve(tag) or "HEAD"
    revision_range = f"{prev}..{end}" if prev else end
    try:
        raw = git("log", "--no-merges", "--pretty=%h%x1f%H%x1f%s", revision_range)
    except subprocess.CalledProcessError:
        return []
    rows = []
    for line in raw.splitlines():
        short, full, subject = (line.split("\x1f", 2) + ["", ""])[:3]
        subject = subject.replace("|", "\\|").strip()
        if not subject:
            continue
        rows.append((subject, short, full))
    return rows[:AUTO_LIMIT]


def auto_table(tag: str, prev: str) -> str:
    rows = commit_rows(tag, prev)
    if not rows:
        return "_Коммиты для этого релиза не найдены._\n"

    out = ["| # | Описание изменений | Коммит |", "| --- | --- | --- |"]
    for number, (subject, short, full) in enumerate(rows, start=1):
        out.append(f"| {number} | {subject} | [{short}](https://github.com/{REPO}/commit/{full}) |")
    return "\n".join(out) + "\n"


def curated_notes(tag: str) -> str:
    path = os.path.join("release-notes", f"{tag}.md")
    if os.path.exists(path):
        with open(path, encoding="utf-8") as handle:
            return handle.read().strip() + "\n"
    return ""


def install_section(tag: str) -> str:
    jar = f"ForgeMultipart-{tag}.jar"
    return f"""## Установка

1. Скачайте `{jar}` (раздел Assets ниже).
2. Поместите его в папку `mods/` профиля Minecraft {MC_VERSION} (Forge {FORGE_VERSION} или новее, Java 8). Это
   библиотека: своих блоков и предметов у неё нет, но без неё не запустятся моды, которые её используют.
3. В `mods/` кладите только `{jar}`: `-dev` — деобфусцированный артефакт для компиляции аддонов,
   `-sources` — исходники. Для игры они не нужны.
4. Версия мода внутри jar — `{MOD_VERSION}`, она не совпадает с именем релиза: аддоны объявляют диапазон
   `ForgeMultipart@[{MOD_VERSION},)`, и он должен продолжать выполняться.
"""


def main() -> int:
    if len(sys.argv) != 2:
        print(__doc__, file=sys.stderr)
        return 2
    tag = sys.argv[1]
    prev = previous_tag(tag)

    body = ["## Внесённые изменения"]
    body.append("")
    curated = curated_notes(tag)
    body.append(curated if curated else auto_table(tag, prev))
    body.append("")
    body.append(install_section(tag))
    if prev:
        body.append(
            f"---\n\nПолный список коммитов: "
            f"[{prev}...{tag}](https://github.com/{REPO}/compare/{prev}...{tag})"
        )
    print("\n".join(body))
    return 0


if __name__ == "__main__":
    sys.exit(main())
