"""python -m wakeword train --phrase ねえミューズ --reading "ねえ ミューズ" --owner voice/owner --talk voice/talk --out nee-muse.mrwake"""
from __future__ import annotations

import argparse
import json
from pathlib import Path

from . import kana, materials


def main() -> None:
    parser = argparse.ArgumentParser(prog="wakeword", description="Trains a wake word for MuseRooms that listens to its owner only.")
    parser.add_argument("--materials", type=Path, default=Path("work/materials"), help="where the public files are kept")
    commands = parser.add_subparsers(dest="command", required=True)
    commands.add_parser("materials", help="list the public files it needs, without fetching them")
    train = commands.add_parser("train", help="train one wake word; run it again to go on after a stop")
    train.add_argument("--phrase", required=True, help="as it is shown")
    train.add_argument("--reading", required=True, help="in kana, with spaces between words")
    train.add_argument("--out", type=Path, required=True)
    train.add_argument("--work", type=Path, default=Path("work"))
    train.add_argument("--owner", type=Path, required=True, help="a folder of WAV recordings of the owner saying the word; 10 are good")
    train.add_argument("--sentences", type=Path, help="a folder of WAV recordings of the owner going on after the word in one breath")
    train.add_argument("--talk", type=Path, help="a folder of WAV recordings of the owner saying other things")
    train.add_argument("--voices", type=int, default=2000, help="how often made-up people say the word, to be told from the owner")
    train.add_argument("--reject", action="append", default=[], metavar="KANA", help="a phrase it must not take; repeat for more")
    args = parser.parse_args()

    if args.command == "materials":
        for m in materials.ALL:
            print(f"{m.size / 1e6:7.1f} MB  {m.name:18} {m.licence:42} {m.url}")
        print(f"{sum(m.size for m in materials.ALL) / 1e6:7.1f} MB in all, {sum(m.size for m in materials.missing(args.materials)) / 1e6:.1f} MB still to fetch")
        return
    try:
        beats = sum(len(w) for w in kana.words(args.reading))
        for other in args.reject:
            kana.words(other)
    except ValueError as e:
        raise SystemExit(str(e))
    if not 4 <= beats <= 12:
        raise SystemExit(f"The phrase has {beats} beats. Use 4 to 12: a shorter one wakes by mistake, a longer one is missed.")
    if args.voices < 200:
        raise SystemExit("--voices must be 200 or more.")
    from .course import Course
    try:
        course = Course(args.phrase, args.reading, args.owner, args.sentences, args.talk, args.materials, args.work, args.out, args.voices, args.reject)
    except ValueError as e:
        raise SystemExit(str(e))
    print(json.dumps(course.run(), ensure_ascii=False, indent=2))
    print(f"Saved {args.out} ({args.out.stat().st_size / 1e3:.0f} KB)")


if __name__ == "__main__":
    main()
