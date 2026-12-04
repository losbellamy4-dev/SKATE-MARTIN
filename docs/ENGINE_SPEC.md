# SKATE MARTIN — Especificación del motor (contrato Android + Web)

> Documento de referencia único. La implementación Kotlin (`engine/`) y la implementación
> JavaScript (`web/js/engine/`) deben seguir exactamente estas reglas y constantes.
> Diseño **original**: no procede de Skate-It! (no hay información pública de su algoritmo).

## 1. Cómo se sujeta el teléfono (modelo de control)

* El teléfono se sujeta **en la mano**, plano, pantalla hacia arriba, en **horizontal (landscape)**.
  Nunca se lanza, suelta ni atrapa. Los trucos se disparan con **giros cortos de muñeca** ("flicks")
  de 40–150° y vuelta a la posición inicial.
* El eje largo del teléfono = eje largo de la tabla. La pantalla = la lija (grip).
* El jugador "está detrás" de la tabla: borde cercano al usuario = **heel side** (talones),
  borde lejano = **toe side** (puntas).
* Regular: la **nose** (punta) está a la izquierda de la pantalla. Goofy: a la derecha.

## 2. Marcos de referencia

* **Device frame** (Android/W3C): X derecha, Y arriba, Z sale de la pantalla, en orientación natural (retrato).
* **Screen frame** (s): X a la derecha de la pantalla tal como se ve, Y hacia arriba de la pantalla, Z fuera.
  Conversión desde device según la rotación de la pantalla (`Display.getRotation()` / `screen.orientation.angle`):

| Rotación | s = |
|---|---|
| 0°   | ( d.x,  d.y, d.z) |
| 90°  | (-d.y,  d.x, d.z) |
| 180° | (-d.x, -d.y, d.z) |
| 270° | ( d.y, -d.x, d.z) |

* **Rider axes** (velocidades angulares en rad/s con signo "de skater"), a partir de ω en screen frame,
  con `st = +1` regular y `st = -1` goofy:

| Eje rider | Fórmula | Signo positivo significa |
|---|---|---|
| `flip`  | `-ωs.x`        | dirección **kickflip** (sube el borde de los talones / borde cercano) |
| `shove` | `-st * ωs.z`   | dirección **backside** (la tail va hacia los talones) |
| `pitch` | `st * ωs.y`    | **nose arriba** (pop de ollie) |

  Ajustes de usuario `invertFlip` / `invertShove` multiplican por -1 el eje correspondiente.

## 3. Pipeline

1. Muestreo: giroscopio (rad/s) + acelerómetro (m/s²) ~100–200 Hz (se adapta: se mide la frecuencia real).
2. Calibración (1,5 s quieto): sesgo del giroscopio = media; referencia de orientación; comprobación de
   que hay giroscopio, |a| ≈ 9,81 ± 1,5, desviación típica del giro < 0,08 rad/s; frecuencia ≥ 40 Hz.
3. Fusión: si hay *Game Rotation Vector* se usa; si no, filtro complementario tipo Mahony
   (Kp = 1.0, corrección sólo si | |a| − g | < 15 %). La gravedad estimada permite obtener aceleración lineal.
4. Detección de trucos sobre rider axes (sección 4). 5. Puntuación (sección 6). 6. Animación (sección 7).

## 4. Detector de trucos (máquina de estados)

Constantes por defecto (`DetectorConfig`):

| Constante | Valor | Uso |
|---|---|---|
| startRate | 4.0 rad/s | |ω_rider| que abre ventana (≈230°/s) |
| quietRate | 1.5 rad/s | por debajo = quieto |
| quietTimeMs | 70 | tiempo quieto para cerrar ventana |
| minDurationMs | 60 | ventana más corta válida |
| maxDurationMs | 900 | ventana más larga válida |
| flipMinDeg | 55 | excursión mínima eje flip |
| flipPeakRate | 5.0 rad/s | pico mínimo eje flip |
| doubleFlipDeg | 170 | excursión para "double" |
| shoveMinDeg | 45 | excursión mínima eje shove |
| shovePeakRate | 4.0 rad/s | |
| shove360Deg | 120 | excursión para intención "360" |
| popMinDeg | 20 | ollie/nollie |
| popPeakRate | 3.0 rad/s | |
| impossibleMinDeg | 110 | impossible |
| impossiblePeakRate | 6.0 rad/s | |
| impossibleDominance | 1.3 | ratio pitch ≥ 1.3 × ratios de flip y shove |
| shakeSignChanges | 4 | cambios de signo con |rate|>2 rad/s en un eje → vibración |
| refractoryMs | 250 | tras cerrar ventana no se abre otra |
| rearmQuietMs | 80 | además debe haber 80 ms quietos para re-armar |
| landingQuietMs | 100 | quieto este tiempo tras la vuelta de muñeca = aterrizado |
| landingMaxMs | 700 | tiempo máximo de la fase de aterrizaje |
| minConfidence | 0.5 | por debajo → rechazado |
| freeFallAccel | 3.0 m/s² | |a| por debajo = el móvil está en caída libre (se ha soltado) |
| freeFallMs | 60 | duración mínima de caída libre para anular |

Estados: `ARMED → ACTIVE → (LANDING) → COOLDOWN → ARMED`.

* **ARMED**: si `|ω| ≥ startRate` → evento `Pop` y pasa a ACTIVE.
* **ACTIVE**: por eje se integra el ángulo acumulado `θ(t) = Σ ω·dt` y se guarda la **excursión** =
  valor de θ(t) con mayor módulo (con signo), el pico |ω| por eje y los cambios de signo.
  Se cierra cuando: quieto `quietTimeMs`, **o** todos los ejes activos han pasado su pico (|θ| actual < 85 % de
  la excursión) desde hace ≥ 60 ms, **o** se supera `maxDurationMs`.
* Al cerrar → **clasificación** (sección 5) → evento `Recognized` o `Rejected(reason)`.
* **LANDING** (tras `Recognized`): el "aterrizaje" es **volver la muñeca a la posición inicial y estabilizar**
  (la vuelta de muñeca NO penaliza). Se sigue integrando θ por eje. Termina cuando hay `landingQuietMs`
  quieto o a los `landingMaxMs`.
  `residual = max_ejes_activos |θ_final| / |excursión|`, `residualNorm = clamp(residual/0.8, 0, 1)`,
  `steadiness = asentado ? 1 − clamp((media_reciente|ω| − 0.3)/2.0, 0, 1) : 0.15` (media exponencial α=0.15),
  `landing = clamp(0.6·(1 − residualNorm) + 0.4·steadiness, 0, 1)`. Si `landing < 0.15` → aterrizaje fallido.
  Emite `Landed(result)` con la calidad final. Si durante LANDING se detecta caída libre → `Rejected(FREE_FALL)`.
* **COOLDOWN**: `refractoryMs` y además `rearmQuietMs` seguidos por debajo de quietRate. Evita contar el
  movimiento de vuelta de la muñeca como un truco opuesto.

Motivos de rechazo: `TOO_SHORT`, `TOO_LONG`, `SHAKE`, `WEAK` (ningún eje supera umbral),
`LOW_CONFIDENCE`, `FREE_FALL` (**seguridad**: el móvil se ha soltado/lanzado; el truco se anula y la UI
muestra "¡No sueltes el móvil!"). Sólo `LOW_CONFIDENCE` y `FREE_FALL` son *bail* (penalizan);
`TOO_SHORT`, `TOO_LONG`, `SHAKE` y `WEAK` se ignoran (movimientos accidentales: ni penalizan ni cuentan
como intento).

## 5. Clasificación (definición de cada truco)

Ratios: `rFlip = |exFlip|/flipMinDeg`, `rShove = |exShove|/shoveMinDeg`, `rPitch = |exPitch|/impossibleMinDeg`.
Un eje está activo si su excursión ≥ mínimo **y** su pico ≥ pico mínimo.
`K` = flip > 0, `H` = flip < 0, `BS` = shove > 0, `FS` = shove < 0, `360` = |exShove| ≥ shove360Deg.

| Truco (id) | Condición | Base |
|---|---|---|
| OLLIE | sólo pop, pitch > 0 | 100 |
| NOLLIE | sólo pop, pitch < 0 | 120 |
| SHUVIT (backside pop shove-it) | BS, sin flip, no 360 | 150 |
| FS_SHUVIT | FS, sin flip, no 360 | 175 |
| SHUVIT_360 | BS 360, sin flip | 300 |
| FS_SHUVIT_360 | FS 360, sin flip | 325 |
| KICKFLIP | K, sin shove | 300 |
| HEELFLIP | H, sin shove | 300 |
| DOUBLE_KICKFLIP | K con |exFlip| ≥ 170°, sin shove | 550 |
| DOUBLE_HEELFLIP | H con |exFlip| ≥ 170°, sin shove | 550 |
| VARIAL_KICKFLIP | K + BS (no 360) | 500 |
| TRE_FLIP (360 flip) | K + BS 360 | 750 |
| HARDFLIP | K + FS | 600 |
| VARIAL_HEELFLIP | H + FS (no 360) | 550 |
| LASER_FLIP | H + FS 360 | 800 |
| INWARD_HEELFLIP | H + BS | 550 |
| IMPOSSIBLE | pitch activo (≥110°, pico ≥ 6) y dominante (ratio ≥ 1.3× los otros) | 700 |

Los 8 trucos obligatorios del encargo: Kickflip, Heelflip, Shuvit, Frontside Shuvit, Varial Kickflip,
Hardflip, Laser Flip, Impossible. El resto son extras.

**Confianza**: para cada eje, margen = `ratio − 1` si activo, `1 − ratio` si inactivo (ratio pitch para pop
usa popMinDeg cuando no hay otros ejes). `confidence = 0.5 + 0.5·clamp(minMargin / 0.5, 0, 1)` y se
multiplica por 0.8 si hay cambios de signo ≥ 2 en algún eje activo. Si `< minConfidence` → `LOW_CONFIDENCE`.

**Calidad de ejecución** `q ∈ [0,1]`:
* `clarity = 1 − clamp(Σratios inactivos / Σratios activos, 0, 1)`
* `commitment = clamp(0.4 + 0.6·(mediaRatiosActivos − 1), 0, 1)`
* `snap = clamp(picoEjePrincipal / (2·picoMínimo), 0, 1)`
* provisional `q0 = 0.35·clarity + 0.35·commitment + 0.30·snap`
* final `q = 0.75·q0 + 0.25·landing`
* Etiquetas: `< 0.40` Sloppy · `< 0.70` Clean · `< 0.88` Smooth · `≥ 0.88` Perfect.

## 6. Puntuación (fórmula propia)

* `trickPoints = round(base × (0.5 + q) × freshness × (perfect ? 1.10 : 1.0))`
* `freshness = max(0.25, 0.75^k)` con `k` = veces que ese truco aparece en los últimos 5 trucos aterrizados.
* Combo: trucos encadenados con menos de **2500 ms** entre aterrizajes.
  `comboMult = min(8, 1 + 0.5·(n − 1) + 0.25·(únicos − 1))`.
* Al expirar la ventana de combo: se suma `Σ trickPoints × comboMult` al total (combo "banked").
* **Bail** (`LOW_CONFIDENCE`, `FREE_FALL` o aterrizaje fallido): el combo pierde el multiplicador
  (se suma sólo Σ) y penalización de **−100** (el total nunca baja de 0).
* Intentos = trucos aterrizados + bails. Precisión = aterrizados / intentos.
* Bonus "nuevo truco en la sesión": +50 la primera vez que se aterriza cada truco en la sesión.
* Récords: mejor puntuación de sesión, mejor combo, mejor truco individual.

## 7. Animación de la tabla (BoardAnimator)

Marco del mundo 3D: X derecha, Y arriba, Z hacia el espectador. Malla de la tabla con nose en +X, lija en +Y.
`q_total = q_tilt · q_trick · q_base`. `q_base`: regular = 180° sobre Y (nose a la izquierda), goofy = 0.
Rotaciones del truco sobre ejes del mundo con `s = −1` regular, `+1` goofy:
flip sobre X por `−φ`, shove sobre Y por `s·ψ`, pitch sobre Z por `s·θ`; `q_trick = q_shove · q_pitch · q_flip`.
* Pop → salto inmediato (parábola, 700 ms, altura 0.9 unidades), morro arriba 14°.
* Recognized → rotaciones hasta φ = 360°·flips, ψ = 180°/360°, θ = 360° (impossible) con easing.
* Rejected → wobble y aterrizaje torcido (bail).
* Inclinación en vivo: rotación relativa a la calibración, convertida a mundo con `w = (s.x, s.z, −s.y)`,
  escalada por sensibilidad (0.5–2.0) y limitada a 35°; suavizado exponencial (τ ≈ 60 ms).
  Durante un truco la inclinación en vivo se congela y vuelve a nivel.

## 8. Modos

* **Libre**: sin objetivos. **Entrenamiento**: un truco objetivo, telemetría por eje, simulación o sensores.
* **S.K.A.T.E.** (2 jugadores, mismo móvil): el que *marca* intenta un truco; si lo aterriza, el rival debe
  igualarlo (mismo id, aterrizaje limpio). Si falla, recibe letra. Si quien marca falla, el turno de marcar pasa
  al rival. Opción "última letra con 2 intentos". Pierde quien complete S-K-A-T-E. Historial de turnos.
* **Desafíos**: objetivos (puntos en tiempo, truco concreto N veces, secuencia, combo de N, perfectos, todos los
  trucos obligatorios, superar récord). Recompensa XP y desbloqueos.

## 9. Progresión

* XP de sesión = `score/20 + 5·trucosAterrizados` (÷4 si la sesión es simulada) `+ recompensas de desafíos`.
* Las sesiones **simuladas** nunca cuentan para récords.
* XP acumulada para alcanzar nivel n+1: `250·n·(n+1)/2` (nivel 1→2: 250, 2→3: 750, 3→4: 1500…).
* Precisión de reconocimiento = trucos aterrizados / intentos (pops).
