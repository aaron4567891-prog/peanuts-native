"""Replay the English Bayonetta 3 retail 1.0.0 menus on Thor through Prologue Start.

Start at the title logo with a fresh isolated save. This route neither launches
nor resets the game, and it never presses a button to skip a movie.
"""
import argparse
from pathlib import Path
import subprocess
import sys
import time

# Reference PNG stem, crop in thousandths. Each matched menu takes one A press.
STEPS = (
    ('bayo-after-title', '760,480,782,514'),                 # title logo
    ('bayo-title-attract-end', '75,193,266,227'),           # Story
    ('bayo-story-end', '450,309,679,372'),                  # Standard
    ('bayo-standard-end', '302,109,697,183'),               # default brightness
    ('bayo-default-brightness-end', '310,366,690,494'),     # autosave notice
    ('bayo-chapter-select', '35,119,700,661'),              # Prologue and board (no Start overlay)
    ('bayo-throw-at-prologue-end', '362,512,431,561'),      # Start
)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('kit', type=Path, help='local directory with step.py and thor/ reference PNGs')
    parser.add_argument('out', type=Path, help='new directory for captures and input receipts')
    args = parser.parse_args()
    step = args.kit / 'step.py'
    refs = args.kit / 'thor'
    for path in [step, *(refs / f'{name}.png' for name, _ in STEPS)]:
        if not path.is_file():
            parser.error(f'missing local checkpoint prerequisite: {path}')
    args.out.mkdir(parents=True, exist_ok=False)
    cmd = [sys.executable, str(step), 'thor', '01004A4010FEA000']
    for name, box in STEPS:
        # Allow the opening to play without sending movie or pause-menu inputs.
        attempts, pause = (61, 15) if name == 'bayo-chapter-select' else (8, 0.17)
        for attempt in range(attempts):
            result = subprocess.run([*cmd, str(args.out / f'{name}-{attempt}'), '--expect', str(refs / f'{name}.png'),
                                     '--box', box, '--press', 'A~0.15'], capture_output=True, text=True)
            if result.returncode == 0:
                break
            if 'Refusing unmatched checkpoint:' not in result.stderr or attempt == attempts - 1:
                raise SystemExit(f'{name}: {result.stderr.strip() or result.returncode}')
            time.sleep(pause)
        time.sleep(2)
    subprocess.run([*cmd, str(args.out / 'prologue-start-end')], check=True)


if __name__ == '__main__':
    main()
