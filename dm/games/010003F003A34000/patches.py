# PEANUTS: exact-build Pikachu overworld 60 FPS timing observations.
# Original instructions are preserved by the offline rewriter.
# Menus, battle and capture retain native 30 FPS; see README.md.
OBS = {
    'c208db6a4ef4361f28b8402be0f7cd9a': [
        (0x7daf48, 35 | (7 << 8), 'b945fd14', 'PEANUTS: opt-in sync-camera duration and phase correction'),
        (0x665200, 35 | (8 << 8), 'fc1d0fea', 'PEANUTS: preserve UI animation cadence'),
        (0x2d28e4, 35 | (12 << 8), 'b9007a68', 'PEANUTS: preserve field actor counter cadence'),
        (0x7da188, 35 | (13 << 8), '4e21d400', 'PEANUTS: opt-in scene test, projectile gravity and timestep'),
        (0x7da198, 35 | (14 << 8), '3d806280', 'PEANUTS: opt-in scene test, flight elapsed-time divisor'),
        (0x5ed090, 35 | (15 << 8), '1e210808', 'PEANUTS: opt-in scene test, model elapsed seconds'),
        (0x81fb20, 35 | (17 << 8), 'bd466e61', 'PEANUTS: opt-in scene test, shrinking capture ring phase'),
        (0x2d2cbc, 35 | (18 << 8), '7100791f', 'PEANUTS: prevent a held frame from repeating its random event'),
        (0x2d2d00, 35 | (19 << 8), 'b9414a69', 'PEANUTS: restore the original counter before its timeout comparison'),
        (0x7d8f04, 35 | (20 << 8), '6b0a013f', 'PEANUTS: opt-in capture hit-pause duration before inclusive comparison'),
        (0x7dc9a0, 35 | (21 << 8), '8b285289', 'PEANUTS: identify the active capture event manager'),
        (0x210554, 35 | (22 << 8), '11000508', 'PEANUTS: preserve capture event script cadence after flight'),
        (0x807ef4, 35 | (23 << 8), '1e202020', 'PEANUTS: scale the loaded dodge arc frame duration at 60 Hz'),
        (0x7da1a0, 35 | (24 << 8), '6e21dc00', 'PEANUTS: preserve the original vertical flight path at double cadence'),
        (0x91d5ec, 35 | (25 << 8), '4e040d01', 'PEANUTS: scale the pre-impact ball integration timestep'),
        (0x91d60c, 35 | (26 << 8), '6e21dc00', 'PEANUTS: keep the pre-impact ball trajectory at original sample positions'),
        (0x91efe4, 35 | (25 << 8), '4e040d03', 'PEANUTS: scale the ground ball displacement timestep'),
        (0x91ef38, 35 | (27 << 8), '1e201880', 'PEANUTS: preserve the ground ball interpolation duration'),
        (0x2f8a50, 35 | (1 << 8), 'd10183ff', 'Overworld update heartbeat'),
        (0x28ba00, 35 | (2 << 8), 'd10103ff', 'Battle entry: retain native cadence'),
        (0x28ee10, 35 | (2 << 8), 'd10143ff', 'Capture entry: retain native cadence'),
        (0x39610, 35 | (3 << 8), 'f862d922', 'Duration table load: select G0 for world step, retaining timer slot'),
        (0x21b5c0, 35 | (4 << 8), 'd10483ff', 'Movement entry: save and halve per-update offsets'),
        (0x21c238, 35 | (5 << 8), '910483ff', 'Sole movement epilogue: restore offsets'),
        (0x21bbd8, 35 | (6 << 8), 'aa1503e0', 'Turning argument: preserve per-second interpolation'),
    ],
}

BINDING = [
    {'what': 'Scene-aware overworld 60 FPS, normal movement and turning speed',
     'now': 'build', 'goal': 'game', 'purpose': 'frame rate',
     'why': 'Game Freak fixed frame-duration and per-update movement semantics require matching code sites',
     'checked': 'Update 1.0.2 observation sites mapped and instruction words checked; Android validation pending'},
]
