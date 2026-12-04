# Arquitectura

Skate Martin tiene dos clientes (Android nativo y web HTML5) que comparten **un mismo contrato de motor**
(`docs/ENGINE_SPEC.md`). En Android el motor es un módulo Kotlin/JVM puro (`:engine`) sin dependencias
de Android, lo que permite probarlo en la JVM y reutilizarlo; la web lo replica en ES modules
(`web/js/engine/`) con las mismas constantes y reglas.

```
                       ┌──────────────────────── :engine (Kotlin/JVM puro, testeado) ───────────────────────┐
 SensorManager         │                                                                                      │
 (gyro/accel/          │  SensorFrame ─► bias ─► Fusión (rotation vector │ Mahony) ─► AxisMapper ─► RiderRates  │
  game rotation        │                 │                                   │                │               │
  vector, 200 Hz)      │                 ▼                                   ▼                ▼               │
      │                │          Calibration (referencia,            MotionInterpreter   TrickDetector       │
      ▼                │           deriva, ruido, checks)             (primitivas)        (máquina estados)   │
 SensorController ─────┤                                                                      │               │
 (hilo "skate-engine") │                                                                      ▼               │
                       │                                                               TrickClassifier        │
                       │                                                                      │ eventos       │
                       │   ScoreEngine ◄── Pop/Recognized/Rejected/Landed ────────────────────┘               │
                       │   ChallengeTracker · SkateGame · Progression · Achievements · Customization          │
                       │   BoardAnimator (inclinación en vivo + animación canónica del truco)                 │
                       │   MotionSimulator (genera gestos sintéticos → MISMO pipeline, marcado SIMULADO)      │
                       └──────────────────────────────────────────────────────────────────────────────────────┘
                                  │ StateFlow<GameUiState> (~30 Hz)          │ BoardPose (cada frame GL)
                                  ▼                                          ▼
                    Jetpack Compose (MVVM: AppViewModel)          BoardRenderer (OpenGL ES 2.0, hilo GL)
                                  │
                                  ▼
                    Room (sesiones) + documento JSON de perfil (preparado para sincronizar)
```

## Módulos pedidos → código

| Módulo | Android (Kotlin) | Web (JS) |
|---|---|---|
| Core | `engine/src/main/kotlin/com/skatemartin/engine/core/` (`MathTypes.kt`, `SensorTypes.kt`, `AxisMapper.kt`) | `web/js/engine/math.js`, `axes.js`, `mapper.js`, `config.js` |
| Sensors | `app/src/main/java/com/skatemartin/app/sensors/SensorController.kt` | `web/js/platform/sensors.js` |
| SensorFusion | `engine/.../fusion/OrientationFilter.kt` (Mahony + uso del *game rotation vector*) | `web/js/engine/filter.js` |
| Calibration | `engine/.../calibration/Calibration.kt` + `app/.../ui/screens/CalibrationScreens.kt` | `web/js/engine/calibration.js` |
| TrickDetection | `engine/.../detection/` (`TrickDetector.kt`, `TrickClassifier.kt`, `TrickCatalog.kt`, `DetectionTypes.kt`), `engine/.../motion/MotionInterpreter.kt` | `web/js/engine/detector.js`, `classifier.js`, `tricks.js`, `interpreter.js` |
| Scoring | `engine/.../scoring/ScoreEngine.kt` | `web/js/engine/score.js` |
| SkatePhysics | `engine/.../physics/BoardAnimator.kt` | `web/js/engine/animator.js` |
| Gameplay | `engine/.../game/SkateGame.kt`, `Challenges.kt`, `app/.../game/GameController.kt` | `web/js/engine/skate.js`, `challenges.js`, `web/js/game/session.js` |
| Statistics | `engine/.../game/Progression.kt` (`ProfileStats`), `app/.../data/` | `web/js/engine/progression.js`, `web/js/data/repository.js` |
| Achievements | `engine/.../game/Achievements.kt` | `web/js/engine/achievements.js` |
| Settings | `app/.../data/Repositories.kt` (`SettingsRepository`), `ConfigScreens.kt` | `web/js/data/repository.js` |
| UI | `app/.../ui/` (Compose + Material 3, `Navigation.kt`, `screens/`, `components/`, `theme/`) | `web/index.html`, `web/css/app.css`, `web/js/ui/` |
| Rendering3D | `app/.../render/` (`BoardRenderer.kt`, `MeshBuilder.kt`, `TextureFactory.kt`, `BoardView.kt`) | `web/js/render/board3d.js` (Three.js r170, MIT), `textures.js` |
| Trazas de sensores (grabar y reproducir, `docs/TRACES.md`) | `engine/.../trace/` (`SensorTrace.kt`: formato CSV, lector, escritor, `TraceReplay`; `TraceReplayCli.kt`: `./gradlew :engine:replayTraces`), `app/.../data/TraceStore.kt` (fichero + `FileProvider`), grabadora en `GameController` | `web/js/engine/trace.js` (`TraceRecorder`, `parseTrace`, `replayTrace`), paso «3 · Prueba» de `web/js/ui/screens/calibration.js` |

(`engine/...` = `engine/src/main/kotlin/com/skatemartin/engine`, `app/...` = `app/src/main/java/com/skatemartin/app`.)

## Hilos (Android)

* **skate-engine** (`HandlerThread`, prioridad `URGENT_DISPLAY`): recibe los eventos de `SensorManager`
  (registrados con ese `Handler`), ejecuta todo el motor y la lógica de partida. Un único hilo → sin
  condiciones de carrera en el estado del juego.
* **GL thread** (`GLSurfaceView`): cada frame pide `GameController.pose(now)`; el `BoardAnimator` está
  protegido por un lock y la orientación en vivo es `@Volatile`.
* **Main/UI**: Compose observa `StateFlow<GameUiState>` (limitado a ~30 Hz para no recomponer a 200 Hz).
* La persistencia se hace en `viewModelScope` (Room suspend).

## Latencia y suavizado

* Muestreo pedido a 200 Hz (5000 µs) — el máximo sin permiso especial en Android 12+; se mide la
  frecuencia real (`SampleRateEstimator`) y se muestra en Calibración y Prueba de sensores.
* El *pop* se emite al abrir la ventana (respuesta inmediata: salto, sonido y vibración) y el truco se
  anima en cuanto se clasifica, al terminar el gesto de ida y vuelta. Medido por `LatencyTest` con gestos
  **simulados** a 200 Hz (tiempo de sensor desde el inicio del giro de muñeca, 51 gestos): *pop* mediana
  20 ms (p90 54 ms), reconocimiento mediana 389 ms (p90 464 ms), aterrizaje mediana 649 ms (p90 771 ms).
  El motor gasta ~3,5 µs de CPU por muestra (JVM del entorno de desarrollo), despreciable frente a los
  5 ms entre muestras. Falta medir en un móvil la latencia del sensor (HAL) y de la pantalla.
* La tabla refleja la inclinación del móvil con `slerp` exponencial (τ = 60 ms), sensibilidad
  configurable, límite de 35° y filtro paso-alto del yaw (sin magnetómetro el yaw deriva).
* Reducción de vibraciones: el detector exige 4 rad/s para abrir ventana, ignora sacudidas
  (inversiones de signo) y el intérprete mide el nivel de temblor (RMS de alta frecuencia).

## Trazas de sensores

Para ajustar los umbrales con sensores reales, la Prueba de sensores (Android) y el paso de prueba de la calibración
(web) graban **trazas**: las muestras que procesa el motor y sus decisiones, en un CSV común a las dos versiones
(`docs/TRACES.md`). `SkateEngine.beginTrace()` (Kotlin y JS) fija un estado inicial que `restoreTraceStart()`
reconstruye en otro motor, de modo que reproducir una traza en el ordenador da **las mismas decisiones** que en el
móvil (comprobado frame a frame en las pruebas). En Android la grabación corre en el hilo *skate-engine*, se guarda
en `Dispatchers.IO` en el almacenamiento propio de la app y se comparte con un `FileProvider`, sin permisos
nuevos. En la web se descarga como fichero y se comparte con Web Share si el navegador puede. La grabadora web da
al motor los tiempos ya redondeados a nanosegundos, igual que se guardan.

## Persistencia y sincronización futura

* `sessions` (Room): una fila por sesión con modo, puntuación, trucos (JSON), XP, flag `simulated`.
* `kv` (Room): documentos JSON `profile` y `loadout` con esquema versionado (`"v": 1`). Al ser JSON
  plano, pueden enviarse tal cual a un backend; la fusión sería por máximo/suma campo a campo.
* Ajustes en `SharedPreferences` (síncronos, pequeños).
* Las sesiones simuladas sólo suman tiempo y XP reducida (25 %); nunca cuentan como trucos reales,
  récords, logros ni desafíos (`ProfileStats.withSession`).

## Render 3D

Si OpenGL no está disponible o el renderer informa de un error (shader, contexto, excepción en un frame), `BoardView`
cambia a `BoardFallback2D`: proyecta en un `Canvas` la misma geometría y pose, de modo que la zona de la tabla nunca
queda vacía ni se cierra la app. Todo es procedural y original: tabla tipo *popsicle* con kicktails asimétricos (`DeckGeometry`),
ejes, ruedas que giran según la distancia recorrida, sombra de contacto, suelo de hormigón con juntas
que se desplaza, niebla y cielo en degradado. Las texturas (gráfico de la tabla, lija, suelo) se dibujan
con `Canvas` en tiempo de ejecución según la personalización. La compensación de contacto evita que la
tabla atraviese el suelo al inclinarla (pivota sobre el punto más bajo, como una tabla real).

## Pruebas

* `engine/src/test/kotlin/com/skatemartin/engine/TrickRecognitionTest.kt` — reconocimiento con datos
  simulados (612 casos), falsos positivos (reposo, temblor, sacudidas), vuelta de muñeca, caída libre,
  gesto tímido, inversión de ejes, ida y vuelta del mapeo de ejes.
* `engine/src/test/kotlin/com/skatemartin/engine/GameRulesTest.kt` — puntuación, combos, frescura,
  bails, S.K.A.T.E., niveles, sesiones simuladas, logros, desbloqueos, desafíos, calibración, animador.
* `app/src/test/java/com/skatemartin/app/MeshGeometryTest.kt` — geometría 3D procedural.
* `app/src/test/java/com/skatemartin/app/PersistenceJsonTest.kt` — documentos JSON de persistencia.
* `engine/src/test/kotlin/com/skatemartin/engine/RobustnessTest.kt` — frecuencias de muestreo 50–400 Hz, trucos encadenados y gestos muy seguidos (nunca mal leídos; con ≥ 400 ms de pausa cuentan ambos).
* `tools/check-gles-shaders.mjs` — compila y enlaza los shaders GLSL ES 1.00 de `BoardRenderer` con el compilador de WebGL 1 (Chromium) y comprueba los nombres de `attribute`/`uniform`.
* `engine/src/test/kotlin/com/skatemartin/engine/LatencyTest.kt` — latencia algorítmica (pop, reconocimiento, aterrizaje) y CPU por muestra con gestos simulados.
* `app/src/test/java/com/skatemartin/app/ui/AppUiTest.kt` — UI y navegación en la JVM (Robolectric + Compose UI test):
  botones de Inicio/Modos, doble toque durante transiciones, partida simulada completa y parada del monitor de
  sensores al pasar la app a segundo plano (`ON_PAUSE`); genera capturas.
* `engine/src/test/kotlin/com/skatemartin/engine/TraceTest.kt` — trazas de sensores: ida y vuelta CSV exacta, reproducción
  idéntica a la grabación (eventos y orientación frame a frame), errores con número de línea, y lectura de la traza
  de ejemplo de la web.
* `web/tests/*.test.mjs` — motor web con `node --test` (`trace.test.mjs`: las mismas garantías de las trazas en JS y
  la traza de ejemplo de Kotlin).
