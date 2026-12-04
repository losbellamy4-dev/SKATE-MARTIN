# Skate Martin

Juego de skate virtual **original** para Android (Kotlin + Jetpack Compose) y web (HTML5 + Three.js) en el
que **el teléfono es el controlador físico de la tabla**: giroscopio, acelerómetro y vector de rotación
(fusión de sensores) reconocen trucos hechos con giros cortos de muñeca, y una tabla 3D en tiempo real
refleja el movimiento del móvil.

Inspirado funcionalmente en la idea de *Skate-It!* (App Store, id 6835616314) a partir de información
pública (ver `docs/RESEARCH.md`). **No contiene código, gráficos, sonidos, personajes, marca ni diseños
de esa app**, ni se ha descompilado nada. Todo el arte (tabla, texturas, icono, sonidos sintetizados) se
genera por código y es original. No tiene relación con *Skate It* de EA.

> **Seguridad:** el móvil se mantiene **siempre sujeto en la mano**. Ningún truco requiere lanzar, soltar
> ni atrapar el teléfono (al contrario que en la app que inspira la idea). Si se detecta caída libre, el
> truco se anula y se muestra un aviso.

## Estado real (qué está verificado y qué no)

| Aspecto | Estado |
|---|---|
| Compilación Android (`:app:assembleDebug`) | ✅ Verificada — genera `app/build/outputs/apk/debug/app-debug.apk` |
| Tests del motor y de la app (JVM) | ✅ 36/36 pasan (ver «Resultados») |
| Reconocimiento de trucos | ✅ Verificado **sólo con datos de sensores simulados** (612 casos, 50–400 Hz, trucos encadenados, falsos positivos) |
| Navegación y flujo completo de la UI | ✅ Tests de UI en la JVM con Robolectric: todos los botones de Inicio y de Selección de modo, doble toque, partida simulada completa (inicio → truco reconocido → pausa → resultados) y liberación de sensores al pasar a segundo plano |
| Reconocimiento con sensores **reales** | ⚠️ **No probado aún en un teléfono físico** (no había dispositivo ni emulador con KVM en el entorno de desarrollo). Los umbrales pueden necesitar ajuste |
| Render 3D Android (OpenGL ES 2.0) | ⚠️ Compila, su geometría tiene tests y sus shaders compilan y enlazan con un compilador GLSL ES 1.00 real (`tools/check-gles-shaders.mjs`), pero **no se ha visto en pantalla** (sin emulador/GPU en el entorno). Si GL falla en un dispositivo, la app cambia sola a una vista 2D de respaldo |
| UI Android | ✅ Renderizada en la JVM (Robolectric) y revisada con capturas (`docs/screenshots/android/`); ⚠️ no ejecutada en un dispositivo/emulador real |
| Versión web | ✅ 62 tests del motor JS (Node) y 34 comprobaciones de extremo a extremo en Chromium (modo simulación, sin errores de consola); ⚠️ sensores reales del navegador no probados en un móvil. Ver «Versión web» |

## Cómo se juega

1. Sujeta el móvil en horizontal, plano, pantalla arriba (como si fuera la tabla vista desde arriba).
   Borde cercano = talones, borde lejano = puntas. Regular: punta a la izquierda; Goofy: a la derecha.
2. **Calibra** tu postura cómoda (1,5 s quieto): se capturan la orientación de referencia, la deriva del
   giroscopio, el ruido y la frecuencia real de los sensores.
3. Haz giros cortos (40–150°) y **vuelve a la posición inicial**:
   * rodar sobre el eje largo → Kickflip / Heelflip,
   * girar en plano como un volante → Shuvit / Frontside Shuvit,
   * combinaciones → Varial Kickflip, Hardflip, Laser Flip, 360 Flip…,
   * levantar la punta con fuerza → Impossible; golpe corto de punta/cola → Ollie / Nollie.
4. Encadena trucos en menos de 2,5 s para hacer combos, dejando casi medio segundo de quietud entre uno y otro
   (un gesto que empieza antes se ignora). Definiciones completas: `docs/TRICKS.md`.

**Modo simulación** (Ajustes, o automático si no hay giroscopio): botones que generan el movimiento
sintético de cada truco y lo pasan por **el mismo motor de reconocimiento**. Todo lo simulado se marca
como SIMULADO y nunca cuenta para récords, logros, desafíos ni estadísticas de trucos reales.

## Funciones implementadas (Android)

* **Pantallas (16):** Splash, Tutorial (6 páginas), Inicio, Selección de modo, Desafíos, Configuración de
  S.K.A.T.E., Calibración (postura → comprobación de sensores → captura → resultado con medidas),
  Prueba de sensores (ejes en vivo, estado del detector, último reconocimiento), Partida, Resultados,
  Estadísticas, Índice de trucos, Detalle de truco (demo 3D), Logros, Personalización, Configuración.
  Todos los botones tienen acción.
* **Modos:** Libre, Sesión 60 s, Entrenamiento (truco objetivo, % de acierto, indicaciones), 16 Desafíos
  (puntuación, secuencias, combos, perfectos, variedad, récord, con tiempo y XP), S.K.A.T.E. local
  2 jugadores (turnos, letras, intentos, última letra con 2 intentos, historial, ganador), Prueba de sensores.
* **Motor:** fusión (game rotation vector o filtro Mahony propio), calibración con chequeos, mapeo de
  ejes por rotación de pantalla y postura, detector con máquina de estados ARMED→ACTIVE→LANDING→COOLDOWN,
  clasificador de 17 trucos con confianza y calidad, rechazo de falsos positivos (reposo, temblor,
  sacudidas, vuelta de muñeca), detector de caída libre, dificultad configurable.
* **Puntuación original:** base × calidad × frescura (penaliza repetir) × bonus Perfecto, +50 por truco
  nuevo, multiplicador de combo hasta ×8 (tamaño + variedad), bails −100 y pérdida de combo, récord personal.
* **Progresión:** XP y niveles con títulos, 17 logros, desbloqueos de personalización por nivel/logro/desafío.
* **Personalización:** 8 gráficos de tabla, 6 colores, 5 ruedas, 3 ejes, 3 lijas, 4 accesorios (risers,
  pegatina, luz LED inferior), 4 temas visuales de la interfaz y del escenario 3D.
* **3D:** tabla procedural con kicktails, ejes, ruedas que giran, sombra, suelo que se desplaza, niebla;
  la tabla refleja la inclinación del móvil (suavizado, sensibilidad, límite) y anima cada truco.
* **Feedback:** sonidos sintetizados en tiempo de ejecución y vibración háptica (pop, aterrizaje,
  perfecto, combo, bail, aviso de seguridad).
* **Persistencia local:** Room (historial de sesiones) + documentos JSON de perfil y personalización
  preparados para sincronizar con un servidor en el futuro.

## Capturas (Android)

Renderizadas por los tests de UI en la JVM (Robolectric, pantalla horizontal de 891×411 dp), **no capturadas en un
teléfono**. En la JVM no hay OpenGL, así que la tabla aparece con la vista 2D de respaldo; en un teléfono la app usa
la escena 3D (OpenGL ES 2.0), que todavía no se ha visto en un dispositivo real.

| | |
|---|---|
| ![Inicio](docs/screenshots/android/03_home.png) | ![Calibración](docs/screenshots/android/08_calibracion.png) |
| ![Partida](docs/screenshots/android/15_partida_truco.png) | ![Resultados](docs/screenshots/android/17_resultados.png) |
| ![Índice de trucos](docs/screenshots/android/04_trucos.png) | ![Personalizar](docs/screenshots/android/07_personalizar.png) |

Más en `docs/screenshots/android/`. Los tests regeneran todas en `app/build/screenshots/`.

## Pendiente / limitaciones conocidas

* Probar y ajustar los umbrales con **sensores reales** en varios teléfonos (prioridad 1).
* Ver el render GL y la UI en dispositivo; medir latencia extremo a extremo real (sólo está medida la
  latencia algorítmica con datos simulados, ver «Resultados»).
* Web: probar los sensores del navegador en iOS Safari y Chrome Android (permiso de iOS, signo del
  acelerómetro, frecuencia real), y el rendimiento WebGL en móviles.
* Sin sincronización en la nube (la arquitectura está preparada, el backend no existe).
* APK sólo *debug* (sin firma de release ni Play Store).
* S.K.A.T.E. sólo local (mismo móvil).
* Sin tests instrumentados de UI (Espresso/Compose en dispositivo).

## Estructura del proyecto

```
settings.gradle.kts, build.gradle.kts, gradle.properties, gradlew, gradle/wrapper/
engine/                       Motor Kotlin/JVM puro (sin Android) + tests
  src/main/kotlin/com/skatemartin/engine/
    core/ fusion/ calibration/ detection/ motion/ scoring/ physics/ game/ sim/ SkateEngine.kt
  src/test/kotlin/com/skatemartin/engine/  TrickRecognitionTest, GameRulesTest, RobustnessTest, LatencyTest
app/                          App Android (Compose, MVVM, Room, OpenGL ES)
  src/main/java/com/skatemartin/app/
    MainActivity.kt SkateApp.kt AppViewModel.kt
    sensors/ game/ data/ audio/ render/ ui/{Navigation.kt, components/, screens/, theme/}
  src/test/java/com/skatemartin/app/      MeshGeometryTest, PersistenceJsonTest, ui/AppUiTest (Robolectric)
tools/check-gles-shaders.mjs  Compila y enlaza los shaders Android con un compilador GLSL ES real
web/                          Versión HTML5 (ES modules sin compilación, Three.js r170 MIT en web/vendor/three/)
  index.html css/ js/{engine,platform,render,ui,game,data}/ tests/ (Node) tests/e2e/smoke.mjs (Playwright)
docs/
  RESEARCH.md      Investigación pública (verificado / hipótesis / desconocido, con fuentes)
  ENGINE_SPEC.md   Contrato común del motor (ejes, umbrales, estados, puntuación, modos)
  TRICKS.md        Definiciones de trucos y reglas de reconocimiento
  ARCHITECTURE.md  Arquitectura, módulos, hilos, persistencia
  WEB.md           Arquitectura y estado de la versión web
  screenshots/android/  Capturas de la UI Android (Robolectric)
```

## Compilar

Requisitos: JDK 17 o superior (compilado aquí con JDK 21) y Android SDK con `platforms;android-35` y
`build-tools;35.0.0`
(`local.properties` con `sdk.dir=...` o variable `ANDROID_HOME`).

```bash
./gradlew :app:assembleDebug
```

APK generado: `app/build/outputs/apk/debug/app-debug.apk`

## Instalar en un teléfono Android (8.0+ / API 26+)

Con depuración USB activada:

```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

O copia el APK al teléfono y ábrelo (permitiendo «instalar apps de origen desconocido»).
Se necesita giroscopio para jugar con sensores; sin él la app funciona en modo simulación.

## Ejecutar las pruebas

```bash
./gradlew :engine:test :app:testDebugUnitTest
```

Informes: `engine/build/reports/tests/test/index.html` y `app/build/reports/tests/testDebugUnitTest/index.html`.

Comprobación de los shaders OpenGL ES 2.0 de la tabla (necesita Node, Playwright y Chromium): los compila y enlaza
con el compilador GLSL ES 1.00 de WebGL 1 y verifica que existen todos los `attribute`/`uniform` que pide el código.

```bash
node tools/check-gles-shaders.mjs
```
Los tests de UI usan Robolectric, que descarga una vez el framework Android (~150 MB) al ejecutarse.

## Resultados (entorno de desarrollo, 2026-12-04)

* `./gradlew :engine:test :app:testDebugUnitTest :app:assembleDebug --rerun-tasks` → **BUILD SUCCESSFUL**
  (1 min 21 s), `app-debug.apk` ≈ 10,5 MB. Revisado con las herramientas del SDK: `aapt2 dump badging` →
  `com.skatemartin.app` 0.1.0, minSdk 26, targetSdk 35, OpenGL ES 2.0, único permiso pedido `VIBRATE`
  (más el interno de AndroidX), giroscopio y acelerómetro declarados como no obligatorios; `apksigner verify` →
  firmado con la clave *debug* (esquema v2); `zipalign -c` → correcto.
* `:engine:test` → `GameRulesTest` 11/11, `TrickRecognitionTest` 8/8 (612 casos de reconocimiento simulado),
  `RobustnessTest` 3/3 (17 trucos a 50/60/100/200/400 Hz; 9 trucos encadenados en ambas posturas; gestos muy
  seguidos: nunca se leen como otro truco y, con ≥ 400 ms de quietud entre ellos, cuentan los dos), `LatencyTest` 1/1.
* Latencia **algorítmica** medida por `LatencyTest` con gestos simulados a 200 Hz (51 gestos, tiempo de sensor
  desde el inicio del giro de muñeca): *pop* (salto, sonido y vibración) mediana **20 ms** (p90 54 ms);
  truco reconocido (empieza su animación) mediana **389 ms** (p90 464 ms), porque se clasifica al terminar el
  gesto de ida y vuelta; aterrizaje y puntos mediana **649 ms** (p90 771 ms). CPU del motor: **3,5 µs por
  muestra** en la JVM del entorno. No incluye la latencia del hardware/HAL del sensor ni la de pantalla.
* `:app:testDebugUnitTest` → `MeshGeometryTest` 5/5, `PersistenceJsonTest` 3/3, `AppUiTest` 5/5 (Robolectric).
* `node tools/check-gles-shaders.mjs` → shaders de vértice y fragmento compilan y enlazan (WebGL 1 / GLSL ES 1.00 en
  Chromium); los 3 `attribute` y 10 `uniform` que usa `BoardRenderer` están activos. La herramienta falla si se
  introduce un error de sintaxis o un nombre mal escrito (comprobado).
* Tipo de prueba: **simulada / JVM** (incluida la UI con Robolectric). No hubo dispositivo físico ni emulador (sin KVM).
* Fallos reales encontrados y corregidos gracias a estos tests: doble toque en «Volver» durante la transición que
  dejaba la pantalla vacía; `getDisplay()` que podía lanzar excepción al arrancar; botones de Inicio truncados
  («TUTO…») y acciones de Calibración fuera de pantalla en móviles de 411 dp de alto; etiquetas recortadas en
  las tarjetas de estadísticas; y la pantalla «Prueba de sensores», que dejaba los sensores muestreando a 200 Hz
  si se salía de la app desde ella (ahora se paran en `ON_PAUSE` y se reanudan en `ON_RESUME`; el test falla con
  el código anterior).

## Versión web

Misma idea y mismo motor, portado de Kotlin a JavaScript (módulos ES, sin paso de compilación ni
dependencias en tiempo de ejecución salvo Three.js r170, incluido y verificado byte a byte contra el
paquete oficial de npm). No hace peticiones de red: gráficos procedurales, sonidos con WebAudio y datos en
`localStorage`. Detalles: `web/README.md` y `docs/WEB.md`.

**Ejecutar en un ordenador** (entra en modo SIMULACIÓN porque no hay sensores de movimiento):

```bash
python3 -m http.server -d web 8080
```

y abrir <http://localhost:8080>. Los botones en pantalla o el teclado (K = Kickflip, H = Heelflip, S = Shuvit…)
generan el movimiento de muñeca simulado, que pasa por el mismo motor; todo se marca **SIMULADO**.

**Jugar con el móvil:** los navegadores sólo dan el giroscopio en **HTTPS** (o `localhost`). Publica la carpeta
`web/` en cualquier hosting estático con HTTPS, o sírvela con un certificado propio (instrucciones en
`web/README.md`). En iOS 13+ el permiso de movimiento se pide al tocar «Empezar». Sostén el móvil en
horizontal, pantalla arriba, y haz giros cortos de muñeca; nunca lo sueltes.

**Pruebas:**

```bash
node --test web/tests/
```

62/62 pasan (Node 22): ejes y rotaciones de pantalla, calibración, clasificador, los 17 trucos × 2 posturas ×
2 rotaciones por el pipeline completo, reposo, temblor, sacudidas, trazo de vuelta, caída libre, puntuación,
combos, S.K.A.T.E., progresión, desafíos, logros, personalización, persistencia y el simulador de los botones.

```bash
node web/tests/e2e/smoke.mjs
```

Prueba de extremo a extremo en Chromium sin interfaz (necesita Playwright y Chromium), con un servidor local en
127.0.0.1: 34/34 comprobaciones (12 ejecuciones seguidas sin fallos). Recorre todas las pantallas desde Inicio
y desde «Elige modo», juega trucos simulados (botón y teclado), comprueba que una sacudida no puntúa, que la prueba anti-caída anula el truco con
el aviso de seguridad, pausa, resultados, «Otra vez», «Salir sin guardar», S.K.A.T.E., persistencia de ajustes,
el aviso de girar el móvil en vertical, el mensaje correcto cuando la web va dentro de un iframe, y que no hay
errores de consola. Fallos reales que encontró, ya corregidos: «Volver» en S.K.A.T.E. abierto desde Inicio
llevaba a «Elige modo»; dos toques rápidos en los botones de simulación encolaban el segundo gesto a 140 ms del
primero y el detector lo descartaba en silencio (ahora hay 350 ms de reposo entre gestos simulados); un bloqueo
largo del hilo principal podía partir un gesto simulado; y dentro de un iframe el motivo del modo simulación
era engañoso.

Capturas (Chromium, modo simulación): `web/screenshots/01-inicio.png`, `02-partida.png`,
`03-aviso-seguridad.png`, `04-calibracion.png`, `05-personalizar.png`, `06-movil-vertical.png`.

**No verificado:** reconocimiento con los sensores reales de un móvil (iOS Safari, Chrome Android), el flujo de
permiso de iOS, vibración, Wake Lock, bloqueo de orientación y el rendimiento WebGL en móviles (en el entorno de
pruebas WebGL va por software).

## Licencias

Código y recursos originales de este repositorio. Three.js (r170) se incluye en `web/vendor/three/`
bajo licencia MIT (`web/vendor/three/LICENSE`). Iconos de interfaz Android: Material Icons (Apache 2.0)
vía `androidx.compose.material:material-icons-core`.
