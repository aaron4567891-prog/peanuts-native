"""Replay the English Ys X: Nordics v0 opening through the first Adamas movement.

Start at the title prompt in the isolated Flip 2 test app with a fresh save.
This route does not launch the game, clear data, or import a save.
"""
import argparse
from pathlib import Path
import subprocess
import sys
import time

# Local reference PNG, crop in thousandths, input, minimum settle time in seconds.
STEPS = (
    ('ysx-pools-title-ready', '351,753,608,823', 'A~0.15', 2),
    ('ysx-pools-after-begin', '395,569,614,612', 'A~0.15', 2),
    ('ysx-pools-difficulty', '442,596,815,674', 'A~0.15', 2),
    ('ysx-pools-footing-next', '475,610,525,668', 'A~0.15', 2),
    ('ysx-next-checkpoint', '422,508,573,544', 'A~0.15', 1),
    ('ysx-ship-choice', '674,642,853,665', 'A~0.15', 1),
    ('ysx-arrival-check', '59,605,184,630', 'LUp~2.00', 3),
)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('kit', type=Path, help='local directory with step.py and flip2/ reference PNGs')
    parser.add_argument('out', type=Path, help='new directory for checkpoint captures and input receipts')
    args = parser.parse_args()
    step = args.kit / 'step.py'
    refs = args.kit / 'flip2'
    for path in [step, *(refs / f'{name}.png' for name, *_ in STEPS)]:
        if not path.is_file():
            parser.error(f'missing local checkpoint prerequisite: {path}')
    args.out.mkdir(parents=True, exist_ok=False)
    cmd = [sys.executable, str(step), 'flip2', '0100BAC01E57E000']
    for name, box, press, settle in STEPS:
        # Wait through both opening sequences without pressing to advance them.
        # These are polling limits, not timings for a blind input replay.
        attempts, pause = (41, 10) if name in ('ysx-ship-choice', 'ysx-arrival-check') else (8, 0.17)
        for i in range(attempts):
            result = subprocess.run([*cmd, str(args.out / f'{name}-{i}'), '--expect', str(refs / f'{name}.png'),
                                     '--box', box, '--press', press], capture_output=True, text=True)
            if result.returncode == 0:
                break
            if 'Refusing unmatched checkpoint:' not in result.stderr or i == attempts - 1:
                raise SystemExit(f'{name}: {result.stderr.strip() or result.returncode}')
            time.sleep(pause)
        time.sleep(settle)
    subprocess.run([*cmd, str(args.out / 'adamas-end')], check=True)


if __name__ == '__main__':
    main()
