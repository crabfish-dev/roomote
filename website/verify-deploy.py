#!/usr/bin/env python3
"""Verify public release pages and save reproducible, non-secret HTTP evidence."""
import argparse
import hashlib
import json
from concurrent.futures import ThreadPoolExecutor
from datetime import datetime, timezone
from html.parser import HTMLParser
from pathlib import Path
from urllib.error import HTTPError
from urllib.request import Request, urlopen

parser = argparse.ArgumentParser()
parser.add_argument("--version", required=True, help="Version ID returned by cf deploy")
args = parser.parse_args()
root = Path(__file__).resolve().parent
base = "https://roomote.crabfish.dev"
# Cloudflare prepends a managed crawler policy on this domain. Pin the reviewed
# block separately so changes to either its rules or the site's sitemap fail QA.
managed_robots_sha256 = "3073d1e371afb3271c7666148766fedc5145f7d8440f7114062db79b7bd58add"
expected_apks = {
    "/downloads/roomote-1.3.0.apk": {
        "filename": "Roomote-1.3.0.apk",
        "sha256": "a3d063210b158fe0e922a8625746ae3a229b870990d5d61652980e917a94ccad",
    },
    "/downloads/roomote-1.4.0.apk": {
        "filename": "Roomote-1.4.0.apk",
        "sha256": "93df0ea33806b558a884cc933185dcca944472b926232c3aa54bee2c2fc9f4de",
    },
    "/downloads/roomote-1.5.0.apk": {
        "filename": "Roomote-1.5.0.apk",
        "sha256": "e339fd191c04f3607e6d86bc0c711eced26845943184ade20363de2563e8045e",
    },
}
routes = {
    "/": ("index.html", 200),
    "/privacy/": ("privacy/index.html", 200),
    "/support/": ("support/index.html", 200),
    "/test/": ("test/index.html", 200),
    **{route: (route.lstrip("/"), 200) for route in expected_apks},
    "/sitemap.xml": ("sitemap.xml", 200),
    "/robots.txt": ("robots.txt", 200),
    "/assets/icon.svg": ("assets/icon.svg", 200),
    "/assets/social.png": ("assets/social.png", 200),
    "/assets/remote-screen.png": ("assets/remote-screen.png", 200),
    "/assets/touchpad-dark.png": ("assets/touchpad-dark.png", 200),
    "/styles.css": ("styles.css", 200),
    "/privacy-policy": ("privacy/index.html", 200),
    "/roomote-verification-missing-page": ("404.html", 404),
}


class Scripts(HTMLParser):
    def __init__(self):
        super().__init__()
        self.count = 0

    def handle_starttag(self, tag, attrs):
        if tag == "script":
            self.count += 1


def inspect(route):
    request = Request(base + route, headers={"User-Agent": "Roomote-release-verification/1.0"})
    try:
        response = urlopen(request, timeout=30)
    except HTTPError as error:
        response = error
    with response:
        body = response.read()
        headers = {key.lower(): value for key, value in response.headers.items()}
        local, expected_status = routes[route]
        source = (root / "dist" / local).read_bytes()
        managed_prefix = None
        if route == "/robots.txt" and body != source and source and body.endswith(source):
            managed_prefix = hashlib.sha256(body[:-len(source)]).hexdigest()
        scripts = Scripts()
        if "text/html" in headers.get("content-type", ""):
            scripts.feed(body.decode("utf-8"))
        return {
            "path": route,
            "status": response.status,
            "expected_status": expected_status,
            "final_url": response.url,
            "bytes": len(body),
            "sha256": hashlib.sha256(body).hexdigest(),
            "matches_deployed_source": body == source or managed_prefix == managed_robots_sha256,
            "matches_source_byte_for_byte": body == source,
            "managed_robots_prefix_sha256": managed_prefix,
            "headers": {
                key: headers[key]
                for key in (
                    "content-type", "content-security-policy", "x-content-type-options",
                    "referrer-policy", "permissions-policy", "x-frame-options",
                    "cache-control", "server", "cf-ray", "location", "content-disposition", "x-robots-tag",
                )
                if key in headers
            },
            "sets_cookie": "set-cookie" in headers,
            "script_elements": scripts.count,
            "analytics_script_found": b"cloudflareinsights" in body or b"googletagmanager" in body,
        }


with ThreadPoolExecutor(max_workers=5) as pool:
    results = list(pool.map(inspect, routes))

apk_results = [item for item in results if item["path"] in expected_apks]
checks = {
    "expected_http_statuses": all(item["status"] == item["expected_status"] for item in results),
    "response_matches_source": all(item["matches_deployed_source"] for item in results),
    "csp_present": all("content-security-policy" in item["headers"] for item in results),
    "no_transform_present": all("no-transform" in item["headers"].get("cache-control", "") for item in results),
    "no_injected_scripts": all(item["script_elements"] == 0 for item in results),
    "no_analytics_beacon": all(not item["analytics_script_found"] for item in results),
    "no_set_cookie": all(not item["sets_cookie"] for item in results),
    "privacy_alias_redirects": next(item for item in results if item["path"] == "/privacy-policy")["final_url"] == base + "/privacy/",
    "apk_content_type": all(item["headers"].get("content-type") == "application/vnd.android.package-archive" for item in apk_results),
    "apk_noindex": all("noindex" in item["headers"].get("x-robots-tag", "") for item in apk_results),
    "apk_download_filename": all(
        item["headers"].get("content-disposition") == f'attachment; filename="{expected_apks[item["path"]]["filename"]}"'
        for item in apk_results
    ),
    "apk_matches_verified_binary": all(item["sha256"] == expected_apks[item["path"]]["sha256"] for item in apk_results),
}
evidence = {
    "verified_at": datetime.now(timezone.utc).isoformat(),
    "deployment": {
        "worker": "roomote-site",
        "version_id": args.version,
        "domain": base,
        "command": "cf deploy --prebuilt",
    },
    "checks": checks,
    "https_requests": results,
    "source_assets": {
        str(path.relative_to(root / "dist")): hashlib.sha256(path.read_bytes()).hexdigest()
        for path in sorted((root / "dist").rglob("*")) if path.is_file()
    },
}
(root / "evidence").mkdir(exist_ok=True)
(root / "evidence" / "production-verification.json").write_text(json.dumps(evidence, indent=2) + "\n")
for item in results:
    print(json.dumps({key: item[key] for key in ("path", "status", "matches_deployed_source", "script_elements", "analytics_script_found")}))
print(json.dumps(checks, sort_keys=True))
if not all(checks.values()):
    raise SystemExit("One or more deployment checks failed; inspect evidence/production-verification.json")
