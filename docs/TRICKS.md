# Índice de trucos y reglas de reconocimiento

Definiciones propias de Skate Martin. El móvil **siempre permanece sujeto en la mano**: cada truco se
pide con un giro corto de muñeca (40–150°) y vuelta a la posición inicial; la tabla virtual completa
la rotación entera. Nada requiere lanzar, soltar ni atrapar el teléfono.

Fuente de verdad en código:
`engine/src/main/kotlin/com/skatemartin/engine/detection/TrickCatalog.kt` (catálogo),
`engine/src/main/kotlin/com/skatemartin/engine/detection/TrickClassifier.kt` (reglas) y
`engine/src/main/kotlin/com/skatemartin/engine/detection/DetectionTypes.kt` (`DetectorConfig`, umbrales).
La versión web replica las mismas reglas en `web/js/engine/classifier.js` y `web/js/engine/config.js`.

## 1. Ejes del jugador

Con el móvil en horizontal, plano y pantalla arriba (ver `docs/ENGINE_SPEC.md` §2):

| Eje | Movimiento de muñeca | Signo positivo |
|---|---|---|
| **Flip** (eje largo del móvil) | rodar el móvil sobre su eje largo | sube el **borde cercano** (talones) → dirección kickflip |
| **Shove** (eje vertical) | girar en plano, como un volante | la **cola va hacia ti** → backside |
| **Pitch** (eje transversal) | levantar punta o cola | sube la **punta** (nose) |

La postura (Regular: punta a la izquierda; Goofy: punta a la derecha) y las opciones *Invertir flips* /
*Invertir shove* de Ajustes cambian el signo de los ejes, no las reglas.

## 2. Trucos

Excursión = ángulo integrado máximo (con signo) del giroscopio dentro de la ventana del truco.

### Trucos básicos obligatorios (8)

| Truco | La tabla hace | Gesto con el móvil | Firma de reconocimiento | Puntos base | Dificultad |
|---|---|---|---|---|---|
| **Kickflip** | 1 vuelta sobre el eje largo (lado puntas) | rodar levantando el borde cercano 55–150° y volver | flip ≥ +55°, pico ≥ 5 rad/s; shove < 45° | 300 | 2 |
| **Heelflip** | 1 vuelta sobre el eje largo en sentido contrario | rodar levantando el borde lejano 55–150° y volver | flip ≤ −55°, pico ≥ 5 rad/s; shove < 45° | 300 | 2 |
| **Shuvit** (pop shove-it backside) | 180° en horizontal, sin voltear | girar en plano llevando la cola hacia ti 45–110° y volver | shove +45…+120°, pico ≥ 4 rad/s; flip < 55° | 150 | 2 |
| **Frontside Shuvit** | 180° en horizontal hacia el lado frontside | girar en plano llevando la cola lejos de ti | shove −45…−120°; flip < 55° | 175 | 2 |
| **Varial Kickflip** | kickflip + shuvit backside 180° | combinar rodar (borde cercano) y giro en plano (cola hacia ti) | flip ≥ +55° **y** shove +45…+120° | 500 | 3 |
| **Hardflip** | kickflip + shove frontside 180° | rodar (borde cercano) + giro en plano con la cola lejos | flip ≥ +55° **y** shove ≤ −45° | 600 | 4 |
| **Laser Flip** | heelflip + 360 shove frontside | rodar (borde lejano) + giro en plano amplio con la cola lejos | flip ≤ −55° **y** shove ≤ −120° | 800 | 5 |
| **Impossible** | la tabla da una vuelta completa alrededor de su eje transversal | levantar con fuerza la punta (o la cola) ≥ 110° de forma dominante y volver | \|pitch\| ≥ 110°, pico ≥ 6 rad/s y ratio pitch ≥ 1,3 × max(ratio flip, ratio shove) | 700 | 4 |

### Trucos adicionales

| Truco | Firma | Puntos | Dificultad |
|---|---|---|---|
| Ollie | pitch ≥ +20° (punta arriba), pico ≥ 3 rad/s, sin flip ni shove y sin cumplir Impossible | 100 | 1 |
| Nollie | pitch ≤ −20° (cola arriba), mismas condiciones | 120 | 1 |
| 360 Shuvit | shove ≥ +120° | 300 | 3 |
| FS 360 Shuvit | shove ≤ −120° | 325 | 3 |
| Double Kickflip | flip ≥ +170° | 550 | 4 |
| Double Heelflip | flip ≤ −170° | 550 | 4 |
| 360 Flip (tre flip) | flip ≥ +55° y shove ≥ +120° | 750 | 5 |
| Varial Heelflip | flip ≤ −55° y shove −45…−120° | 550 | 3 |
| Inward Heelflip | flip ≤ −55° y shove ≥ +45° | 550 | 4 |

## 3. Orden de decisión

1. **Seguridad:** si |a| < 3 m/s² durante ≥ 60 ms (caída libre: el móvil se ha soltado) → `FREE_FALL`, truco anulado y aviso.
2. **Duración:** < 60 ms → `TOO_SHORT`; > 900 ms → `TOO_LONG`.
3. **Sacudidas:** ≥ 4 inversiones fuertes de signo (|ω| > 2 rad/s a ambos lados) en un eje → `SHAKE`.
4. **Impossible** (pitch dominante) → **flip+shove** (variales) → **flip** (simple/doble) → **shove** (180/360) → **pop** (Ollie/Nollie).
5. Si ningún eje supera su umbral → `WEAK` (no se inventa ningún truco).
6. **Confianza** = 0,5 + 0,5·clamp(margen mínimo / 0,5), donde el margen mide la distancia de cada eje a su frontera de decisión (activos por encima, inactivos por debajo). Penalización ×0,8 si el eje principal tiene ≥ 2 inversiones de signo. Si confianza < 0,5 → `LOW_CONFIDENCE`.

`WEAK`, `TOO_SHORT`, `TOO_LONG` y `SHAKE` se ignoran sin penalizar (movimientos accidentales).
`LOW_CONFIDENCE`, `FREE_FALL` y un aterrizaje fallido cuentan como **bail**: se pierde el combo y −100 puntos.

## 4. Ventanas temporales y aterrizaje

* La ventana se abre cuando la velocidad angular supera 4 rad/s (con un pre-acumulador para no perder el arranque) y se cierra al quedarse quieta 70 ms, al pasar el pico (85 % del máximo durante 60 ms sin otro eje creciendo) o a los 900 ms.
* **Aterrizaje:** tras clasificar, se espera a que la muñeca vuelva cerca de la posición inicial y se estabilice (≥ 100 ms de calma, máximo 700 ms). La vuelta de muñeca **no** se detecta como el truco contrario (fase LANDING + enfriamiento de 250 ms).
* **Encadenar:** entre el final de un gesto y el inicio del siguiente hace falta un momento de quietud. Con datos simulados el umbral medido está entre 340 y 380 ms; con ≥ 400 ms ambos trucos cuentan siempre. Un gesto que empieza antes se **ignora**: nunca se lee como otro truco ni penaliza (`RobustnessTest.closelySpacedGesturesAreNeverMisreadAndCountWithA400msPause`, 108 casos). Los tutoriales piden «casi medio segundo» quieto entre trucos.
* **Calidad** (0–1): 35 % claridad (ejes no deseados pequeños) + 35 % compromiso (cuánto se supera el umbral) + 30 % "snap" (pico de velocidad), combinada con la estabilidad del aterrizaje. Etiquetas: Sucio < 0,40 ≤ Limpio < 0,70 ≤ Fluido < 0,88 ≤ **Perfecto**.

## 5. Dificultad configurable

Ajustes → *Exigencia del reconocimiento* (0,7–1,3) escala los umbrales de ángulo y de velocidad
(`DetectorConfig.withDifficulty`). Fácil = umbrales más bajos; Exigente = hace falta más giro.

## 6. Estado de la validación

Las reglas están verificadas con **secuencias de sensores simuladas** (`MotionSimulator`, con ruido,
fuga entre ejes, temblor de mano y sacudidas): 612 casos (17 trucos × 2 posturas × 2 orientaciones
horizontales × 3 intensidades × 3 semillas) en `engine/src/test/kotlin/com/skatemartin/engine/TrickRecognitionTest.kt`.
**No se ha probado todavía con sensores reales de un teléfono**: los umbrales pueden necesitar ajuste
con datos de dispositivos reales (la pantalla *Prueba de sensores* muestra las excursiones medidas para
hacerlo).
