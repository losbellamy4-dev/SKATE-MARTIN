// SKATE MARTIN — web entry point. Plain ES modules, no build step, no network access at runtime.

import { App } from './app.js';
import { splashScreen, homeScreen, modesScreen } from './ui/screens/menu.js';
import { calibrationScreen } from './ui/screens/calibration.js';
import { playScreen, resultsScreen } from './ui/screens/play.js';
import { trainingScreen } from './ui/screens/training.js';
import { skateScreen } from './ui/screens/skate.js';
import { statsScreen, tricksScreen, achievementsScreen, challengesScreen } from './ui/screens/info.js';
import { settingsScreen, customizeScreen } from './ui/screens/settings.js';
import { tutorialScreen } from './ui/screens/tutorial.js';

const app = new App(document.getElementById('app'));
const routes = {
  splash: splashScreen,
  inicio: homeScreen,
  modos: modesScreen,
  calibrar: calibrationScreen,
  jugar: playScreen,
  resultados: resultsScreen,
  entrenamiento: trainingScreen,
  skate: skateScreen,
  estadisticas: statsScreen,
  trucos: tricksScreen,
  logros: achievementsScreen,
  desafios: challengesScreen,
  ajustes: settingsScreen,
  personalizar: customizeScreen,
  tutorial: tutorialScreen,
};
for (const [name, factory] of Object.entries(routes)) app.register(name, factory);
app.route();

// Debug/automation handle (used by the Playwright smoke test; harmless in production).
window.__skate = app;
