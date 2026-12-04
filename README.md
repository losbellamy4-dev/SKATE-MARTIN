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
| Tests del motor y de la app (JVM) | ✅ 27/27 pasan (ver «Resultados») |
| Reconocimiento de trucos | ✅ Verificado **sólo con datos de sensores simulados** (612 casos + falsos positivos) |
| Reconocimiento con sensores **reales** | ⚠️ **No probado aún en un teléfono físico** (no había dispositivo ni emulador con KVM en el entorno de desarrollo). Los umbrales pueden necesitar ajuste |
| Render 3D Android (OpenGL ES 2.0) | ⚠️ Compila y su geometría tiene tests, pero **no se ha visto en pantalla** (sin emulador/GPU en el entorno) |
| UI Android en dispositivo | ⚠️ Compila; no ejecutada en dispositivo/emulador |
| Versión web | ver sección «Versión web» |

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
4. Encadena trucos en menos de 2,5 s para hacer combos. Definiciones completas: `docs/TRICKS.md`.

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

## Pendiente / limitaciones conocidas

* Probar y ajustar los umbrales con **sensores reales** en varios teléfonos (prioridad 1).
* Ver el render GL y la UI en dispositivo; medir latencia extremo a extremo real.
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
  src/test/kotlin/com/skatemartin/engine/  TrickRecognitionTest.kt, GameRulesTest.kt
app/                          App Android (Compose, MVVM, Room, OpenGL ES)
  src/main/java/com/skatemartin/app/
    MainActivity.kt SkateApp.kt AppViewModel.kt
    sensors/ game/ data/ audio/ render/ ui/{Navigation.kt, components/, screens/, theme/}
  src/test/java/com/skatemartin/app/      MeshGeometryTest.kt, PersistenceJsonTest.kt
web/                          Versión HTML5 (ES modules, Three.js r170 MIT en web/vendor/three/)
docs/
  RESEARCH.md      Investigación pública (verificado / hipótesis / desconocido, con fuentes)
  ENGINE_SPEC.md   Contrato común del motor (ejes, umbrales, estados, puntuación, modos)
  TRICKS.md        Definiciones de trucos y reglas de reconocimiento
  ARCHITECTURE.md  Arquitectura, módulos, hilos, persistencia
```

## Compilar

Requisitos: JDK 17 y Android SDK con `platforms;android-35` y `build-tools;35.0.0`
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

## Resultados (entorno de desarrollo, 2026-12-04)

* `./gradlew :app:assembleDebug` → **BUILD SUCCESSFUL**, `app-debug.apk` ≈ 10,8 MB.
* `:engine:test` → `GameRulesTest` 11/11, `TrickRecognitionTest` 8/8 (incluye 612 casos de reconocimiento simulado).
* `:app:testDebugUnitTest` → `MeshGeometryTest` 5/5, `PersistenceJsonTest` 3/3.
* Tipo de prueba: **simulada / JVM**. No hubo dispositivo físico ni emulador (sin KVM) disponibles.

## Versión web

(Se completa al integrar `web/`.)

## Licencias

Código y recursos originales de este repositorio. Three.js (r170) se incluye en `web/vendor/three/`
bajo licencia MIT (`web/vendor/three/LICENSE`). Iconos de interfaz Android: Material Icons (Apache 2.0)
vía `androidx.compose.material:material-icons-core`.
