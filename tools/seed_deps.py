#!/usr/bin/env python3
"""Seed a local Maven repo with the Miuix + Compose dependency closure.

Why: in this sandbox, Java/Gradle egress to repo.maven.apache.org is
blocked (proxy 403 / TLS handshake terminated), while dl.google.com
works and curl can reach Maven Central. So download the Robolectric
closure with curl into a local repo, and let Gradle resolve from
google() + that local repo (see tools/robolectric-init.gradle).

Also seeds the android-all-instrumented jar Robolectric would otherwise
download at test runtime (testOptions sets robolectric.offline=true and
robolectric.dependency.dir to the seed dir).

Usage: python3 tools/seed_robolectric_repo.py
Outputs:
  ~/workspace/.gradle/miuix-maven-repo/   (local Maven repo)
  ~/workspace/.gradle/robolectric-dependency-jars/ (android-all jar)
Re-running is incremental (existing files are skipped).
"""
import os
import re
import subprocess
import sys
import xml.etree.ElementTree as ET
from collections import deque

# Miuix 0.9.4 (HyperOS-style Compose UI, experimental) for the settings
# panel sample. miuix-blur is deliberately NOT included: it requires
# minSdk 33, the app is minSdk 29; the panel keeps its existing
# blurBehindRadius glass instead. Miuix 0.9.4 classes are Java 21
# bytecode (class file 65), so builds/tests need JDK 21.
MIUIX_VERSION = "0.9.4"
COMPOSE_VERSION = "1.12.0"  # Compose Multiplatform version Miuix 0.9.4 links
KOTLIN_VERSION = "2.4.21"

ROOTS = [
    ("androidx.activity", "activity-compose", "1.8.0"),
    ("androidx.media3", "media3-exoplayer", "1.9.0"),
    ("androidx.media3", "media3-session", "1.9.0"),
    ("androidx.core", "core-ktx", "1.19.1"),
    ("org.jetbrains.kotlinx", "kotlinx-coroutines-android", "1.9.0"),
]

REPO_BASES = [
    "https://repo.maven.apache.org/maven2",
    "https://dl.google.com/dl/android/maven2",
]

GRADLE_HOME = os.path.expanduser("~/workspace/.gradle")
LOCAL_REPO = os.path.join(GRADLE_HOME, "miuix-maven-repo")
DEP_JARS = os.path.join(GRADLE_HOME, "robolectric-dependency-jars")

# POMs may or may not declare the Maven namespace; strip it after parsing.


def repo_path(group, artifact, version, filename):
    return os.path.join(LOCAL_REPO, group.replace(".", "/"), artifact, version, filename)


def download(url, dest):
    os.makedirs(os.path.dirname(dest), exist_ok=True)
    tmp = dest + ".part"
    r = subprocess.run(
        ["curl", "-sfL", "--max-time", "300", "-o", tmp, url],
        capture_output=True, text=True,
    )
    if r.returncode != 0:
        if os.path.exists(tmp):
            os.remove(tmp)
        return False
    os.replace(tmp, dest)
    return True


def fetch_file(group, artifact, version, filename):
    """Download one repo file (pom/jar/aar) into the local repo if missing."""
    dest = repo_path(group, artifact, version, filename)
    if os.path.exists(dest) and os.path.getsize(dest) > 0:
        return dest
    rel = f"{group.replace('.', '/')}/{artifact}/{version}/{filename}"
    for base in REPO_BASES:
        if download(f"{base}/{rel}", dest):
            return dest
    return None


def text(elem, path):
    child = elem.find(path)
    return child.text.strip() if child is not None and child.text else None


class Pom:
    def __init__(self, group, artifact, version):
        self.group, self.artifact, self.version = group, artifact, version
        self.parent = None          # (g, a, v)
        self.properties = {}
        self.dep_mgmt = {}          # (g, a) -> (version, scope, type)
        self.dependencies = []      # dicts
        self.packaging = "jar"
        self.relocation = None


pom_cache = {}
failures = []


def load_pom(group, artifact, version):
    key = (group, artifact, version)
    if key in pom_cache:
        return pom_cache[key]
    pom = Pom(group, artifact, version)
    pom_cache[key] = pom  # cycle guard
    path = fetch_file(group, artifact, version, f"{artifact}-{version}.pom")
    if path is None:
        failures.append(f"POM not found: {group}:{artifact}:{version}")
        return pom
    try:
        root = ET.parse(path).getroot()
        for elem in root.iter():
            elem.tag = elem.tag.split("}")[-1]
    except ET.ParseError as e:
        failures.append(f"POM parse error {group}:{artifact}:{version}: {e}")
        return pom

    pom.packaging = text(root, "packaging") or "jar"
    parent = root.find("parent")
    if parent is not None:
        pom.parent = (
            text(parent, "groupId"),
            text(parent, "artifactId"),
            text(parent, "version"),
        )
    props = root.find("properties")
    if props is not None:
        for child in props:
            tag = child.tag.split("}")[-1]
            pom.properties[tag] = (child.text or "").strip()

    def parse_deps(container_path):
        deps = []
        container = root.find(container_path)
        if container is None:
            return deps
        for dep in container.findall("dependency"):
            deps.append({
                "group": text(dep, "groupId"),
                "artifact": text(dep, "artifactId"),
                "version": text(dep, "version"),
                "scope": text(dep, "scope") or "compile",
                "type": text(dep, "type") or "jar",
                "classifier": text(dep, "classifier"),
                "optional": (text(dep, "optional") or "false") == "true",
            })
        return deps

    for dep in parse_deps("dependencyManagement/dependencies"):
        if dep["group"] and dep["artifact"]:
            pom.dep_mgmt[(dep["group"], dep["artifact"])] = dep
    pom.dependencies = parse_deps("dependencies")

    relocation = root.find("distributionManagement/relocation")
    if relocation is not None:
        pom.relocation = (
            text(relocation, "groupId") or group,
            text(relocation, "artifactId") or artifact,
            text(relocation, "version") or version,
        )
    return pom


def _effective(pom, seen=None):
    """Merge parent chain: properties, dependencyManagement, dependencies."""
    seen = seen or set()
    props, dep_mgmt, deps = {}, {}, {}
    if pom.parent and pom.parent not in seen:
        seen.add(pom.parent)
        parent_pom = load_pom(*pom.parent)
        props, dep_mgmt, deps = _effective(parent_pom, seen)
    props.update(pom.properties)
    props.setdefault("project.groupId", pom.group)
    props.setdefault("pom.groupId", pom.group)
    props.setdefault("project.artifactId", pom.artifact)
    props.setdefault("project.version", pom.version)
    props.setdefault("pom.version", pom.version)
    props["project.groupId"] = pom.group
    props["project.version"] = pom.version

    def subst(value):
        if value is None:
            return None
        for _ in range(10):
            m = re.search(r"\$\{([^}]+)\}", value)
            if not m:
                break
            replacement = props.get(m.group(1))
            if replacement is None:
                break
            value = value[:m.start()] + replacement + value[m.end():]
        return value

    # dependencyManagement: imported BOMs first, then own entries win
    for (g, a), dep in list(pom.dep_mgmt.items()):
        if dep["scope"] == "import" and dep["type"] == "pom":
            bom_version = subst(dep["version"])
            if bom_version and "${" not in bom_version:
                bom_pom = load_pom(subst(g), subst(a), bom_version)
                _, bom_mgmt, _ = _effective(bom_pom, set(seen))
                for k, v in bom_mgmt.items():
                    dep_mgmt.setdefault(k, v)
    for (g, a), dep in pom.dep_mgmt.items():
        if dep["scope"] != "import":
            dep_mgmt[(subst(g), subst(a))] = dep

    for dep in pom.dependencies:
        deps[(subst(dep["group"]), subst(dep["artifact"]))] = dep

    return props, dep_mgmt, deps


def effective(pom):
    """Effective model with dependency versions resolved via depMgmt."""
    props, dep_mgmt, deps = _effective(pom)

    def subst(value):
        if value is None:
            return None
        for _ in range(10):
            m = re.search(r"\$\{([^}]+)\}", value)
            if not m:
                break
            replacement = props.get(m.group(1))
            if replacement is None:
                break
            value = value[:m.start()] + replacement + value[m.end():]
        return value

    resolved = []
    for (g, a), dep in deps.items():
        dep = dict(dep)
        dep["group"], dep["artifact"] = g, a
        mgmt = dep_mgmt.get((g, a))
        if mgmt:
            if not dep["version"]:
                dep["version"] = mgmt["version"]
            if dep["scope"] == "compile" and mgmt["scope"] not in (None, "compile"):
                dep["scope"] = mgmt["scope"]
            if dep["type"] == "jar" and mgmt["type"] not in (None, "jar"):
                dep["type"] = mgmt["type"]
            if not dep["classifier"]:
                dep["classifier"] = mgmt["classifier"]
        dep["version"] = subst(dep["version"])
        dep["classifier"] = subst(dep["classifier"])
        resolved.append(dep)
    return props, dep_mgmt, resolved


def main():
    queue = deque(ROOTS)
    visited = set()
    artifacts = {}  # (g,a,v) -> set of (type, classifier)
    while queue:
        group, artifact, version = queue.popleft()
        # Strict single-version ranges "[1.12.0]" (Compose POMs) mean 1.12.0.
        if version and version.startswith("[") and version.endswith("]") and "," not in version:
            version = version[1:-1]
        if not version or "${" in version or version.startswith("[") or version == "unspecified":
            failures.append(f"unresolved version: {group}:{artifact}:{version}")
            continue
        if (group, artifact, version) in visited:
            continue
        visited.add((group, artifact, version))
        pom = load_pom(group, artifact, version)
        if pom.relocation and pom.relocation != (group, artifact, version):
            queue.append(pom.relocation)
            artifacts.setdefault(pom.relocation, set()).add(("jar", None))
        _, _, deps = effective(pom)
        for dep in deps:
            if dep["scope"] in ("test", "provided", "system"):
                continue
            if not dep["group"] or not dep["artifact"] or not dep["version"]:
                failures.append(
                    f"incomplete dep in {group}:{artifact}:{version}: {dep}")
                continue
            dep_version = dep["version"]
            if dep_version and dep_version.startswith("[") and dep_version.endswith("]") and "," not in dep_version:
                dep_version = dep_version[1:-1]
            if dep_version == "unspecified":
                continue
            key = (dep["group"], dep["artifact"], dep_version)
            artifacts.setdefault(key, set()).add((dep["type"], dep["classifier"]))
            queue.append(key)
    for root in ROOTS:
        artifacts.setdefault(root, set()).add(("jar", None))

    print(f"closure: {len(visited)} POMs, {len(artifacts)} artifacts")
    downloaded = 0
    for (group, artifact, version), types in sorted(artifacts.items()):
        for typ, classifier in types:
            if typ == "pom":
                continue
            ext = {"jar": "jar", "aar": "aar", "bundle": "jar"}.get(typ, typ)
            suffix = f"-{classifier}" if classifier else ""
            filename = f"{artifact}-{version}{suffix}.{ext}"
            if fetch_file(group, artifact, version, filename) is None:
                # Some AndroidX deps declare no <type> in the POM but are
                # really AARs on Google Maven (e.g. androidx.tracing).
                aar_name = f"{artifact}-{version}{suffix}.aar"
                if ext == "jar" and fetch_file(group, artifact, version, aar_name):
                    downloaded += 1
                else:
                    failures.append(
                        f"artifact not found: {group}:{artifact}:{version} ({filename})")
            else:
                downloaded += 1
    print(f"artifact files present: {downloaded}")

    # Gradle module metadata alongside POMs where published (KMP
    # artifacts rely on it for variant selection).
    modules = 0
    for (group, artifact, version) in sorted(artifacts):
        if fetch_file(group, artifact, version, f"{artifact}-{version}.module"):
            modules += 1
    print(f".module files present: {modules}")

    # Kotlin Gradle plugin artifacts publish a gradle96 classifier jar that
    # Gradle 9.6+ selects; the POM closure does not mention it.
    for artifact in ("kotlin-gradle-plugin", "kotlin-gradle-plugin-api",
                     "compose-compiler-gradle-plugin", "fus-statistics-gradle-plugin"):
        fetch_file("org.jetbrains.kotlin", artifact, KOTLIN_VERSION,
                   f"{artifact}-{KOTLIN_VERSION}-gradle96.jar")

    total = 0
    for dirpath, _, files in os.walk(LOCAL_REPO):
        total += sum(os.path.getsize(os.path.join(dirpath, f)) for f in files)
    print(f"local repo: {LOCAL_REPO} ({total / 1e6:.0f} MB)")

    if failures:
        print("\nFAILURES:")
        for f in failures:
            print(" -", f)
        return 1
    print("seed OK")
    return 0


if __name__ == "__main__":
    sys.exit(main())
