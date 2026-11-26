"""Add a Modrinth mod, plus its required libraries, to this project's dev runtime.

The addon itself must not ship other mods, so a dev-only mod is added as a
``runtimeOnly`` line under the marked block in ``build.gradle``. That keeps it
off the compile classpath (no source can start depending on it) and out of the
published jars while the dev client/server still loads it.

The mod is looked up on Modrinth for Forge 1.20.1, its required dependencies are
resolved recursively, and the resulting ``maven.modrinth:<slug>:<version>``
lines are written into the block. Running the script again with the same mod is
a no-op; other lines in the block are left alone.

After changing the block, do one online Gradle run so the jars land in the
cache, then go back to the usual offline scripts::

    set NARUTO_ONLINE=1
    run-dev-client.bat

Usage::

    .\\.venv\\Scripts\\python.exe tools/add_dev_mod.py target-dummy
    .\\.venv\\Scripts\\python.exe tools/add_dev_mod.py https://modrinth.com/mod/mmmmmmmmmmmm
    .\\.venv\\Scripts\\python.exe tools/add_dev_mod.py moonlight --version 1.20-2.16.39-forge
    .\\.venv\\Scripts\\python.exe tools/add_dev_mod.py jei --dry-run
"""

from __future__ import annotations

import argparse
import json
import re
import sys
import urllib.error
import urllib.parse
import urllib.request
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
BUILD_GRADLE = ROOT / "build.gradle"

BEGIN_MARKER = "    // --- dev mods: managed by tools/add_dev_mod.py ---"
END_MARKER = "    // --- end dev mods ---"

API = "https://api.modrinth.com/v2"
DEFAULT_GAME = "1.20.1"
DEFAULT_LOADER = "forge"
HTTP_TIMEOUT = 25


def fetch_json(url: str):
    request = urllib.request.Request(
        url, headers={"User-Agent": "narutoaddon-dev-mod-helper"}
    )
    with urllib.request.urlopen(request, timeout=HTTP_TIMEOUT) as response:
        return json.load(response)


def slug_from_input(raw: str) -> str:
    """Accept a slug, a project id, or any modrinth.com/mod/<slug> URL."""
    raw = raw.strip()
    match = re.search(r"modrinth\.com/(?:mod|project)/([^/?#]+)", raw)
    if match:
        return match.group(1)
    return raw


def project_slug(project_id: str) -> str:
    return fetch_json(f"{API}/project/{project_id}")["slug"]


def choose_version(slug: str, game: str, loader: str, pinned: str | None):
    if pinned:
        versions = fetch_json(f"{API}/project/{slug}/version")
        for version in versions:
            if pinned in (version.get("version_number"), version.get("id")):
                return version
        raise SystemExit(
            f"{slug}: no version {pinned!r} found (expected a version_number or version id)"
        )

    query = urllib.parse.urlencode(
        {
            "loaders": json.dumps([loader]),
            "game_versions": json.dumps([game]),
        }
    )
    versions = fetch_json(f"{API}/project/{slug}/version?{query}")
    if not versions:
        raise SystemExit(f"{slug}: no {loader} build for Minecraft {game} on Modrinth")
    # The endpoint is newest-first; prefer a stable release when one exists.
    for version in versions:
        if version.get("version_type") == "release":
            return version
    return versions[0]


def resolve(
    slug: str,
    game: str,
    loader: str,
    pinned: str | None,
    seen: set[str],
    lines: list[tuple[str, str]],
) -> None:
    if slug in seen:
        return
    seen.add(slug)

    version = choose_version(slug, game, loader, pinned)
    lines.append((slug, version["version_number"]))

    for dependency in version.get("dependencies", []):
        if dependency.get("dependency_type") != "required":
            continue
        project_id = dependency.get("project_id")
        if not project_id:
            continue
        try:
            dependency_slug = project_slug(project_id)
        except Exception as error:  # noqa: BLE001 - reported as a normal failure below
            print(
                f"warning: could not resolve required dependency {project_id}: {error}",
                file=sys.stderr,
            )
            continue
        resolve(dependency_slug, game, loader, None, seen, lines)


def gradle_line(slug: str, version: str) -> str:
    return f'    runtimeOnly fg.deobf("maven.modrinth:{slug}:{version}")'


def update_build_gradle(lines: list[tuple[str, str]], dry_run: bool) -> list[str]:
    text = BUILD_GRADLE.read_text(encoding="utf-8")
    if BEGIN_MARKER not in text or END_MARKER not in text:
        raise SystemExit(
            "build.gradle has no dev-mods marker block.\n"
            f"Expected these two lines inside dependencies {{ }}:\n{BEGIN_MARKER}\n{END_MARKER}"
        )

    begin = text.index(BEGIN_MARKER) + len(BEGIN_MARKER)
    end = text.index(END_MARKER, begin)
    existing = text[begin:end]

    kept = [line for line in existing.splitlines() if line.strip()]
    added: list[str] = []
    for slug, version in lines:
        marker = f"maven.modrinth:{slug}:"
        if any(marker in line for line in kept):
            print(f"already present: {slug}")
            continue
        kept.append(gradle_line(slug, version))
        added.append(slug)

    if not added:
        print("nothing to add")
        return []

    body = "\n" + "\n".join(kept) + "\n"
    updated = text[:begin] + body + text[end:]
    if dry_run:
        print("would write:")
        for slug, version in lines:
            print(gradle_line(slug, version))
        return added

    BUILD_GRADLE.write_text(updated, encoding="utf-8")
    print(f"updated {BUILD_GRADLE}: added {', '.join(added)}")
    return added


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("mod", help="Modrinth slug, project id or modrinth.com URL")
    parser.add_argument(
        "--version", default=None, help="pin a Modrinth version_number or version id"
    )
    parser.add_argument("--game", default=DEFAULT_GAME)
    parser.add_argument("--loader", default=DEFAULT_LOADER)
    parser.add_argument("--dry-run", action="store_true")
    args = parser.parse_args()

    slug = slug_from_input(args.mod)
    lines: list[tuple[str, str]] = []
    try:
        resolve(slug, args.game, args.loader, args.version, set(), lines)
    except urllib.error.URLError as error:
        raise SystemExit(f"Modrinth request failed: {error}") from error

    print(f"{args.game} / {args.loader}: " + ", ".join(f"{s}:{v}" for s, v in lines))
    update_build_gradle(lines, args.dry_run)
    print()
    print("Next: one online run to download the jars, then the usual offline scripts:")
    print("    run-dev-client-online.bat")


if __name__ == "__main__":
    main()
