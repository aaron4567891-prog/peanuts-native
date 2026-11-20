"""Replay the English v0 New Game → Montmart Bistro route with the local checkpoint toolkit.

Start with New Game highlighted. No launch, reset, save import, or save operation.
"""
import argparse
from pathlib import Path
import subprocess
import sys
import time

# Reference PNG, crop in thousandths, native input, minimum settle time (seconds).
# The first ten are the recap, skip-recap and office routes in replay_checkpoints.py.
STEPS = (
    ('daybreak-pools-start', '763,685,864,722', 'A~0.15', 2),
    ('daybreak-pools-normal', '362,650,638,677', 'A~0.15', 2),
    ('daybreak-pools-import-screen', '480,543,519,579', 'Down~0.15', 1),
    ('daybreak-wireless-no-confirm', '480,576,519,613', 'A~0.15', 8),
    ('daybreak-pools-recap', '478,471,521,504', 'Down~0.15', 1),
    ('daybreak-wireless-skip-confirm', '476,501,521,534', 'A~0.15', 1),
    ('daybreak-pools-prologue-progress', '282,830,677,875', 'A~0.15', 2),
    ('daybreak-pools-office-next', '279,827,705,867', 'Plus~0.15', 1),
    ('daybreak-office-event-options', '157,906,237,947', 'Y~0.15', 3),
    ('daybreak-after-event-skip', '303,477,674,527', 'A~0.15', 2),
    ('daybreak-riverside-unlocked', '370,165,643,224', 'A~0.15', 1),
    ('daybreak-first-field-state', '395,166,611,224', 'A~0.15', 2),
    ('daybreak-field-input-start', '742,379,911,419', 'LUp~1.50', 3),
)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('kit', type=Path, help='directory containing step.py and thor/ reference PNGs')
    parser.add_argument('out', type=Path, help='new directory for captures and input receipts')
    args = parser.parse_args()
    step = args.kit / 'step.py'
    refs = args.kit / 'thor'
    for path in [step, *(refs / f'{name}.png' for name, *_ in STEPS)]:
        if not path.is_file():
            parser.error(f'missing local checkpoint prerequisite: {path}')
    args.out.mkdir(parents=True, exist_ok=False)
    cmd = [sys.executable, str(step), 'thor', '0100F6701FED4000']
    for name, box, press, settle in STEPS:
        # The opening movie can take minutes. Wait with no input until office dialogue matches.
        movie = name == 'daybreak-pools-prologue-progress'
        attempts, pause = (41, 10) if movie else (8, 0.17)
        for i in range(attempts):
            res = subprocess.run([*cmd, str(args.out / f'{name}-{i}'), '--expect', str(refs / f'{name}.png'),
                                  '--box', box, '--press', press], capture_output=True, text=True)
            if not res.returncode:
                break
            if 'Refusing unmatched checkpoint:' not in res.stderr or i == attempts - 1:
                raise SystemExit(f'{name}: {res.stderr.strip() or res.returncode}')
            time.sleep(pause)
        time.sleep(settle)
    subprocess.run([*cmd, str(args.out / 'bistro-end')], check=True)


if __name__ == '__main__':
    main()
