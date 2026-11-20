"""Replay the observed English v1.1.0 opening on Flip 2, starting at Press A on a fresh save.
Requires the local checkpoint kit (step.py and flip2/ PNGs). Does not launch, reset, or skip scenes.
"""
import argparse
from pathlib import Path
import subprocess
import sys
import time

# Reference, crop in thousandths, one observed input. Each reference is the screen BEFORE that input.
STEPS = (
    ('press-a', '425,817,575,883', 'A~0.15'),
    ('brightness-default', '375,652,645,734', 'A~0.15'),
    ('controls-continue', '181,590,382,651', 'A~0.15'),
    ('normal', '411,616,580,678', 'A~0.15'),
    ('walk-forward', '581,198,731,406', 'LUp~2.10'),
    ('fire-cannon', '631,281,781,490', 'ZR~1.20'),
)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('kit', type=Path)
    parser.add_argument('out', type=Path, help='new capture/receipt directory')
    args = parser.parse_args()
    step = args.kit / 'step.py'
    refs = args.kit / 'flip2'
    for path in [step, *(refs / f'metroid4-{name}.png' for name, _, _ in STEPS)]:
        if not path.is_file():
            parser.error(f'missing local checkpoint: {path}')
    args.out.mkdir(parents=True, exist_ok=False)
    cmd = [sys.executable, str(step), 'flip2', '010019A01E2F2000']
    for name, box, press in STEPS:
        # The unskipped introduction lasts minutes. Never press through it on a timer.
        attempts, pause = (61, 10) if name == 'walk-forward' else (21, 1)
        for i in range(attempts):
            res = subprocess.run([*cmd, str(args.out / f'{name}-{i}'), '--expect', str(refs / f'metroid4-{name}.png'),
                                  '--box', box, '--press', press], capture_output=True, text=True)
            if res.returncode == 0:
                break
            if 'Refusing unmatched checkpoint:' not in res.stderr or i == attempts - 1:
                raise SystemExit(f'{name}: {res.stderr.strip() or res.returncode}')
            time.sleep(pause)
        time.sleep(float(press.split('~')[1]) + 1)
    subprocess.run([*cmd, str(args.out / 'tanamaar-after-cannon')], check=True)


if __name__ == '__main__':
    main()
