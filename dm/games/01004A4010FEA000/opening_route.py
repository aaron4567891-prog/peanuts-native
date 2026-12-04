"""Replay the English Bayonetta 3 retail 1.0.0 opening through Verse 1 shooting and jumping on Thor.

Start at the title logo with a fresh isolated save. This route neither launches
nor resets the game, and it never presses a button to skip a movie.
"""
import argparse
from pathlib import Path
import subprocess
import sys
import time

# Reference PNG stem, crop in thousandths, input, seconds before the next capture.
STEPS = (
    ('bayo-after-title', '760,480,782,514', 'A~0.15', 2),              # title logo
    ('bayo-title-attract-end', '75,193,266,227', 'A~0.15', 2),        # Story
    ('bayo-story-end', '450,309,679,372', 'A~0.15', 2),               # Standard
    ('bayo-standard-end', '302,109,697,183', 'A~0.15', 2),            # default brightness
    ('bayo-default-brightness-end', '310,366,690,494', 'A~0.15', 2),  # autosave notice
    ('bayo-chapter-select', '35,119,700,661', 'A~0.15', 2),           # Prologue and board (no Start overlay)
    ('bayo-throw-at-prologue-end', '362,512,431,561', 'A~0.15', 2),   # Start
    ('bayo-verse-shoot', '106,509,122,533', 'Y~2.50', 3),             # Verse 1 tutorial: shoot
    ('bayo-verse-shoot', '106,509,122,533', 'B~0.60', 0.2),           # same tutorial HUD: jump
)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('kit', type=Path, help='local directory with step.py and thor/ reference PNGs')
    parser.add_argument('out', type=Path, help='new directory for captures and input receipts')
    args = parser.parse_args()
    step = args.kit / 'step.py'
    refs = args.kit / 'thor'
    for path in [step, *(refs / f'{name}.png' for name, *_ in STEPS)]:
        if not path.is_file():
            parser.error(f'missing local checkpoint prerequisite: {path}')
    args.out.mkdir(parents=True, exist_ok=False)
    cmd = [sys.executable, str(step), 'thor', '01004A4010FEA000']
    for index, (name, box, press, settle) in enumerate(STEPS, 1):
        # Both cinematics may take minutes; wait for Chapter Select or the Verse 1 HUD without pressing.
        attempts, pause = (61, 15) if name == 'bayo-chapter-select' or press.startswith('Y~') else (8, 0.17)
        for attempt in range(attempts):
            result = subprocess.run([*cmd, str(args.out / f'{index:02}-{name}-{attempt}'), '--expect', str(refs / f'{name}.png'),
                                     '--box', box, '--press', press], capture_output=True, text=True)
            if result.returncode == 0:
                break
            if 'Refusing unmatched checkpoint:' not in result.stderr or attempt == attempts - 1:
                raise SystemExit(f'{name}: {result.stderr.strip() or result.returncode}')
            time.sleep(pause)
        time.sleep(settle)
    subprocess.run([*cmd, str(args.out / 'verse-one-end')], check=True)


if __name__ == '__main__':
    main()
