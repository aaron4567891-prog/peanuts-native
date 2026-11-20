"""Replay the English Bayonetta 3 retail 1.0.0 menus on Thor, ending at the opening movie.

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
        for attempt in range(8):
            result = subprocess.run([*cmd, str(args.out / f'{name}-{attempt}'), '--expect', str(refs / f'{name}.png'),
                                     '--box', box, '--press', 'A~0.15'], capture_output=True, text=True)
            if result.returncode == 0:
                break
            if 'Refusing unmatched checkpoint:' not in result.stderr or attempt == 7:
                raise SystemExit(f'{name}: {result.stderr.strip() or result.returncode}')
            time.sleep(0.17)
        time.sleep(2)
    subprocess.run([*cmd, str(args.out / 'opening-end')], check=True)


if __name__ == '__main__':
    main()
