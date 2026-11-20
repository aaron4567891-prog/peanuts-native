"""Replay the English 1.0.6 opening from Archive highlighted through the first Elder Wyvern attack.

Uses the local Odin 2 checkpoint kit. Does not launch the game, manage saves or skip scenes.
"""
import argparse
from pathlib import Path
import subprocess
import sys
import time

# Inspected local reference, crop in thousandths, observed input, minimum settle seconds.
STEPS = (
    ('horizon-main-menu-now', '197,747,253,774', 'Up~0.13', 1),
    ('horizon-menu-up1-after', '184,705,281,734', 'Up~0.13', 1),
    ('horizon-start-new-after', '173,660,264,686', 'A~0.15', 2),
    ('horizon-new-game-accept-after', '186,711,263,739', 'A~0.15', 2),
    ('horizon-first-battle-menu', '340,167,660,235', 'A~0.15', 1),
    ('horizon-command-help-close-after', '180,704,330,775', 'A~0.15', 2),
    ('horizon-command-next-turn', '370,164,632,244', 'A~0.15', 1),
)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('kit', type=Path, help='local directory with step.py and odin2/ reference PNGs')
    parser.add_argument('out', type=Path, help='new directory for captures and input receipts')
    args = parser.parse_args()
    step, refs = args.kit / 'step.py', args.kit / 'odin2'
    for path in [step, *(refs / f'{name}.png' for name, *_ in STEPS)]:
        if not path.is_file():
            parser.error(f'missing checkpoint prerequisite: {path}')
    args.out.mkdir(parents=True, exist_ok=False)
    cmd = [sys.executable, str(step), 'odin2', '01007B102141A000']
    for name, box, press, settle in STEPS:
        # Wait through the opening without input, then for the battle animation to reach the SCLM tutorial.
        attempts, pause = (61, 10) if name == 'horizon-first-battle-menu' else (20, 1)
        for i in range(attempts):
            result = subprocess.run([*cmd, str(args.out / f'{name}-{i}'), '--expect', str(refs / f'{name}.png'),
                                     '--box', box, '--press', press], capture_output=True, text=True)
            if not result.returncode:
                break
            if 'Refusing unmatched checkpoint:' not in result.stderr or i == attempts - 1:
                raise SystemExit(f'{name}: {result.stderr.strip() or result.returncode}')
            time.sleep(pause)
        time.sleep(settle)
    subprocess.run([*cmd, str(args.out / 'next-party-turn')], check=True)


if __name__ == '__main__':
    main()
