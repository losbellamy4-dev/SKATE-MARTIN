# RESEARCH — "Skate-It!" (iOS) y base técnica Android + Web

> Documento del agente de investigación. Fecha de consulta de todas las fuentes: **2026-12-03**.
> Leyenda de estado: **VERIFICADO** (con fuente), **HIPÓTESIS** (inferido, se explica por qué), **DESCONOCIDO**.
> Los números entre corchetes `[n]` remiten a la sección 9 (Fuentes).
> No se descargó ni descompiló la app; no se copiaron imágenes. Las citas textuales son breves y van atribuidas.
> **Ojo:** "Skate-It!" (id6835616314, 2026) **no es** "Skate It" de Electronic Arts (2008–2010, Wii/DS/iOS). Todo lo que salió sobre EA en las búsquedas se descartó.

---

## 1. Resumen ejecutivo

- **La mecánica central de Skate-It! es lanzar el iPhone al aire, dejar que gire y atraparlo.** La ficha dice "Toss your phone into the air, let it spin, and catch it." [2], y la web de soporte añade que el truco cuenta si el teléfono se atrapa "screen-up again" [3]. Recomiendan practicar "over a bed or sofa" [1][2][3]. VERIFICADO.
- **Nuestra versión no copiará eso.** El teléfono nunca se lanza, nunca se suelta y nunca hay que atraparlo. Solo usamos giros de muñeca pequeños y controlados, siempre con el teléfono en la mano (ver §6). Además del riesgo físico, hay un riesgo con las tiendas. Apple rechazó en 2014 un juego parecido ("Gyro Skate") por el peligro de dañar el dispositivo [7]. Sus directrices actuales piden no animar a usar el dispositivo de una forma que arriesgue daño físico (1.4.5) ni daño al propio dispositivo (2.4.2) [8].
- **Trucos citados públicamente:** Kickflip, Heelflip, Shuvit, FS Shuvit, Varial Kickflip, Hardflip, Laser Flip, Impossible y Dolphin, "and more" [1][2]. Las notas de la v1.1 añaden 360 Hardflip, Dragon Flip, Triple Kickflip y Double Varial Heelflip [1][2]. Girar 2 o 3 veces da "Double" o "Triple". VERIFICADO.
- **Puntuación:** un multiplicador de combo sube con trucos seguidos y un FAIL lo reinicia. Los trucos difíciles valen más y repetir el mismo vale menos [1][2]. VERIFICADO. Las fórmulas exactas son DESCONOCIDAS.
- **Resto de funciones:** vibración en cada atrapada, tutor (un gato llamado "WCAT"), postura regular/goofy, mano izquierda/derecha, INDEX de trucos con estadísticas y logros. También tiene modo S.K.A.T.E. contra la CPU (v1.1) y S.K.A.T.E. a 2 jugadores en un solo teléfono (v1.2), además de skins desbloqueables [1][2]. VERIFICADO.
- **Ficha:** gratis, sin compras integradas listadas, 12 MB, solo iPhone, iOS 18.0+, solo en inglés, 9+, categoría Deportes. La v1.0 salió el 18 nov (año 2026 por inferencia) y la v1.2 hacia el 28 nov 2026. Valoración: 4,7/5 con 66 votos en EE. UU. y 5,0/5 con 9 votos en España (a 2026-12-03) [1][2].
- **Reconocimiento:** la política de privacidad dice que lee **giroscopio y acelerómetro**, procesa en el propio dispositivo en tiempo real y no usa red, cuentas, analítica ni SDKs de terceros [4]. La web dice que el teléfono "has to spin faster than a hand turns it" [3]. Que use CoreMotion es HIPÓTESIS (es la API pública de iOS para esos sensores). Que use ML es DESCONOCIDO.
- **Técnica Android:** usar `TYPE_GYROSCOPE` y `TYPE_GAME_ROTATION_VECTOR` (fusión sin magnetómetro, que Google recomienda para juegos) más `TYPE_GRAVITY`/`TYPE_ACCELEROMETER`. Con targetSdk 31+ el muestreo vía `registerListener` está limitado a **200 Hz** salvo que se declare `HIGH_SAMPLING_RATE_SENSORS`. Basta con 100–200 Hz, así que no hace falta pedir ese permiso [11][12][13].
- **Técnica Web:** `devicemotion` da `rotationRate` en **grados/s** y aceleraciones en m/s². Exige HTTPS. En iOS (y según MDN BCD, también Chrome 152+) hay que llamar a `DeviceMotionEvent.requestPermission()` desde un toque del usuario [19][22][27]. La Vibration API **no existe en Safari/iOS** y en Firefox Android está desactivada [27]. Screen Wake Lock está disponible en Chrome 84+, Firefox 126+ y Safari 16.4+ [26][27].
- **Datos que nos faltan de la app:** algoritmo, umbrales, lista completa y número de trucos, valores de puntos, contenido de las capturas, cuentas en redes sociales y descargas (ver §5).

---

## 2. Ficha de la app

| Campo | Valor | Estado | Fuente |
|---|---|---|---|
| Nombre | Skate-It! | VERIFICADO | [1][2] |
| Lema / subtítulo | "Your phone is the skateboard" (aparece como lema en la ficha de EE. UU., en la página del desarrollador y en la web) | VERIFICADO | [2][3][5] |
| ID App Store | 6835616314 | VERIFICADO | [1][2] |
| Desarrollador / vendedor | Roman Shkredov. La ficha de España indica que no se ha identificado como comerciante en la UE. Solo tiene esta app publicada. | VERIFICADO | [1][2][5] |
| Web de soporte | `dmitriishkredov-commits.github.io/skate-it-site/` (GitHub Pages). El repositorio público "skate-it-site" se describe como soporte y privacidad de la app. | VERIFICADO | [3][6] |
| Relación entre el usuario de GitHub y el nombre del desarrollador | Sin datos; no se especula | DESCONOCIDO | — |
| Contacto | Issues de GitHub (no figura ningún email) | VERIFICADO | [3][4] |
| Precio | Gratis | VERIFICADO | [1][2] |
| Compras integradas | No aparece ninguna en la ficha | VERIFICADO (a la fecha) | [1][2] |
| Publicidad / analítica | Ninguna según la política de privacidad | VERIFICADO (declarado por el desarrollador) | [4] |
| Categoría | Deportes / Sports | VERIFICADO | [1][2] |
| Ranking | EE. UU.: n.º 14 en Sports (gratis). España: la extracción automática devolvió "n.º 1 en Recreativos", dato incoherente con la categoría y no re-verificado | EE. UU. VERIFICADO (foto del día); España HIPÓTESIS / no fiable | [2][1] |
| Plataformas | Solo iPhone. También Mac con chip M1 o posterior y macOS 15+ ("Diseñada para iPhone, no verificada para macOS") | VERIFICADO | [1][2] |
| Requisito de iOS | iOS 18.0 o posterior | VERIFICADO | [1][2] |
| Tamaño | 12 MB | VERIFICADO | [1][2] |
| Idiomas | Inglés | VERIFICADO | [1][2] |
| Clasificación por edad | 9+ (infrecuente: blasfemias o humor vulgar) | VERIFICADO | [1][2] |
| Fecha de lanzamiento | v1.0 del 18 nov. La ficha no muestra el año. Se infiere **2026** por el "© 2026" de la ficha y porque la política de privacidad está fechada el 16 nov 2026 | Día y mes VERIFICADOS; año HIPÓTESIS (muy probable) | [1][2][4] |
| Historial de versiones | 1.0 (18 nov), 1.1 (23 nov), 1.2 ("hace 5 días" a 3 dic, es decir, hacia el 28 nov) | VERIFICADO (fecha de la 1.2 aproximada) | [1][2] |
| Valoraciones | EE. UU.: 4,7/5 con 66 valoraciones. España: 5,0/5 con 9 valoraciones | VERIFICADO (foto del 2026-12-03) | [2][1] |
| Etiqueta de privacidad | "Datos no recopilados" (declarado por el desarrollador; Apple no lo verifica) | VERIFICADO | [1][2] |
| Sensores usados | Giroscopio y acelerómetro, con procesamiento en el dispositivo y en tiempo real, sin enviar datos | VERIFICADO | [4] |
| Red | "No internet connection" según la política. Todo se guarda en local y se borra al desinstalar | VERIFICADO | [3][4] |
| Framework de iOS | CoreMotion. No lo nombran, pero es la vía pública de iOS para leer giroscopio y acelerómetro | HIPÓTESIS | [4] (inferencia) |
| Uso de machine learning | No se menciona en ninguna parte | DESCONOCIDO | [3][4] |
| Accesibilidad | El desarrollador no ha indicado ninguna función de accesibilidad | VERIFICADO | [1][2] |
| Versión Android | No se encontró ninguna | DESCONOCIDO (no encontrada) | búsquedas §9 |
| Descargas / ingresos | Sin datos públicos | DESCONOCIDO | — |
| Redes sociales / vídeos | Una reseña de EE. UU. dice que descubrió la app en Instagram. No se encontró ninguna cuenta oficial ni vídeos indexados | Mención en reseña VERIFICADA; cuenta oficial DESCONOCIDA | [2] |
| Capturas de pantalla | Hay imágenes, pero sin texto legible en la extracción. No se analizaron ni se copiaron | DESCONOCIDO | [1][2] |

---

## 3. Funciones y mecánicas observadas

| Función / mecánica | Detalle observado | Estado | Fuente |
|---|---|---|---|
| **Cómo se usa el teléfono** | Se lanza el teléfono al aire, se deja girar y se atrapa ("Toss your phone into the air, let it spin, and catch it."). **Requiere lanzar y atrapar el teléfono.** | VERIFICADO | [1][2] |
| Postura de partida | Se sujeta plano, pantalla arriba, se lanza para que gire y se atrapa | VERIFICADO | [3] |
| Condición de truco válido | Cuenta cuando se atrapa "screen-up again" | VERIFICADO | [3] |
| Umbral de giro | Tiene que girar "faster than a hand turns it" | VERIFICADO | [3] |
| Interpretación del umbral | Probable umbral de velocidad angular que separa el giro libre en el aire del giro con la mano | HIPÓTESIS (deducido de la frase anterior) | [3] |
| Consejo de seguridad | Practicar sobre una cama o un sofá con lanzamientos pequeños y bajos hasta atrapar limpio | VERIFICADO | [1][2][3] |
| Double / Triple | Girar dos veces es "Double" y tres veces "Triple" | VERIFICADO | [1][2] |
| Multiplicador de combo | Sube con trucos encadenados y un FAIL lo reinicia | VERIFICADO | [1][2] |
| Puntos por dificultad | Los trucos más difíciles valen más | VERIFICADO | [1][2] |
| Penalización por repetir | Repetir el mismo truco puntúa menos | VERIFICADO | [1][2] |
| Valores numéricos (puntos, multiplicador, decaimiento) | No publicados | DESCONOCIDO | — |
| Definición exacta de FAIL | Probablemente: atrapar con la pantalla abajo o sin giro suficiente | HIPÓTESIS (deducido de [3]) | [3] |
| Hápticos | Vibración en cada atrapada ("Haptic feedback on every catch") | VERIFICADO | [1][2] |
| Tutorial | Un gato llamado WCAT guía los primeros trucos. Desde la v1.2 guía también el menú y la primera partida, y comenta según la puntuación cuando sales | VERIFICADO | [1][2] |
| Postura y lateralidad | Regular o goofy; mano izquierda o derecha | VERIFICADO | [1][2] |
| INDEX y estadísticas | Índice de trucos descubiertos más estadísticas del jugador | VERIFICADO | [1][2] |
| Logros (v1.2) | Logros dentro del INDEX. Clavar un truco 100 veces desbloquea una skin (de "juice box") | VERIFICADO | [1][2] |
| Desbloqueables / skins | Skins de teléfono y tablas. Ganar a WCAT presta su skin de teléfono durante 24 h. En 2 jugadores se elige skin | VERIFICADO | [1][2] |
| Modo S.K.A.T.E. contra la CPU (v1.1) | Play → S.K.A.T.E. → Offline. Los trucos de WCAT se endurecen con el tiempo | VERIFICADO | [1][2] |
| S.K.A.T.E. local a 2 jugadores (v1.2) | En un solo teléfono, pasándolo de mano en mano. Se introducen nombres, se eligen skins y un "flip" inicial decide quién empieza | VERIFICADO | [1][2] |
| Repetición visual ("replay board") | La v1.1 dice que el tablero de repetición "follows the phone faster" | VERIFICADO (mención) | [1][2] |
| Naturaleza del replay | Probablemente una tabla 3D que reproduce la orientación medida del teléfono | HIPÓTESIS | [1][2] |
| Protección contra salidas accidentales (v1.2) | Salir de la app requiere dos deslizamientos, pero solo durante la partida | VERIFICADO | [1] |
| Juego online / rankings | No aparecen en la ficha. Los usuarios piden rankings, PvP online, modo práctica, sistema de vidas, récords personales y personalización (ejes, ruedas, lija) | Ausencia HIPÓTESIS (la ficha no lo menciona); peticiones VERIFICADAS | [1][2] |
| Monetización | Gratis, sin compras integradas listadas, sin anuncios | VERIFICADO (a la fecha) | [1][2][4] |
| Algoritmo de reconocimiento | Lo único público: usa giroscopio y acelerómetro en local [4], exige giro más rápido que una mano y atrapar pantalla arriba [3] | Parcial VERIFICADO; el resto DESCONOCIDO | [3][4] |

**Precedentes útiles (no son la app objetivo):**
- **Gyro Skate** (2014, Alemania). También consistía en lanzar el teléfono, con giroscopio y 32 trucos en 4 fases. Apple lo rechazó por riesgo de dañar el dispositivo y salió en Android. Mostraba un aviso para jugar sobre una superficie acolchada y, según TechCrunch, no funcionaba en todos los Android [7]. Algunas fuentes dicen que luego llegó a iOS a 1,99 $, pero son contradictorias y no se verificó.
- **SK8MOD** (iOS) es otra idea: el iPhone montado como mando físico para juegos de skate de consola [10].

---

## 4. Lista de trucos

| Truco | Dónde aparece | Estado | Notas |
|---|---|---|---|
| Kickflip | Descripción | VERIFICADO | [1][2] |
| Heelflip | Descripción | VERIFICADO | [1][2] |
| Shuvit (Pop Shove-it) | Descripción | VERIFICADO | [1][2] |
| FS Shuvit (Frontside Shuvit) | Descripción | VERIFICADO | [1][2] |
| Varial Kickflip | Descripción | VERIFICADO | [1][2] |
| Hardflip | Descripción | VERIFICADO | [1][2] |
| Laser Flip | Descripción | VERIFICADO | [1][2] |
| Impossible | Descripción y v1.1 (mejor detección) | VERIFICADO | [1][2] |
| Dolphin / Dolphin Flip | Descripción y v1.1 | VERIFICADO | [1][2] |
| 360 Hardflip | v1.1 | VERIFICADO | [1][2] |
| Dragon Flip | v1.1 | VERIFICADO | [1][2] |
| Triple Kickflip | v1.1 | VERIFICADO | [1][2] |
| Double Varial Heelflip | v1.1 | VERIFICADO | [1][2] |
| Variantes Double / Triple de cualquier truco | Regla general: 2 o 3 vueltas | VERIFICADO | [1][2] |
| Varial Heelflip (simple) | Se deduce de que existe "Double Varial Heelflip" | HIPÓTESIS | [1][2] |
| 360 Flip / Tre Flip, Inward Heelflip, BS/360 Shuvit, Ollie… | No se nombran; la ficha dice "and more" | DESCONOCIDO | [1][2] |
| Número total de trucos | No publicado | DESCONOCIDO | — |
| Puntos por truco | No publicados | DESCONOCIDO | — |

> Los nombres de trucos son vocabulario genérico del skate y no algo propio de esta app. Que no tengan protección es HIPÓTESIS, no opinión legal. Gyro Skate (2014) tenía 32 trucos [7].

---

## 5. Qué NO sabemos

1. El **algoritmo** de reconocimiento: umbrales, frecuencia de muestreo, si usa CoreMotion "deviceMotion" fusionado o datos crudos, y si usa ML o plantillas.
2. Cómo distingue internamente Kickflip de Heelflip, Hardflip de Varial, etc. (ejes, signos, ratios).
3. La **lista completa** y el número total de trucos ("and more").
4. Los **valores de puntuación**: puntos base por truco, fórmula del multiplicador, decaimiento por repetición y criterios exactos de FAIL.
5. Si existe algún modo **sin lanzar el teléfono**. No hay ninguna pista; todo indica que lanzar es la mecánica central.
6. Si la app muestra **avisos de seguridad** dentro del juego, más allá del consejo de la ficha y la web.
7. El **contenido** de las capturas de pantalla y de cualquier vídeo de demostración (no se encontró ninguno indexado).
8. Las **cuentas oficiales** en Instagram, TikTok o YouTube y su alcance. Solo una reseña menciona Instagram.
9. Descargas, ingresos y planes de futuro (online, PvP, Android, idiomas).
10. El **año** exacto de lanzamiento: 2026 se infiere con mucha probabilidad, pero no se ve directamente.
11. Qué es exactamente el "replay board" y cómo se adapta la dificultad de WCAT.
12. Cómo se relacionan la cuenta de GitHub de soporte y el nombre del vendedor (no investigado a propósito).
13. Si hay hilos de Reddit, foros o prensa sobre esta app. Las búsquedas no devolvieron nada que no fuera el "Skate It" de EA. TikTok e Instagram no se consultaron directamente (suelen exigir sesión).

---

## 6. Implicaciones de diseño para nuestra versión original

### 6.1 Regla de seguridad (no negociable)

> **REGLA S-1: el teléfono nunca se lanza, nunca se suelta y nunca hay que atraparlo.** Todos los trucos se hacen con **movimientos de muñeca pequeños y controlados**, sujetando el teléfono con firmeza (una o dos manos). Ningún texto, tutorial, logro ni puntuación puede sugerir lanzar el teléfono.

Cómo se aplica (propuesta):
- **El gesto representa el truco, no lo replica.** Un giro corto de muñeca (decenas de grados) con un pico de velocidad angular claro equivale a un kickflip completo. La animación de la tabla muestra los 360°, pero el teléfono nunca necesita dar una vuelta entera. Es justo lo contrario de Skate-It!, que exige giro libre "faster than a hand turns it" [3].
- **Detector de lanzamiento o caída libre.** Si la magnitud de `accelerationIncludingGravity` (Web) o de `TYPE_ACCELEROMETER` (Android) se acerca a 0 durante más de unos ~80–100 ms, el teléfono no está sujeto. En caída libre el acelerómetro marca ~0 [12][19]. En ese caso se **anula el truco, no puntúa, se pausa y se muestra un aviso de seguridad**. Un lanzamiento nunca debe dar recompensa. Los umbrales son HIPÓTESIS y hay que calibrarlos.
- **"Mantén para patinar" (hombre muerto).** El pulgar debe estar tocando la pantalla durante la partida; si se suelta, el juego se pausa. Así se refuerza que el teléfono esté agarrado. Debe poder desactivarse por accesibilidad con una alternativa.
- **Textos y onboarding.** Indicar "sujeta firme, gira solo la muñeca", recomendar una correa de muñeca, jugar quieto (sentado o de pie) y lejos de escaleras o tráfico, y no jugar caminando ni sobre un skate real.
- **Intensidad configurable.** Ofrecer un modo suave con umbrales más bajos y entrada alternativa (botones o toques). La especificación W3C pide medios de entrada alternativos para quien no pueda hacer los gestos [19].
- **Tiendas.** Apple 1.4.5 / 2.4.2 [8] y el precedente de Gyro Skate [7] hacen que el diseño sin lanzamiento sea también la opción segura frente a revisión. **No se verificó en esta sesión la política equivalente de Google Play**; queda como tarea pendiente.

### 6.2 Originalidad (no copiar)
- No usar el nombre "Skate-It", el gato "WCAT", la skin "juice box", ni textos, capturas o iconos de la app. Nuestra mascota, nuestros textos y nuestro arte serán propios.
- Sí son convenciones genéricas del género que podemos implementar a nuestra manera:
  - postura regular/goofy y lateralidad;
  - combo con multiplicador y penalización por repetir;
  - vibración al aterrizar;
  - colección de trucos con estadísticas;
  - modo "S.K.A.T.E.", un formato tradicional del skate callejero (con reglas y UX propias).
- Oportunidades señaladas por usuarios de Skate-It! [2]: modo práctica o tutorial por truco, sistema de vidas, récords personales, rankings y personalización (ejes, ruedas, lija).

### 6.3 Mapeo de gestos propuesto (HIPÓTESIS de diseño, a validar con datos)

Teléfono en vertical, pantalla arriba y plano "como una tabla". El borde superior del teléfono hace de nose. Los ejes son los del dispositivo (iguales en Android y Web, §7–8):

| Gesto de muñeca (ida y vuelta corta) | Eje del dispositivo | Truco base |
|---|---|---|
| Roll rápido hacia un lado | Y (eje largo) | Kickflip; Heelflip en sentido contrario (el signo depende de regular/goofy y de la mano) |
| Giro en el plano de la pantalla | Z (normal a la pantalla) | Shuvit (BS) / FS Shuvit según el sentido |
| Cabeceo rápido (nose arriba o abajo) | X (eje corto) | Ollie/pop; trucos "end over end" tipo Impossible o Dolphin |
| Roll + giro en Z simultáneos | Y + Z | Varial Kickflip/Heelflip; Laser Flip (heel + FS 360); 360 Flip |
| Roll + cabeceo | Y + X | Hardflip |
| Repetir el roll dentro de una ventana corta o aumentar el pico de velocidad | — | Double / Triple, **sin** dar vueltas físicas completas |

- **Aterrizaje (LANDED):** tras el gesto, el vector gravedad vuelve a la "pose tabla" (pantalla arriba) dentro de una tolerancia (por ejemplo 25–35°) y la velocidad angular se estabiliza. Si no, es FAIL.
- **El reconocedor trabaja en el marco del dispositivo.** La rotación de la pantalla no afecta al reconocimiento, solo hay que reorientar la UI. Bloquear el juego en vertical simplifica todo.

### 6.4 Canal de detección propuesto (común a Android y Web)
1. **Muestreo:** 100 Hz por defecto, 200 Hz como máximo. No hace falta `HIGH_SAMPLING_RATE_SENSORS` [11]. Usar las marcas de tiempo de cada muestra; nunca suponer un intervalo fijo.
2. **Calibración:** capturar la pose neutra ("coloca el teléfono como una tabla y toca") y estimar el sesgo del giroscopio con el teléfono quieto durante ~1 s.
3. **Segmentación por energía con histéresis:**
   - El gesto empieza cuando |ω| supera T_on durante 2–3 muestras.
   - Termina cuando |ω| baja de T_off (T_off < T_on) durante ~80–120 ms, o al llegar a una duración máxima de ~600–800 ms.
4. **Integración por eje:** calcular θ_x, θ_y, θ_z = ∫ω dt (trapecios con las marcas de tiempo) junto con picos y signos. Si se mezclan ejes, mejor integrar el cuaternión respecto a la pose inicial (§7.4).
5. **Clasificación por reglas:** eje dominante, signo, ratios entre ejes y umbrales de ángulo y pico. Se pueden añadir plantillas o DTW más adelante.
6. **Periodo refractario:** ~250–400 ms tras cada truco, para que el lóbulo de "vuelta" de la muñeca no cuente como un truco opuesto.
7. **Seguridad:** detector de caída libre (§6.1) y límite superior de |ω| como comprobación de cordura.
8. **Modo grabación (debug):** exportar trazas CSV para ajustar umbrales con varias personas y dispositivos.

Todos los números de esta sección son puntos de partida (HIPÓTESIS), no valores verificados.

---

## 7. Investigación técnica Android

### 7.1 Marco de coordenadas
- **Ejes:** X a la derecha, Y hacia arriba y Z saliendo de la pantalla, con el dispositivo en su orientación natural. **Los ejes no cambian cuando rota la pantalla.** Además, la orientación natural puede ser horizontal (muchas tablets) [11]. VERIFICADO.
- **Mapear a la pantalla:** para llevar datos de sensor a la pantalla hay que usar `Display.getRotation()` + `SensorManager.remapCoordinateSystem()`, "incluso si el manifiesto fija portrait" [11]. Para nuestro reconocedor (marco del dispositivo) no hace falta remapear; solo para la UI o el render.
- **Giroscopio:** devuelve rad/s y el giro es positivo en sentido antihorario (regla de la mano derecha). Es distinto del "roll" del antiguo sensor de orientación [12].

### 7.2 Tipos de sensor relevantes ([11][12][13])

| Sensor | Qué da | Notas para el juego |
|---|---|---|
| `TYPE_GYROSCOPE` | Velocidad angular en rad/s (x, y, z). Siempre es hardware | Fuente principal para detectar trucos. Existen variantes `_UNCALIBRATED` con la deriva estimada, útiles si hacemos fusión propia |
| `TYPE_ACCELEROMETER` | m/s² **incluida** la gravedad | Gasta unas 10 veces menos que otros sensores de movimiento. En caída libre su magnitud es ≈ 0, lo que sirve para el detector de lanzamiento |
| `TYPE_LINEAR_ACCELERATION` | m/s² **sin** gravedad (software o hardware) | Útil para "pop". Tiene un offset que conviene calibrar |
| `TYPE_GRAVITY` | Vector gravedad en m/s² | Indica si la "tabla" está pantalla arriba (aterrizaje) |
| `TYPE_ROTATION_VECTOR` | Orientación absoluta (componentes de cuaternión x·sin(θ/2)…). La Y del mundo apunta al norte magnético | Usa magnetómetro, así que es sensible a interferencias magnéticas |
| `TYPE_GAME_ROTATION_VECTOR` | Igual pero **sin magnetómetro**. La Y no apunta al norte y puede derivar como el giroscopio en Z | La documentación dice que las rotaciones relativas son más precisas y no les afectan los cambios magnéticos: "Use this sensor in a game if you do not care about where north is" [13]. **Recomendado** para la pose de la tabla |

- Los sensores fusionados de AOSP (gravedad, aceleración lineal, vector de rotación) **dependen del giroscopio**. Sin giroscopio no aparecen [12].

### 7.3 Muestreo, límites y batching
- **Constantes:** `SENSOR_DELAY_NORMAL` = 200.000 µs, `SENSOR_DELAY_UI` = 60.000 µs, `SENSOR_DELAY_GAME` = 20.000 µs (~50 Hz) y `SENSOR_DELAY_FASTEST` = 0 µs. También se puede pasar el periodo en µs directamente [11][14].
- **El periodo es solo una sugerencia:** "Events may be received faster or slower… Usually events are received faster" [14]. La frecuencia real se mide con `event.timestamp` (ns). Para cambiar el periodo hay que desregistrar y volver a registrar [11].
- **Android 12+ (targetSdk ≥ 31):**
  - `registerListener()` queda **limitado a 200 Hz** en acelerómetro, giroscopio y magnetómetro.
  - `SensorDirectChannel` queda limitado a `RATE_NORMAL` (~50 Hz).
  - Para ir más rápido hay que declarar `android.permission.HIGH_SAMPLING_RATE_SENSORS`; si no, según la documentación, salta `SecurityException`.
  - Si el usuario apaga el acceso al micrófono desde los toggles del sistema, el límite se aplica **siempre**, con o sin permiso [11].
  - **Recomendación:** pedir 10.000 µs (100 Hz) o 5.000 µs (200 Hz) explícitamente en vez de `FASTEST` y no declarar el permiso.
- **Batching:** `registerListener(listener, sensor, samplingPeriodUs, maxReportLatencyUs)` (API 19) acumula eventos en el FIFO del hardware y ahorra energía a cambio de latencia. Con `maxReportLatencyUs = 0` no hay batching. `flush()` vacía el FIFO [14]. **Durante la partida, latencia 0.**
- **Segundo plano:** desde Android 9, las apps en segundo plano no reciben eventos de sensores continuos como acelerómetro o giroscopio [11].

### 7.4 Matrices y orientación
- `SensorManager.getRotationMatrixFromVector(R, rotationVector)` convierte el vector de rotación en una matriz 3×3 o 4×4 [14].
- `remapCoordinateSystem(inR, X, Y, outR)`: el ejemplo oficial para `Surface.ROTATION_90` es `(AXIS_Y, AXIS_MINUS_X)`. `inR` y `outR` no pueden ser el mismo array. Si la matriz se usa solo para renderizar, puede que no haga falta remapear [14].
- `getOrientation(R, values)` devuelve azimut, pitch y roll en radianes (rangos ±π, ±π/2, ±π). No conviene para trucos por los problemas cerca de ±90°; mejor cuaterniones o velocidades angulares.
- La documentación incluye un ejemplo para **integrar el giroscopio** (constante `NS2S`, umbral `EPSILON`, delta de rotación por eje-ángulo convertido a cuaternión). Avisa de que el ruido y la deriva se corrigen con gravedad o acelerómetro [12].

### 7.5 Disponibilidad, batería y buenas prácticas ([11])
- **Comprobar sensores:** `getDefaultSensor(TYPE_X)` devuelve `null` si no existe. En el manifiesto se declara `<uses-feature android:name="android.hardware.sensor.gyroscope" android:required="true|false"/>` para filtrar en Google Play. Si es opcional, se pone `required="false"` y se desactivan funciones en tiempo de ejecución.
  - **Propuesta:** el giroscopio debe ser obligatorio para el modo completo. Si falta, mostrar un aviso y, como mucho, un modo reducido solo con acelerómetro (HIPÓTESIS).
- **Batería:** `unregisterListener` en `onPause()`. El sistema no apaga los sensores al apagarse la pantalla y dejarlos activos "can drain the battery in just a few hours".
- **No bloquear** `onSensorChanged`: copiar las muestras a un buffer circular y procesarlas en el bucle del juego.
- Elegir el periodo más largo que cumpla la necesidad. No usar los tipos obsoletos (`TYPE_ORIENTATION`).
- **Mantener la pantalla encendida:** `FLAG_KEEP_SCREEN_ON` (API conocida, **no consultada en esta sesión**).

### 7.6 Hápticos ([15][16])
- **`View.performHapticFeedback(HapticFeedbackConstants.X)`:** no requiere permisos, respeta el ajuste de "Touch feedback" del usuario y no necesita alternativa de respaldo. Solo hay que comprobar el nivel de API de cada constante (por ejemplo `CONFIRM` y `REJECT` existen desde API 30, según la referencia de la clase [17], no re-verificado en detalle).
- **`VibrationEffect` predefinidos** (`EFFECT_CLICK`, `EFFECT_TICK`, `EFFECT_DOUBLE_CLICK`, `EFFECT_HEAVY_CLICK`): Android 10+, requieren el permiso `VIBRATE` y tienen respaldo automático de la plataforma.
- **`VibrationEffect.Composition` con primitivas:** Android 11+, sin respaldo automático. Hay que comprobar `areAllPrimitivesSupported` (fiable desde API 31).
- **`VibrationEffect.Builder`:** desde Android 16 (26Q4) es la API preferida, con presets, envolventes y respaldo automático.
- Evitar las vibraciones on/off "buzzy". Comprobar `hasAmplitudeControl()` y `hasVibrator()`.
- **Propuesta:** "tick" al despegar, "click/heavy click" al aterrizar y "reject" en FAIL.

---

## 8. Investigación técnica Web

### 8.1 `DeviceMotionEvent` ([19][20][21])
- **`acceleration`:** m/s² sin gravedad; puede ser `null`.
- **`accelerationIncludingGravity`:** m/s². Plano y en reposo da ≈ (0, 0, 9,8); en caída libre ≈ 0.
- **`rotationRate`:** **grados/s**; es `null` sin giroscopio.
  - La especificación (CRD del 18 nov 2026, normativa) define `alpha` como el eje **X**, `beta` como **Y** y `gamma` como **Z**. MDN dice lo mismo.
  - ⚠️ Un ejemplo no normativo de la propia especificación (el del coche en curva) parece usar la convención antigua.
  - MDN advierte que Firefox y Chrome "do not handle the coordinates the same way".
  - **Hay que verificar ejes y signos empíricamente en cada navegador** con una pantalla de depuración. Android expresa el giroscopio en **rad/s** y la Web en **deg/s**.
- **`interval`:** en milisegundos y constante.
- **Marco:** igual que Android (x a la derecha, y hacia arriba, z fuera de la pantalla). **No cambia con la orientación de la pantalla** y no coincide con el sistema de coordenadas CSS [19].
- **Privacidad:** precisión limitada a 0,1 °/s y 0,1 m/s². Los eventos solo se disparan con el documento **visible**. La especificación aún no fija un tope de frecuencia (depende de la implementación) [19].
- **Soporte (MDN BCD):** Chrome 31, Firefox 6, Safari iOS 4.2 y Safari macOS 17 [27].

### 8.2 `DeviceOrientationEvent` ([19])
- `alpha`, `beta` y `gamma` son ángulos de Tait-Bryan intrínsecos Z-X'-Y'' en grados.
- `deviceorientationabsolute` necesita además magnetómetro; para un juego basta la orientación relativa.
- Por el bloqueo de cardán cerca de beta = ±90°, conviene usar `rotationRate` o cuaterniones para los trucos.

### 8.3 Permiso explícito: `requestPermission()` ([19][22][27][28])
- **Métodos:** `DeviceMotionEvent.requestPermission()` y `DeviceOrientationEvent.requestPermission(absolute)` devuelven una promesa con "granted" o "denied".
- **Activación del usuario:** requieren activación transitoria (un toque o clic). Sin ella, y con el estado en "prompt", la promesa se rechaza con `NotAllowedError`. Con el documento inactivo se rechaza con `InvalidStateError`.
- **iOS:** llegó con Safari 13 / iOS 13 según las notas de versión de Apple y el blog de WebKit [28]. MDN BCD marca `safari_ios` 14.5; es una discrepancia de datos.
- **Chrome:** según BCD, Chrome también expone el método desde la **versión 152** [27].
- **Patrón:** botón "Empezar" → `if (typeof DeviceMotionEvent.requestPermission === 'function') await …requestPermission()` → `addEventListener('devicemotion', …)`. En navegadores sin el método, registrar el listener directamente (el ejemplo de MDN se salta ese caso) [22].

### 8.4 Contexto seguro y Permissions-Policy ([19][23][24])
- **HTTPS obligatorio:** las interfaces son `[SecureContext]`. En Chrome, `localhost` sirve para desarrollo [24].
- **Permissions-Policy:** las funciones son `accelerometer`, `gyroscope` y `magnetometer`, con allowlist por defecto `'self'`.
  - Un iframe de otro origen necesita `allow="accelerometer; gyroscope"`.
  - Los frames hijos solo reciben eventos si el nivel superior lo permite.
- **Vibración en iframes:** `navigator.vibrate` no funciona en iframes de otro origen (Chrome 55+) [27].

### 8.5 Generic Sensor API ([23][24][27])
- **Interfaces:** `Accelerometer`, `Gyroscope`, `LinearAccelerationSensor`, `GravitySensor`, `AbsoluteOrientationSensor` y `RelativeOrientationSensor`.
- **Opciones:** `{ frequency }`, donde la frecuencia real puede ser menor, y `{ referenceFrame: 'device' | 'screen' }`. Con `'screen'` el remapeo a coordenadas de pantalla es automático ("No manual remapping is required!" [24]).
- **Errores:** `SecurityError` (bloqueado por la política), `ReferenceError` (no soportado), `NotAllowedError` y `NotReadableError`.
- **Permisos:** `navigator.permissions.query({name:'gyroscope'})`.
- **Soporte (BCD):** **Chrome/Edge 67+** (y por réplica Chrome Android, WebView y Samsung Internet). **No existe en Firefox ni en Safari** [27]. Solo sirve como mejora en Chrome; la base común es `devicemotion`.
- La unidad de `Gyroscope` es rad/s según su especificación W3C (**no re-verificado en esta sesión**).

### 8.6 Orientación de pantalla ([27])
- `screen.orientation.angle` (0/90/180/270): Chrome 38, Firefox 43 y Safari 16.4.
- `screen.orientation.lock()`: solo Chrome Android (38+). En Safari no existe y en escritorio lanza `NotSupportedError` [27].
- **Propuesta:** el reconocedor trabaja en el marco del dispositivo, que no depende de la pantalla. La UI pide jugar en vertical (overlay "gira el teléfono" si `angle ≠ 0`). Si se remapea a pantalla, rotar los vectores en Z según `angle` y **validar el signo en un dispositivo real**.

### 8.7 Screen Wake Lock ([26][27])
- **Uso:** `await navigator.wakeLock.request('screen')`. Requiere HTTPS y se libera solo cuando el documento deja de estar visible, así que hay que **re-adquirirlo en `visibilitychange`**.
- **Permissions-Policy:** `screen-wake-lock`, por defecto `self`.
- **Soporte (BCD):** Chrome 84, Firefox 126 y Safari 16.4. En Safari iOS el soporte completo llega en 18.4; entre 16.4 y 18.4 era parcial y no funcionaba en web apps de pantalla de inicio [27].

### 8.8 Vibration API ([25][27])
- **Uso:** `navigator.vibrate(ms | patrón)`; `vibrate(0)` cancela.
- **Soporte (BCD):**
  - Chrome Android 32+, con gesto del usuario obligatorio desde Chrome 60 (si no, devuelve `false`).
  - **Safari (macOS e iOS): no soportado.**
  - Firefox Android: desactivado; devuelve `true` pero no vibra.
  - Firefox escritorio: eliminado en la 129.
- **Conclusión:** en Web los hápticos son una mejora opcional y siempre deben ir acompañados de sonido y efecto visual.

### 8.9 Fusión de sensores y segmentación de gestos
- **Ventanas cortas:** para trucos de menos de 1 s basta con integrar el giroscopio dentro de la ventana del gesto. Que la deriva sea pequeña frente a ángulos de decenas de grados es HIPÓTESIS razonada y hay que comprobarlo con trazas reales. Para la pose ("¿pantalla arriba?") basta la gravedad o un filtro sencillo.
- **Filtro complementario:** se integra el giroscopio y se corrige lentamente con la inclinación que da el acelerómetro. Es barato y suficiente para pitch y roll; no corrige el yaw sin magnetómetro.
- **Mahony (2008):** filtro complementario no lineal en SO(3). Su variante explícita usa solo acelerómetro y giroscopio y estima el sesgo del giroscopio en línea [30].
- **Madgwick (2010/2011):** descenso de gradiente con una sola ganancia β, versiones IMU (6 ejes) y MARG (9 ejes), muy ligero computacionalmente [29][31].
- **En la práctica:**
  - **Android:** `TYPE_GAME_ROTATION_VECTOR`, la fusión de la plataforma sin magnetómetro [13].
  - **Chrome:** `RelativeOrientationSensor` [23].
  - **iOS Web:** Madgwick o Mahony propio sobre `devicemotion`.
- **Segmentación:** se usa el mismo esquema que en §6.4 (energía con histéresis, duración máxima, integración por eje, periodo refractario y detector de caída libre).
- **Calibración:** el sesgo se calibra en reposo y los umbrales por usuario ("haz 3 kickflips de muestra").

---

## 9. Fuentes

Consultadas el 2026-12-03. "OK" significa que se pudo leer; "parcial" que solo se leyó una parte; "snippet" que solo se vio el resultado del buscador, sin abrir la página.

1. https://apps.apple.com/es/app/skate-it/id6835616314 — OK (ficha España: versiones, reseñas, privacidad; el dato de ranking es dudoso).
2. https://apps.apple.com/us/app/skate-it/id6835616314 — OK (ficha EE. UU.: descripción, versiones, 4,7/66, reseñas).
3. https://dmitriishkredov-commits.github.io/skate-it-site/ — OK (web de soporte: cómo se juega, umbral "faster than a hand").
4. https://dmitriishkredov-commits.github.io/skate-it-site/privacy.html — OK (política del 16 nov 2026: giroscopio y acelerómetro, en el dispositivo, sin red).
5. https://apps.apple.com/us/developer/roman-shkredov/id6835616316 — OK (una sola app).
6. https://github.com/dmitriishkredov-commits — OK (repositorio "skate-it-site").
7. https://techcrunch.com/2014/12/09/warning-this-app-could-trash-your-phone — OK (Gyro Skate: rechazado por Apple, 32 trucos, aviso de superficie acolchada). Relacionados solo como snippet: pocketgamer.com/gyro-skate/…, phonearena.com (Gyro Skate), digitaltrends.com (Gyro Skate 2), theweek.com, touchtapplay.com (dice que más tarde salió en iOS; contradictorio, no verificado), huffingtonpost.com ("Send Me To Heaven", también rechazado).
8. https://developer.apple.com/app-store/review/guidelines/ — parcial (se leyó ~87 % inicial; incluye 1.4.5 y 2.4.2).
9. Búsquedas web sin resultados útiles para Skate-It!: "Skate-It! … your phone is the skateboard", "Skate-It Roman Shkredov … WCAT", "Skate-It iphone app toss phone tiktok OR instagram OR reddit 2026". Solo devolvieron el "Skate It" de EA (descartado) u otras apps. **No se encontraron hilos en Reddit, prensa, Product Hunt ni vídeos.** TikTok e Instagram no se consultaron directamente.
10. https://apps.apple.com/us/app/id6755978926 — OK (SK8MOD, para contexto).
11. https://developer.android.com/develop/sensors-and-location/sensors/sensors_overview — OK.
12. https://developer.android.com/develop/sensors-and-location/sensors/sensors_motion — OK.
13. https://developer.android.com/develop/sensors-and-location/sensors/sensors_position — OK (`TYPE_GAME_ROTATION_VECTOR`).
14. https://developer.android.com/reference/android/hardware/SensorManager — parcial (primeros 100.000 caracteres).
15. https://developer.android.com/develop/ui/views/haptics — OK.
16. https://developer.android.com/develop/ui/views/haptics/haptics-apis — OK.
17. https://developer.android.com/reference/android/view/HapticFeedbackConstants — no abierta (enlace citado desde [16]).
18. https://developer.android.com/reference/android/Manifest.permission#HIGH_SAMPLING_RATE_SENSORS — no abierta (enlace citado desde [11]).
19. https://www.w3.org/TR/orientation-event/ — OK (Candidate Recommendation Draft del 18 nov 2026; texto normativo extraído localmente).
20. https://developer.mozilla.org/en-US/docs/Web/API/DeviceMotionEvent — OK.
21. https://developer.mozilla.org/en-US/docs/Web/API/DeviceMotionEvent/rotationRate — OK.
22. https://developer.mozilla.org/en-US/docs/Web/API/DeviceMotionEvent/requestPermission_static — OK (la tabla de compatibilidad no se renderizó; ver [27]).
23. https://developer.mozilla.org/en-US/docs/Web/API/Sensor_APIs — OK (sin tabla de compatibilidad; ver [27]).
24. https://developer.chrome.com/docs/capabilities/web-apis/generic-sensor — OK.
25. https://developer.mozilla.org/en-US/docs/Web/API/Vibration_API — OK (sin tabla de compatibilidad; ver [27]).
26. https://developer.mozilla.org/en-US/docs/Web/API/Screen_Wake_Lock_API — OK.
27. MDN browser-compat-data (JSON en bruto, rama main): https://github.com/mdn/browser-compat-data — OK (`api/Navigator.json` para vibrate, `Gyroscope.json`, `RelativeOrientationSensor.json`, `WakeLock.json`, `DeviceMotionEvent.json`, `DeviceOrientationEvent.json`, `ScreenOrientation.json`).
28. Notas de Safari 13 y blog de WebKit (snippet): https://developer.apple.com/documentation/safari-release-notes/safari-13-release-notes · https://webkit.org/blog/9674/new-webkit-features-in-safari-13/
29. Madgwick, Harrison y Vaidyanathan (2011), *Estimation of IMU and MARG orientation using a gradient descent algorithm*, IEEE ICORR, DOI 10.1109/ICORR.2011.5975346. Informe interno de 2010: https://courses.cs.washington.edu/courses/cse466/14au/labs/l4/madgwick_internal_report.pdf (snippet).
30. Mahony, Hamel y Pflimlin (2008), *Nonlinear Complementary Filters on the Special Orthogonal Group*, IEEE TAC 53(5), DOI 10.1109/TAC.2008.923738. PDF abierto: https://hal.archives-ouvertes.fr/hal-00488376 (snippet).
31. https://ahrs.readthedocs.io/en/latest/filters/madgwick.html — snippet (implementación de referencia en Python).
