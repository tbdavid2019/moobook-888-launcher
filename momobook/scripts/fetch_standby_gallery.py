#!/usr/bin/env python3
"""Expand and sync the momoBOOK E-Ink standby gallery (Bing Daily & random photos).

Usage:
  python3 momobook/scripts/fetch_standby_gallery.py bing [--days 3]
  python3 momobook/scripts/fetch_standby_gallery.py random [--count 3]
  python3 momobook/scripts/fetch_standby_gallery.py push [--apply doraemon_sunset.png]
"""

from __future__ import annotations

import argparse
import json
import re
import subprocess
import sys
import tempfile
import time
import urllib.request
from pathlib import Path

from prepare_eink_standby import TARGET_SIZE, convert_to_standby

DEFAULT_GALLERY_DIR = Path(__file__).resolve().parent.parent / "standby_gallery"
USER_AGENT = "molauncher/1.0"


def _parse_size(spec: str) -> tuple[int, int]:
    try:
        w_str, h_str = spec.lower().split("x", 1)
        w, h = int(w_str), int(h_str)
    except ValueError as exc:
        raise ValueError(f"Invalid --size '{spec}', expected WxH (e.g. 1264x1680)") from exc
    if w <= 0 or h <= 0:
        raise ValueError(f"Invalid --size '{spec}', dimensions must be positive")
    return (w, h)


def _download(url: str, dst: Path, timeout: int = 15) -> str:
    req = urllib.request.Request(url, headers={"User-Agent": USER_AGENT})
    with urllib.request.urlopen(req, timeout=timeout) as resp:
        data = resp.read(16 * 1024 * 1024)
        dst.write_bytes(data)
        return resp.url


def fetch_bing(
    gallery_dir: Path,
    days: int = 1,
    mkt: str = "zh-TW",
    mode: str = "photo",
    size: tuple[int, int] = TARGET_SIZE,
) -> list[Path]:
    days = max(1, min(8, days))
    api_url = f"https://www.bing.com/HPImageArchive.aspx?format=js&idx=0&n={days}&mkt={mkt}"
    req = urllib.request.Request(api_url, headers={"User-Agent": USER_AGENT, "Accept": "application/json"})
    with urllib.request.urlopen(req, timeout=12) as resp:
        payload = json.loads(resp.read().decode("utf-8"))

    saved: list[Path] = []
    with tempfile.TemporaryDirectory() as tmp:
        tmp_dir = Path(tmp)
        for idx, item in enumerate(payload.get("images", [])[:days]):
            startdate = item.get("startdate", f"day{idx}")
            urlbase = item.get("urlbase", "")
            if not urlbase:
                continue
            slug = re.sub(r"[^a-zA-Z0-9_-]+", "_", urlbase.split("id=")[-1]).strip("_")[:48] or f"bing_{idx}"
            out_path = gallery_dir / f"bing_{startdate}_{slug}.png"
            if out_path.exists():
                print(f"[skip] already exists: {out_path.name}")
                saved.append(out_path)
                continue

            raw_path = tmp_dir / f"bing_{idx}.jpg"
            downloaded = False
            for suffix in ("_1080x1920.jpg", "_UHD.jpg"):
                try:
                    _download(f"https://www.bing.com{urlbase}{suffix}", raw_path)
                    downloaded = True
                    break
                except Exception:
                    continue
            if not downloaded:
                print(f"[warn] failed to download Bing image for {startdate}")
                continue
            convert_to_standby(raw_path, out_path, size=size, mode=mode)
            print(f"[saved] {out_path} ({item.get('copyright', '').strip()})")
            saved.append(out_path)
    return saved


def fetch_random(
    gallery_dir: Path,
    count: int = 1,
    mode: str = "photo",
    size: tuple[int, int] = TARGET_SIZE,
) -> list[Path]:
    count = max(1, min(10, count))
    saved: list[Path] = []
    with tempfile.TemporaryDirectory() as tmp:
        tmp_dir = Path(tmp)
        for idx in range(count):
            seed = int(time.time() * 1000) + idx
            raw_path = tmp_dir / f"random_{idx}.jpg"
            final_url = _download(f"https://picsum.photos/{size[0]}/{size[1]}?random={seed}", raw_path)
            match = re.search(r"/id/(\d+)/", final_url)
            tag = match.group(1) if match else str(seed)
            out_path = gallery_dir / f"random_{tag}.png"
            convert_to_standby(raw_path, out_path, size=size, mode=mode)
            print(f"[saved] {out_path}")
            saved.append(out_path)
    return saved


def _detect_adb_serial() -> str:
    out = subprocess.check_output(["adb", "devices", "-l"], text=True)
    devices = []
    for line in out.splitlines()[1:]:
        parts = line.split()
        if len(parts) >= 2 and parts[1] == "device":
            devices.append(parts[0])
    if len(devices) != 1:
        raise RuntimeError(f"Expected exactly 1 connected adb device, found: {devices}")
    return devices[0]


def push_gallery(gallery_dir: Path, apply_name: str | None = None, yes: bool = False) -> None:
    pngs = sorted(gallery_dir.glob("*.png"))
    if not pngs:
        raise RuntimeError(f"No PNG images found in {gallery_dir}")

    serial = _detect_adb_serial()
    for png in pngs:
        tmp_remote = f"/data/local/tmp/{png.name}"
        subprocess.run(["adb", "-s", serial, "push", str(png), tmp_remote], check=True)
        cmd = (
            f"mkdir -p /sdcard/Wallpaper && "
            f"cp {tmp_remote} /sdcard/Wallpaper/{png.name} && "
            f"chmod 660 /sdcard/Wallpaper/{png.name} && "
            f"rm -f {tmp_remote}"
        )
        subprocess.run(["adb", "-s", serial, "shell", f"/debug_ramdisk/su -c '{cmd}'"], check=True)
        print(f"[pushed] /sdcard/Wallpaper/{png.name}")

    if apply_name:
        target = gallery_dir / apply_name
        if not target.exists():
            raise RuntimeError(f"Requested --apply image does not exist: {target}")
        if not yes:
            if not sys.stdin.isatty():
                raise RuntimeError("Applying standby overwrites /data/mogu/1315464001.png; re-run with --yes after confirming with user.")
            ans = input(f"Overwrite /data/mogu/1315464001.png with {apply_name}? [y/N]: ").strip().lower()
            if ans not in ("y", "yes"):
                raise RuntimeError("Cancelled standby overwrite.")
        tmp_remote = "/data/local/tmp/standby_apply.png"
        subprocess.run(["adb", "-s", serial, "push", str(target), tmp_remote], check=True)
        apply_cmd = (
            f"mkdir -p /sdcard/Wallpaper && "
            f"if [ -f /data/mogu/1315464001.png ] && [ ! -f /sdcard/Wallpaper/standby_backup_orig.png ]; then "
            f"cp /data/mogu/1315464001.png /sdcard/Wallpaper/standby_backup_orig.png; fi && "
            f"OWNER=$(stat -c %u:%g /data/mogu/1315464001.png 2>/dev/null || echo 0:0) && "
            f"cp {tmp_remote} /data/mogu/1315464001.png && "
            f"chown $OWNER /data/mogu/1315464001.png && "
            f"chmod 644 /data/mogu/1315464001.png && "
            f"restorecon /data/mogu/1315464001.png && "
            f"rm -f {tmp_remote}"
        )
        subprocess.run(["adb", "-s", serial, "shell", f"/debug_ramdisk/su -c '{apply_cmd}'"], check=True)
        print(f"[applied] {apply_name} -> /data/mogu/1315464001.png")


def main() -> None:
    parser = argparse.ArgumentParser(description="momoBOOK E-Ink standby gallery tool")
    sub = parser.add_subparsers(dest="command", required=True)

    p_bing = sub.add_parser("bing", help="Fetch Bing daily wallpaper(s) as E-Ink PNG")
    p_bing.add_argument("--days", type=int, default=1, help="Number of recent Bing days (1-8)")
    p_bing.add_argument("--mkt", default="zh-TW", help="Bing market (default: zh-TW)")
    p_bing.add_argument("--mode", choices=("photo", "kaleido3"), default="photo", help="photo (mono 16-gray) or kaleido3 (color R3)")
    p_bing.add_argument("--size", default="1264x1680", help="Target WxH resolution (check `adb shell wm size` on A06)")
    p_bing.add_argument("--gallery-dir", type=Path, default=DEFAULT_GALLERY_DIR)

    p_rand = sub.add_parser("random", help="Fetch random photo(s) as E-Ink PNG")
    p_rand.add_argument("--count", type=int, default=1, help="Number of random images to fetch (1-10)")
    p_rand.add_argument("--mode", choices=("photo", "kaleido3"), default="photo", help="photo (mono 16-gray) or kaleido3 (color R3)")
    p_rand.add_argument("--size", default="1264x1680", help="Target WxH resolution (check `adb shell wm size` on A06)")
    p_rand.add_argument("--gallery-dir", type=Path, default=DEFAULT_GALLERY_DIR)

    p_push = sub.add_parser("push", help="Push standby_gallery/*.png to momoBOOK /sdcard/Wallpaper/")
    p_push.add_argument("--apply", default=None, help="Filename inside gallery-dir to set as active standby")
    p_push.add_argument("--yes", "-y", action="store_true", help="Confirm overwriting /data/mogu/1315464001.png without prompt")
    p_push.add_argument("--gallery-dir", type=Path, default=DEFAULT_GALLERY_DIR)

    args = parser.parse_args()
    if args.command == "bing":
        fetch_bing(args.gallery_dir, days=args.days, mkt=args.mkt, mode=args.mode, size=_parse_size(args.size))
    elif args.command == "random":
        fetch_random(args.gallery_dir, count=args.count, mode=args.mode, size=_parse_size(args.size))
    elif args.command == "push":
        push_gallery(args.gallery_dir, apply_name=args.apply, yes=args.yes)


if __name__ == "__main__":
    main()
