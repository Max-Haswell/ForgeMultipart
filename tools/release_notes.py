#!/usr/bin/env python3
"""Compose the body of a GitHub Release.

Usage:  python3 tools/release_notes.py <tag>  > notes.md

The page has one fixed shape, and every release uses it unchanged:

    ### Внесённые изменения

    <table: # | description | commit link>

    ---

    ### Установка

    1. download ...
    2. drop into mods/ ...
    3. only the plain jar goes into mods/ ...
    4. the mod version inside the jar, which build.gradle derives from the tag (v4 -> 4.0.0) ...

The table is release-notes/<tag>.md when that file exists (hand-written, grouped,
Russian), and otherwise the git history between the previous version tag and <tag>.
Nothing else goes on the page: no compare link, no summary above the table, no
auto-generated "What's Changed" block.

Environment: GITHUB_REPOSITORY (owner/repo) - defaults to Max-Haswell/ForgeMultipart.
"""

import os
import re
import subprocess
import sys

REPO = os.environ.get("GITHUB_REPOSITORY", "Max-Haswell/ForgeMultipart")
MC_VERSION = "1.7.10"
ARTIFACT = "Forge.Multipart"  # the archive base name build.gradle sets
FORGE_VERSION = "10.13.4.1614"
# The version FML compares dependency ranges against; it deliberately differs from the release name.
MOD_VERSION = "2.0.0"
AUTO_LIMIT = 40  # never list the whole history on the page
# Tags released before v5 were built while the mod version was a hand-maintained literal in Tags.java and mcmod.info.
LEGACY_MOD_VERSIONS = {"v1": "2.0.0", "v2": "2.0.0", "v3": "2.0.0", "v4": "2.0.0"}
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


def mod_version(tag: str) -> str:
    """The version the mod reports to FML: the tag in semver form (v4 -> 4.0.0), as build.gradle derives it."""
    if tag in LEGACY_MOD_VERSIONS:
        return LEGACY_MOD_VERSIONS[tag]
    return f"{tag[1:]}.0.0" if re.fullmatch(r"v\d+", tag) else tag


def install_section(tag: str) -> str:
    jar = f"{ARTIFACT}-{tag}.jar"
    mod = mod_version(tag)
    if tag in LEGACY_MOD_VERSIONS:
        version_line = (
            f"Версия мода внутри jar — `{mod}`, она не совпадает с именем релиза: аддоны объявляют диапазон\n"
            f"   `ForgeMultipart@[2.0.0,)`, и он должен продолжать выполняться."
        )
    else:
        version_line = (
            f"Версия мода внутри jar — `{mod}`: она выводится из имени релиза (`{tag}` → `{mod}`), потому что FML\n"
            f"   сравнивает с ней диапазоны зависимостей, а аддоны объявляют `ForgeMultipart@[2.0.0,)`."
        )
    return f"""### Установка

1. Скачайте `{jar}` (раздел Assets ниже).
2. Поместите его в папку `mods/` профиля Minecraft {MC_VERSION} (Forge {FORGE_VERSION} или новее, Java 8). Это
   библиотека микроблочных частей: API ForgeMultipart и микроблоки ForgeMicroblock, без неё не запустятся моды,
   которые её используют.
3. В `mods/` кладите только `{jar}`: `-dev` — деобфусцированный артефакт для компиляции аддонов,
   `-sources` — исходники. Для игры они не нужны.
4. {version_line}
"""


def check_commit_links(text: str) -> None:
    """Warn about a row that links a commit the repository does not have (a rewritten or unpushed SHA)."""
    # A shallow clone (fetch-depth: 1) lacks the older commits, so every link would look broken there.
    try:
        if git("rev-parse", "--is-shallow-repository") == "true":
            print("note: shallow clone, skipping the commit link check", file=sys.stderr)
            return
    except subprocess.CalledProcessError:
        return
    for sha in sorted(set(re.findall(r"/commit/([0-9a-f]{7,40})\)", text))):
        if subprocess.run(["git", "cat-file", "-e", sha + "^{commit}"], capture_output=True).returncode != 0:
            print(f"warning: a row links {sha}, which is not a commit in this clone", file=sys.stderr)


def main() -> int:
    if len(sys.argv) != 2:
        print(__doc__, file=sys.stderr)
        return 2
    tag = sys.argv[1]
    prev = previous_tag(tag)

    curated = curated_notes(tag)
    table = curated if curated else auto_table(tag, prev)
    body = [
        "### Внесённые изменения",
        "",
        table.rstrip("\n"),
        "",
        "---",
        "",
        install_section(tag).rstrip("\n"),
        "",
    ]
    page = "\n".join(body)
    check_commit_links(page)
    print(page)
    return 0


if __name__ == "__main__":
    sys.exit(main())
