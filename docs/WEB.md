# SKATE MARTIN · versión web — arquitectura y estado

La versión web es una SPA en HTML5 + módulos ES, sin paso de compilación, ejecutable desde
cualquier servidor estático (`python3 -m http.server -d web 8080`). Única dependencia: Three.js
r170 (MIT) incluido en `web/vendor/three/`. Sin red en tiempo de ejecución: gráficos procedurales
(Three.js + canvas), sonidos sintetizados (WebAudio), fuentes del sistema. Guía de uso:
[`web/README.md`](../web/README.md).

## Capas

```
DeviceMotionEvent ─┐                         ┌─> BoardAnimator ─> Board3D (Three.js / fallback 2D)
                   ├─> InputManager ─> GameSession ─> SkateEngine ─> TrickDetector ─> ScoreEngine ─> HUD
SimFeeder (100 Hz) ┘   (sensores | SIMULACIÓN)        (calibración, fusión, ejes,      └─> ChallengeTracker
                                                       intérprete de primitivas)
App (router hash, bucle rAF, persistencia) ─ pantallas (js/ui/screens) ─ Repository (localStorage)
```

| Carpeta | Contenido |
|---|---|
| `js/engine/` | Motor puro, sin DOM: port fiel del motor Kotlin. Testeado con `node --test`. |
| `js/data/repository.js` | localStorage con prefijo `skatemartin.v1.`, documentos `{v, updatedAt, data}`, exportar/importar/restablecer; almacenamiento en memoria si localStorage no está disponible. |
| `js/platform/` | `sensors.js` (DeviceMotion → marcos del dispositivo), `simfeeder.js` (simulación en tiempo real), `audio.js` (WebAudio), `device.js` (vibración, Wake Lock, pantalla completa + bloqueo horizontal). |
| `js/render/` | `board3d.js` (tabla procedural, escena, cámara por pantalla, fallback 2D), `textures.js` (gráficos de tabla, lija, cantos, suelo, entorno, sombra, pegatina). |
| `js/game/session.js` | Une entrada, motor, puntuación, animación y desafíos; calibración en vivo y simulada. |
| `js/ui/` | `dom.js` (constructor de elementos con `textContent`, iconos), `widgets.js` (panel de simulación, barras por eje, primitivas, avisos), `screens/*` (todas las pantallas). |
| `js/app.js` | App: ajustes, estadísticas, equipamiento, tema, entrada, router con ciclo de vida de pantallas, renderer compartido (un solo `WebGLRenderer` cuyo canvas se mueve a la pantalla activa), toasts, diálogos y contabilidad de fin de sesión. |

## Paridad con Android (motor Kotlin)

| Kotlin (`engine/src/main/kotlin/.../engine/`) | Web (`web/js/engine/`) |
|---|---|
| `core/MathTypes.kt`, `core/SensorTypes.kt` | `math.js` (cuaterniones `[x,y,z,w]`), `rng.js` |
| `core/AxisMapper.kt` | `axes.js`, `mapper.js` |
| `calibration/Calibration.kt` | `calibration.js` |
| `fusion/OrientationFilter.kt` | `filter.js` (Mahony, Kp 1, tolerancia 15 % de g) |
| `motion/MotionInterpreter.kt` | `interpreter.js` |
| `detection/TrickCatalog.kt`, `TrickClassifier.kt`, `TrickDetector.kt`, `DetectionTypes.kt` | `tricks.js`, `classifier.js`, `detector.js`, `config.js` |
| `scoring/ScoreEngine.kt` | `score.js` |
| `physics/BoardAnimator.kt` | `animator.js` |
| `sim/MotionSimulator.kt` | `simulator.js` |
| `game/*.kt` (Progression, Challenges, Achievements, Customization, SkateGame) | `progression.js`, `challenges.js`, `achievements.js`, `customization.js`, `skate.js` |
| `SkateEngine.kt` | `pipeline.js` |
| `trace/SensorTrace.kt` (trazas de sensores, `docs/TRACES.md`) | `trace.js` (mismo formato CSV; `TraceRecorder`, `parseTrace`, `replayTrace`) |

Mismos umbrales, ids, textos y reglas (spec `docs/ENGINE_SPEC.md`, versión con aterrizaje por
«vuelta y asentamiento», rechazo de seguridad `FREE_FALL`, cierre de ventana sin ejes «en
construcción», acumulador previo a la ventana, caídas solo por `LOW_CONFIDENCE`/`FREE_FALL`/aterrizaje
fallido, etiquetas Sucio/Limpio/Fluido/Perfecto, airtime 700 ms, nose-up 14°). Las sesiones
simuladas siguen `ProfileStats.withSession` actualizado: solo suman sesiones, tiempo de juego y su
XP reducida (÷4); nunca trucos, récords, logros ni desafíos. Diferencias propias de la web: los
timestamps son milisegundos `DOMHighResTimeStamp` (Kotlin usa ns) y los centinelas son `null`.

## Sensores del navegador

- `rotationRate` llega en °/s con `alpha`=Z, `beta`=X, `gamma`=Y → rad/s en marco del dispositivo
  `(x=beta, y=gamma, z=alpha)` (`axes.rotationRateToDevice`). `accelerationIncludingGravity` en m/s².
- Rotación de pantalla: `screen.orientation.angle` (o `window.orientation`, −90 → 270), aplicada en el
  mapeador y re-leída al girar el dispositivo.
- Frecuencia de muestreo medida con los timestamps (se muestra en Inicio/Calibración/Ajustes); los
  timestamps repetidos o en época se corrigen para mantener el tiempo monótono.
- iOS 13+: `DeviceMotionEvent.requestPermission()` tras tocar «Empezar». Sin contexto seguro (HTTP) se
  avisa de que hace falta HTTPS y se pasa a SIMULACIÓN. Si no llega ningún evento en 1,6 s → SIMULACIÓN
  con aviso.
- Heurística: si durante las primeras 30 lecturas casi planas la gravedad sale con signo Z negativo,
  se invierte el acelerómetro (algunos iOS antiguos). Solo afecta a la fusión de inclinación; el
  detector usa el giroscopio y la magnitud |a| (caída libre), que no depende del signo.
- Wake Lock durante la partida; `navigator.vibrate` (pop, aterrizaje, caída, aviso de seguridad);
  pantalla completa + `screen.orientation.lock('landscape')` en táctiles que lo permiten; aviso
  «Gira el móvil» en vertical (descartable).

## Modo SIMULACIÓN

`SimFeeder` emite marcos de 100 Hz en la línea temporal de `performance.now()` (reposo con ruido de
0,01 rad/s) y empalma los gestos generados por `MotionSimulator` (mismos gestos que Kotlin, mapeados
con la postura/inversión/rotación actuales). Botones por truco y teclado; extra: sacudida (debe
ignorarse) y «prueba anti-caída» (inyecta |a|≈0 durante un kickflip → `FREE_FALL`). Todo pasa por el
mismo `SkateEngine` con `simulated=true` y se etiqueta **SIMULADO**. La calibración en simulación
usa 1,6 s de reposo simulado a través del `CalibrationSession` real.

## Trazas de sensores

En el paso «3 · Prueba» de la calibración se puede **grabar una traza**: se elige el truco que se va a repetir
(o «Libre»), «Grabar traza», y al pulsar «Parar y descargar» el navegador descarga
`skate-traza-AAAAMMDD-HHMMSS-<truco>.csv`, en el mismo formato que la app Android. «Descargar CSV» vuelve a
descargarla y «Compartir» usa Web Share con ficheros si el navegador lo permite.

* Durante la grabación, cada muestra pasa por `TraceRecorder.process()`, que entrega al motor el tiempo ya
  redondeado a nanosegundos (como se guarda). Así la reproducción toma exactamente las mismas decisiones.
* La grabación se para sola a los 2 minutos o si cambia la fuente (sensores ↔ simulación): la reproducción
  aplica la marca `simulated` de la cabecera a todas las muestras.
* Salir del paso de prueba durante una grabación la descarga.
* La traza sólo lleva datos de movimiento, ajustes, calibración y una descripción genérica del navegador
  (`browserSummary()` en `js/platform/device.js`: sistema y familia del navegador, nunca el *user agent*).
* Las trazas se reproducen en el ordenador con `./gradlew :engine:replayTraces -Ptraces=…` o en JS con
  `replayTrace(parseTrace(texto))`. Detalles en `docs/TRACES.md`.

## Persistencia

Claves `skatemartin.v1.{stats,settings,loadout,history,achievementDates}`. Ajustes: postura,
invertir flip/shove, sensibilidad visual, exigencia (escala de umbrales 0,7–1,3), vibración, sonido,
forzar simulación, nombre, tutorial visto. Exportar/importar JSON y restablecer desde Ajustes.

## Verificación

**Verificado automáticamente**

- `node --test web/tests/`: 73 tests (ejes y rotaciones de pantalla, calibración y filtro, clasificador,
  detector con los 17 trucos × 2 posturas × 2 rotaciones a través del pipeline completo, robustez a
  intensidad/semilla, reposo, temblor, sacudidas, trazo de vuelta, secuencias seguidas, `FREE_FALL`
  en vuelo y en aterrizaje, puntuación/combos/caídas, S.K.A.T.E., progresión, desafíos, logros,
  personalización, animación, repositorio, espaciado del simulador de los botones y 11 de trazas de sensores:
  ida y vuelta exacta, reproducción idéntica frame a frame, errores con número de línea y lectura de la traza
  de ejemplo escrita por Kotlin).
- Playwright (Chromium headless, sin sensores → SIMULACIÓN): se recorren Splash, Tutorial, Inicio,
  Selección de modo, Partida libre (trucos simulados por botón y teclado, combo, sacudida ignorada,
  aviso «¡No sueltes el móvil! Truco anulado», pausa), Resultados, Contrarreloj (temporizador, salir
  sin guardar), Calibración (captura + prueba con detección), Índice de trucos, Logros, Estadísticas,
  Personalización (cambios visibles en la tabla 3D y en el tema), Ajustes (persistencia), Desafíos
  (desafío jugado y completado), Entrenamiento (contador de aciertos), S.K.A.T.E. (partida completa
  hasta ganador) y vista móvil vertical; sin errores de consola ni de página. Capturas en
  `web/screenshots/`. (Recorrido manual del agente que escribió la versión web; no se guardó como script.)
- `node web/tests/e2e/smoke.mjs` (Playwright + Chromium, servidor estático propio en 127.0.0.1): prueba
  reproducible de extremo a extremo, 42/42 comprobaciones. Con `--root carpeta --prefix /ruta/` sirve otra
  carpeta bajo un prefijo de URL; la integración continua (`.github/workflows/ci.yml`) la usa para probar la
  carpeta exacta que publica GitHub Pages bajo `/<repositorio>/` (una ruta absoluta en `index.html` la hace
  fallar: comprobado). Splash → Tutorial («Siguiente», «Saltar») →
  Inicio; cada botón de Inicio (incluido el icono de Ajustes) abre su pantalla y «Volver» regresa a Inicio;
  desde «Elige modo», S.K.A.T.E., Entrenamiento y Desafíos vuelven a «Elige modo»; partida libre con
  Kickflip simulado (botón) y Heelflip (tecla H) reconocidos, puntuados y marcados SIMULADO; sacudida sin
  truco ni penalización; prueba anti-caída con el aviso «¡No sueltes el móvil! Truco anulado»; pausa →
  resultados SIMULADO con su aviso; la sesión simulada cuenta como sesión pero no como trucos ni récord;
  «Otra vez»; «Salir sin guardar» con confirmación; inicio de un duelo S.K.A.T.E.; ajustes persistidos en
  `localStorage`. Calibración simulada con grabación de traza: «Parar y descargar» descarga el CSV, que se
  reproduce exactamente (Ollie, mismas decisiones) y sólo describe el navegador de forma genérica; «Descargar
  CSV» lo repite, y salir de la pantalla grabando también descarga. Aviso «Gira el móvil» en vertical táctil;
  motivo correcto del modo simulación dentro de un iframe; cero errores de consola o de página.
  Con `--shots <carpeta>` guarda capturas de cada pantalla.
- Fallo real encontrado por esa prueba y corregido: «Volver» tenía destinos fijos, de modo que
  S.K.A.T.E. abierto desde Inicio volvía a «Elige modo», y Entrenamiento o Desafíos abiertos desde
  «Elige modo» volvían a Inicio. Ahora vuelven a la pantalla de origen (`App.backTarget()`).
- Otros fallos reales encontrados con esa prueba y corregidos:
  - Dos toques rápidos en los botones (o teclas) de simulación encolaban el segundo gesto 140 ms después
    del primero; como el detector ignora el movimiento ≈330 ms tras un truco (aterrizaje 100 ms +
    enfriamiento 250 ms), el segundo truco se perdía en silencio. `SimFeeder` deja ahora
    `SIM_GESTURE_GAP_MS` = 350 ms de reposo entre gestos (tests en `web/tests/simfeeder.test.mjs`, que
    fallan si se quita el hueco). El motor nunca confundía el segundo gesto con otro truco: lo descartaba.
    En Android no ocurre: la simulación ignora toques mientras dura un gesto y usa 200 ms + 500 ms de margen.
  - Si el hilo principal se bloqueaba más de 500 ms, el simulador saltaba el tiempo aunque hubiera un
    gesto en curso, partiéndolo. Ahora sólo salta tiempo en reposo.
  - Dentro de un iframe (vista integrada) el navegador bloquea los sensores y la app decía «Permiso
    denegado» o «Este navegador no ofrece sensores»; ahora explica que la vista integrada los bloquea.
- Fallo real encontrado al añadir la grabación: «Repetir calibración» desde el paso de prueba dejaba registrado
  el consumidor de muestras anterior, de modo que tras recalibrar cada muestra se procesaba dos veces. Ahora
  `capture()` lo libera antes de empezar.
- Three.js vendorizado: `web/vendor/three/three.module.min.js` y su `LICENSE` son idénticos (SHA-256) a
  los del paquete oficial `three@0.170.0` de npm.

**No verificado (requiere un móvil real)**

- Reconocimiento con sensores reales: umbrales, frecuencia y ruido reales, comportamiento de cada
  navegador (iOS Safari, Chrome Android), signo del acelerómetro en iOS, permisos.
- Wake Lock, vibración, bloqueo de orientación y pantalla completa en dispositivos concretos.
- Rendimiento en móviles de gama baja (en el entorno de pruebas WebGL corre por software a ~9 fps;
  la detección no depende del framerate porque procesa cada muestra del sensor).

## Interpretaciones y limitaciones

- Si se mantiene la pose del truco el tiempo suficiente para que terminen el aterrizaje (100 ms quieto)
  y el enfriamiento (250 ms + 80 ms) antes de volver, el trazo de vuelta puede detectarse como el
  truco opuesto: es inherente a la especificación (la vuelta es parte del gesto).
- XP de desafío solo la primera vez que se completa (evita farmeo). Entrenamiento: 4 XP por acierto;
  S.K.A.T.E.: 20 XP por partida (÷4 si son simuladas). Son decisiones de la UI web; las reglas del
  motor no cambian.
- Sin WebGL se usa una vista 2D proyectada de la tabla. iOS no permite vibración ni bloqueo de
  orientación. El tema visual cambia tanto la interfaz (variables CSS) como el fondo/suelo 3D.
