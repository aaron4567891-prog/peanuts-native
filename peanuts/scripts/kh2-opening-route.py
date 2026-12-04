#!/usr/bin/env python3
"""PEANUTS: replay KH2's observed opening using the local guarded step.py and Odin reference images. No launch, save management, or cutscene skipping."""
import argparse
from pathlib import Path
import subprocess
import sys
import time

TITLE = '010090C022978003'
# Rectangles in thousandths of the display. Delay after dispatch includes any stick hold.
ROUTE = {
    'title': (
        ('kh2-opening-title-menu', '70,738,270,777', 'A~0.15', 2),
        ('kh2-selected-menu', '418,365,577,406', 'A~0.15', 1),
        ('kh2-standard-next', '325,614,675,660', 'A~0.15', 1),
        ('kh2-rumble-next', '365,687,408,733', 'A~0.15', 1),
    ),
    'field': (
        ('kh2-vi-town-transition', '329,128,587,222', 'A~0.15', 1),
        ('kh2-vi-help-next', '342,149,646,199', 'A~0.15', 1),
        ('kh2-vi-live-square', '268,125,725,228', 'A~0.15', 1),
        ('kh2-vi-field-start', '450,166,530,324', 'LUp~2.50', 3),
        ('kh2-vi-walk-end', '397,10,551,252', 'LUp~1.30', 2),
        ('kh2-vi-door-end', '250,126,743,270', 'A~0.15', 1),
    ),
}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('phase', choices=ROUTE)
    parser.add_argument('evidence', type=Path, help='trusted local directory containing step.py and odin2/*.png')
    parser.add_argument('output', type=Path, help='new capture directory')
    args = parser.parse_args()
    helper = args.evidence / 'step.py'
    steps = ROUTE[args.phase]
    for path in (helper, *(args.evidence / 'odin2' / (name + '.png') for name, *_ in steps)):
        if not path.is_file():
            parser.error(f'missing local input: {path}')
    args.output.mkdir(parents=True, exist_ok=False)
    cmd = [sys.executable, str(helper), 'odin2', TITLE]
    for name, box, press, delay in steps:
        ref = args.evidence / 'odin2' / (name + '.png')
        for attempt in range(8):
            prefix = args.output / f'{name}-{attempt}'
            run = subprocess.run([*cmd, str(prefix), '--expect', str(ref), '--box', box, '--press', press], capture_output=True, text=True)
            if run.returncode == 0:
                break
            # The highlight can pulse. Only retry the helper's explicit pre-input image mismatch.
            if 'Refusing unmatched checkpoint:' not in run.stderr or attempt == 7:
                raise SystemExit(run.stderr.strip() or f'Guard stopped at {name}: exit {run.returncode}')
            time.sleep(0.17)
        time.sleep(delay)
    subprocess.run([*cmd, str(args.output / 'end')], check=True)


if __name__ == '__main__':
    main()
