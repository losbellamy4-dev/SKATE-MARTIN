// Trick catalog — mirrors engine/.../detection/TrickCatalog.kt.
// Sign conventions (rider axes): flips > 0 = kickflip direction, shoveDeg > 0 = backside,
// pitchDeg > 0 = nose-up rotation. `key` = keyboard shortcut in SIMULATION mode (web only).

const T = (id, name, base, required, difficulty, flips, shoveDeg, pitchDeg, gestureEs, descriptionEs, key) =>
  Object.freeze({ id, name, base, required, difficulty, flips, shoveDeg, pitchDeg, gestureEs, descriptionEs, key });

export const TRICKS = Object.freeze([
  T('OLLIE', 'Ollie', 100, false, 1, 0, 0, 0,
    'Golpe corto de muñeca levantando la punta (nose) unos 25–40° y vuelve a plano.',
    'El truco base: la tabla salta sin girar.', 'O'),
  T('NOLLIE', 'Nollie', 120, false, 1, 0, 0, 0,
    'Golpe corto bajando la punta (levanta la tail) 25–40° y vuelve.',
    'Ollie desde la punta de la tabla.', 'N'),
  T('SHUVIT', 'Shuvit', 150, true, 2, 0, 180, 0,
    'Gira el móvil en plano (como un volante) llevando la tail hacia ti 45–110° y vuelve.',
    'Pop shove-it backside: la tabla gira 180° en horizontal sin voltear.', 'S'),
  T('FS_SHUVIT', 'Frontside Shuvit', 175, true, 2, 0, -180, 0,
    'Gira en plano llevando la tail lejos de ti 45–110° y vuelve.',
    'Shove-it frontside: 180° en horizontal hacia el lado de las puntas.', 'F'),
  T('SHUVIT_360', '360 Shuvit', 300, false, 3, 0, 360, 0,
    'Como el Shuvit pero con un giro en plano amplio (más de 120°).',
    'La tabla da una vuelta completa en horizontal (backside).', '3'),
  T('FS_SHUVIT_360', 'FS 360 Shuvit', 325, false, 3, 0, -360, 0,
    'Como el Frontside Shuvit pero con un giro en plano amplio (más de 120°).',
    'Vuelta completa en horizontal hacia el lado frontside.', '4'),
  T('KICKFLIP', 'Kickflip', 300, true, 2, 1, 0, 0,
    'Gira la muñeca sobre el eje largo levantando el borde cercano (talones) 55–150° y vuelve.',
    'La tabla da una vuelta completa sobre su eje largo hacia el lado de las puntas.', 'K'),
  T('HEELFLIP', 'Heelflip', 300, true, 2, -1, 0, 0,
    'Gira la muñeca sobre el eje largo levantando el borde lejano (puntas) 55–150° y vuelve.',
    'Vuelta completa sobre el eje largo en sentido contrario al kickflip.', 'H'),
  T('DOUBLE_KICKFLIP', 'Double Kickflip', 550, false, 4, 2, 0, 0,
    'Kickflip con un giro de muñeca muy amplio (más de 170°).',
    'Dos vueltas sobre el eje largo.', 'D'),
  T('DOUBLE_HEELFLIP', 'Double Heelflip', 550, false, 4, -2, 0, 0,
    'Heelflip con un giro de muñeca muy amplio (más de 170°).',
    'Dos vueltas de heelflip.', 'G'),
  T('VARIAL_KICKFLIP', 'Varial Kickflip', 500, true, 3, 1, 180, 0,
    'Combina el giro de kickflip con un giro en plano llevando la tail hacia ti, a la vez.',
    'Kickflip + shove-it backside 180°.', 'V'),
  T('TRE_FLIP', '360 Flip', 750, false, 5, 1, 360, 0,
    'Kickflip + giro en plano backside amplio (más de 120°) a la vez.',
    'Kickflip + 360 shove-it backside (tre flip).', 'T'),
  T('HARDFLIP', 'Hardflip', 600, true, 4, 1, -180, 0,
    'Combina el giro de kickflip con un giro en plano llevando la tail lejos de ti.',
    'Kickflip + shove-it frontside: la tabla pasa vertical entre las piernas.', 'R'),
  T('VARIAL_HEELFLIP', 'Varial Heelflip', 550, false, 3, -1, -180, 0,
    'Heelflip + giro en plano frontside moderado, a la vez.',
    'Heelflip + shove-it frontside 180°.', 'B'),
  T('LASER_FLIP', 'Laser Flip', 800, true, 5, -1, -360, 0,
    'Heelflip + giro en plano frontside amplio (más de 120°) a la vez.',
    'Heelflip + 360 shove-it frontside.', 'L'),
  T('INWARD_HEELFLIP', 'Inward Heelflip', 550, false, 4, -1, 180, 0,
    'Heelflip + giro en plano backside, a la vez.',
    'Heelflip + shove-it backside.', 'U'),
  T('IMPOSSIBLE', 'Impossible', 700, true, 4, 0, 0, 360,
    'Golpe muy marcado levantando la punta: más de 110° sobre el eje corto, sin giro lateral.',
    'La tabla da una vuelta vertical completa alrededor del pie trasero.', 'I'),
]);

export const TRICK_BY_ID = Object.freeze(Object.fromEntries(TRICKS.map((t) => [t.id, t])));
export const TRICK_IDS = Object.freeze(TRICKS.map((t) => t.id));
export const REQUIRED_TRICKS = Object.freeze(TRICKS.filter((t) => t.required).map((t) => t.id));
export const trickById = (id) => TRICK_BY_ID[id] || null;
export const trickName = (id) => (TRICK_BY_ID[id] ? TRICK_BY_ID[id].name : id || '—');
