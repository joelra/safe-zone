"""Upload a release's jars to Modrinth, skipping any that are already there.

Usage: publish_modrinth.py <version> <jar directory> <changelog file> [--dry-run]

Needs a MODRINTH_TOKEN that can create versions, except for a dry run.
"""
import json
import os
import re
import sys
import urllib.error
import urllib.request
import uuid
from pathlib import Path

API = os.environ.get("MODRINTH_API", "https://api.modrinth.com/v2")
PROJECT = "fckBPvek"
FABRIC_API = "P7dR8mSH"
LOADERS = ("paper", "fabric")


def request(path, token, data=None, content_type=None):
    headers = {"User-Agent": "safe-zone-release-workflow"}
    if token:
        headers["Authorization"] = token
    if content_type:
        headers["Content-Type"] = content_type
    try:
        with urllib.request.urlopen(urllib.request.Request(API + path, data, headers), timeout=120) as response:
            return json.load(response)
    except urllib.error.HTTPError as error:
        sys.exit(f"Modrinth answered {error.code} for {path}: {error.read().decode(errors='replace')}")


def targets():
    """Each Minecraft version we build, oldest first, with the game versions its jars support."""
    folders = [folder for folder in Path("versions").iterdir() if (folder / "gradle.properties").is_file()]
    for folder in sorted(folders, key=lambda folder: [int(part) for part in folder.name.split(".")]):
        text = (folder / "gradle.properties").read_text(encoding="utf-8")
        properties = dict(re.findall(r"^([\w.]+)=(.*?)\s*$", text, re.M))
        for loader in LOADERS:
            yield folder.name, loader, properties[f"modrinth.{loader}.game_versions"].split(",")


def entry(version, minecraft, loader, game_versions, changelog):
    number = f"{version}+{minecraft}"
    data = {
        "project_id": PROJECT,
        "name": f"Safe Zone Claims {number}",
        "version_number": number,
        "version_type": "release",
        "loaders": [loader],
        "game_versions": game_versions,
        "changelog": changelog,
        "dependencies": [],
        "featured": False,
        "file_parts": ["jar"],
        "primary_file": "jar",
    }
    if loader == "fabric":
        data["dependencies"] = [{"project_id": FABRIC_API, "dependency_type": "required"}]
        data["environment"] = "server_only"
    return data


def multipart(data, jar):
    boundary = uuid.uuid4().hex
    body = b"".join([
        f'--{boundary}\r\nContent-Disposition: form-data; name="data"\r\n'
        "Content-Type: application/json\r\n\r\n".encode(),
        json.dumps(data).encode(),
        f'\r\n--{boundary}\r\nContent-Disposition: form-data; name="jar"; filename="{jar.name}"\r\n'
        "Content-Type: application/java-archive\r\n\r\n".encode(),
        jar.read_bytes(),
        f"\r\n--{boundary}--\r\n".encode(),
    ])
    return body, f"multipart/form-data; boundary={boundary}"


def main():
    dry_run = "--dry-run" in sys.argv
    version, jars, changelog_file = [argument for argument in sys.argv[1:] if argument != "--dry-run"]
    token = os.environ.get("MODRINTH_TOKEN", "")
    if not token and not dry_run:
        sys.exit("The MODRINTH_TOKEN secret is not set. Add it, then run this job again.")

    # Issue references such as "(#5, #6)" do not link on Modrinth.
    changelog = re.sub(r" ?\(#\d+(?:, ?#\d+)*\)", "", Path(changelog_file).read_text(encoding="utf-8")).strip()
    if not changelog:
        sys.exit("The changelog is empty.")

    # Check everything before the first upload.
    known = {tag["version"] for tag in request("/tag/game_version", token)}
    uploads = []
    for minecraft, loader, game_versions in targets():
        jar = Path(jars) / f"SafeZone-{loader.capitalize()}-{version}+{minecraft}.jar"
        if not jar.is_file():
            sys.exit(f"Missing {jar}")
        if unknown := set(game_versions) - known:
            sys.exit(f"Modrinth does not know these Minecraft versions: {', '.join(sorted(unknown))}")
        uploads.append((entry(version, minecraft, loader, game_versions, changelog), jar))

    existing = {(item["version_number"], loader)
                for item in request(f"/project/{PROJECT}/version", token) for loader in item["loaders"]}
    for data, jar in uploads:
        if (data["version_number"], data["loaders"][0]) in existing:
            print(f"Already on Modrinth: {jar.name}")
        elif dry_run:
            print(f"Would upload {jar.name} for {', '.join(data['game_versions'])}")
        else:
            request("/version", token, *multipart(data, jar))
            print(f"Uploaded {jar.name}", flush=True)


if __name__ == "__main__":
    main()
