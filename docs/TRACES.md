# Trazas de sensores: grabar, compartir y reproducir

Los umbrales del reconocimiento sólo se han verificado con **datos simulados**. Para medirlos y ajustarlos con
**sensores reales** (distintos móviles, distintas personas) la app Android y la versión web pueden grabar
*trazas*: las muestras crudas que procesa el motor y las decisiones que tomó, en un fichero CSV de texto. Ese
fichero se reproduce después en un ordenador con el mismo motor, y la reproducción toma **exactamente** las
mismas decisiones que se tomaron al grabar. Sobre esos datos reales se pueden probar otros umbrales.

> **Estado:** la grabación funciona en Android y en la web, y está verificada con datos **simulados** en la JVM
> (Robolectric), en Node y en Chromium. **Todavía no se ha grabado ninguna traza en un teléfono real.** Las dos
> trazas de ejemplo de `docs/traces/` son **SIMULADAS** (`simulated=true`). No son reconocimiento real.

## Grabar en Android

1. Abre **Prueba de sensores**: Jugar → Elige modo → «Prueba de sensores», Ajustes → «Probar sensores», o
   «Probar sensores» al terminar una calibración.
2. En la columna derecha, **Grabación de trazas**: elige el truco que vas a repetir (o «Libre» para movimientos
   sin truco) y pulsa **GRABAR TRAZA**. Aparece «● GRABANDO» sobre la tabla.
3. Haz el truco varias veces, siempre sujetando el móvil. Deja **medio segundo de quietud** entre intentos.
4. Pulsa **PARAR Y GUARDAR**. El CSV se guarda en el almacenamiento propio de la app
   (`Android/data/com.skatemartin.app/files/traces/`; no hace falta ningún permiso). **COMPARTIR TRAZA** abre el
   menú de compartir del sistema: correo, Drive, mensajería…

Una grabación dura 2 minutos como máximo. Se guarda y se para sola si cambia la calibración, la orientación de la
pantalla o un ajuste, porque la reproducción necesita los mismos ajustes de principio a fin. También se guarda al
salir de la pantalla.

## Grabar en la web

1. **Calibrar** → «Capturar referencia» → paso **3 · Prueba**.
2. **Grabación de trazas**: elige el truco, pulsa **Grabar traza**, haz el truco varias veces y pulsa **Parar y
   descargar**. El navegador descarga `skate-traza-AAAAMMDD-HHMMSS-<truco>.csv`.
3. **Descargar CSV** lo vuelve a descargar. **Compartir** aparece si el navegador puede compartir ficheros
   (por ejemplo Chrome en Android o Safari en iOS).

La web no guarda trazas en el navegador. Si sales del paso de prueba mientras grabas, se descarga lo grabado.
Si la grabación se para sola (2 minutos, o cambio entre sensores y simulación), pulsa «Descargar CSV».

## Qué contiene el fichero (privacidad)

* Datos de movimiento: giroscopio (rad/s), acelerómetro con gravedad (m/s²) y, si se usó, el vector de rotación.
  Todo con sus marcas de tiempo.
* Los ajustes del juego (postura, rotación de pantalla, inversiones, sensibilidad, dificultad), los valores de la
  calibración, el truco elegido, si los datos son simulados y la hora de creación (UTC).
* Una descripción del aparato:
  * en Android, fabricante y modelo (por ejemplo `samsung SM-S918B`);
  * en la web, sólo el sistema y la familia del navegador (por ejemplo `Android · Chrome (web)`, nunca el
    *user agent* completo).

No incluye nombre, cuenta, ubicación ni identificadores. La app no envía nada a ningún sitio: el fichero sólo sale
del móvil si tú lo compartes.

## Reproducir en un ordenador

```bash
./gradlew :engine:replayTraces -Ptraces=carpeta_o_fichero.csv
```

Para probar otros umbrales con los mismos datos reales (claves de `DetectorConfig`; `difficulty` escala los
umbrales de ángulo):

```bash
./gradlew :engine:replayTraces -Ptraces=trazas/ -Pdetector=flipMinDeg=50,startRate=3.5 -Pdifficulty=0.9
```

Para varias rutas, sepáralas con `:` (Linux/macOS) o `;` (Windows). Sin `-Ptraces`, la tarea reproduce las trazas
de ejemplo de `docs/traces` (comprobación rápida de que los formatos Kotlin y web siguen siendo compatibles).
Salida con esas dos trazas:

```
== docs/traces/ejemplo-simulado-web.csv ==
origen web-sim · SIMULADO (no es reconocimiento real) · etiqueta ninguna
586 muestras · 5,9 s · 100 Hz · postura Regular · rotación 90° · calibración sí
reconocidos (4): Ollie, Kickflip, Frontside Shuvit, Hardflip
aterrizados 4 · bails 0 · descartados: ninguno
decisiones al grabar vs reproducción: idénticas (12 eventos)
…
== RESUMEN (2 trazas) ==
sin etiqueta: 2 trazas, 8 trucos reconocidos
```

El informe da, para cada traza:

* los trucos reconocidos, los aterrizados y los *bails*;
* las ventanas descartadas y por qué (demasiado cortas o largas, sacudida, giro débil);
* en trazas con etiqueta, cuántos intentos se reconocieron como el truco elegido y con qué otros se confundió;
* si la reproducción tomó **las mismas decisiones** que al grabar.

Con `-Pdetector` o `-Pdifficulty`, esa última comparación muestra qué cambia con los nuevos umbrales. El resumen
final agrupa los aciertos por truco.

La versión web incluye el mismo lector y la misma reproducción en JavaScript (`web/js/engine/trace.js`:
`parseTrace`, `replayTrace`).

### Procedimiento propuesto para ajustar los umbrales

1. Graba trazas **con etiqueta**: unos 10 intentos de cada truco por persona, con varias personas y móviles y
   con las dos posturas.
2. Graba también trazas **«Libre»** sin trucos (sujetar el móvil quieto, temblor, caminar con él en la mano)
   para medir los falsos positivos.
3. Reprodúcelas todas con `replayTraces`, mira el acierto por truco, las confusiones y los descartes, y prueba
   cambios con `-Pdetector` y `-Pdifficulty`.
4. Cambia los valores por defecto **en los dos motores** (`DetectorConfig` en Kotlin, `DEFAULT_DETECTOR_CONFIG`
   en `web/js/engine/config.js` y `docs/ENGINE_SPEC.md`) y vuelve a pasar todas las pruebas.

## Formato v1

Texto UTF-8 con un registro por línea. Los números llevan siempre punto decimal, sea cual sea el idioma del
teléfono.

```
# skatemartin-trace v1
# source=android            android | web | jvm-sim | web-sim
# device=samsung SM-S918B   opcional
# created=2026-12-04T10:15:30Z
# label=KICKFLIP            vacío = libre
# simulated=false
# stance=REGULAR            REGULAR | GOOFY
# screenRotation=90         0 | 90 | 180 | 270
# invertFlip=false
# invertShove=false
# sensitivity=1.0
# difficulty=1.0
# cal.gyroBias=x,y,z        o una sola línea «# cal=none» si no había calibración
# cal.reference=w,x,y,z
# cal.gravity=x,y,z
# cal.sampleRateHz=…  cal.gyroNoise=…  cal.accelNoise=…  cal.tiltFromFlatDeg=…  cal.sampleCount=…  (una por línea)
# cal.issues=LOW_SAMPLE_RATE,NOT_FLAT
# filterStart=w,x,y,z       orientación del filtro al empezar, o none
t_ns,gx,gy,gz,ax,ay,az,qw,qx,qy,qz
1000000000,0.18477164,-0.17036827,-0.024144448,0.091013394,0.058773447,9.837931,,,,
…
# event,1682,recognized,KICKFLIP,,1.000
# event,1944,landed,KICKFLIP,true,0.889
# end,frames=585,events=12
```

* **Filas de muestras:** `t_ns` es un entero en nanosegundos que nunca disminuye.
  * `gx,gy,gz` (rad/s) y `ax,ay,az` (m/s², con gravedad) van en ejes del dispositivo (X derecha, Y arriba, Z
    saliendo de la pantalla, en orientación natural).
  * Son los valores que recibe el motor, **sin restar la deriva** del giroscopio. En la web ya están pasados a
    rad/s y con el signo del acelerómetro corregido si el navegador lo invierte.
  * El cuaternión es opcional: o los cuatro valores, o ninguno. Va en orden w,x,y,z. También se aceptan filas de
    7 columnas.
* **Eventos:** `# event,ms,tipo,truco|motivo,aterrizado,valor` son las decisiones tomadas al grabar.
  * El tipo es `pop`, `recognized`, `rejected` o `landed`.
  * El valor es la confianza (`recognized`) o la calidad (`landed`), redondeado a 3 decimales. Es informativo y no
    entra en la comparación.
  * `# end` indica que se grabaron los eventos. Sin él y sin eventos, la reproducción no puede comparar.
* El lector ignora las claves de cabecera que no conoce (compatibilidad futura) y tolera una marca BOM. Un error
  de formato se informa con su número de línea.

## Por qué la reproducción es exacta

Al empezar a grabar, `SkateEngine.beginTrace()` reinicia el detector, el intérprete y el estimador de frecuencia.
El filtro de orientación conserva su orientación actual, pero con una base de tiempo nueva. La cabecera guarda esa
orientación (`filterStart`), la calibración y los ajustes. Al reproducir, `restoreTraceStart()` reconstruye ese
mismo estado en un motor nuevo, que procesa las mismas muestras.

Dentro del mismo motor el resultado es **idéntico bit a bit**. Las pruebas comparan, muestra a muestra, la
orientación estimada y todos los eventos, incluidos los valores de confianza y calidad. En la web, la grabadora
entrega al motor los tiempos ya redondeados a nanosegundos (tal como se guardan), así que también allí la
reproducción es exacta.

Entre motores (web ↔ JVM) el formato es el mismo, y las dos trazas de ejemplo dan los mismos trucos en los dos
motores; en estas dos, incluso las mismas decisiones. Pero JavaScript calcula con `double` y Kotlin con `float`,
así que una decisión al límite de un umbral puede salir distinta.

## Trazas de ejemplo (SIMULADAS)

| Fichero | Escrita por | Trucos | Regenerar |
|---|---|---|---|
| `docs/traces/ejemplo-simulado.csv` | motor Kotlin (`jvm-sim`) | Kickflip, Heelflip, Shuvit, Varial Kickflip | `./gradlew :engine:replayTraces -PwriteSample=docs/traces/ejemplo-simulado.csv` |
| `docs/traces/ejemplo-simulado-web.csv` | motor web (`web-sim`) | Ollie, Kickflip, Frontside Shuvit, Hardflip | `node tools/write-web-sample-trace.mjs` |

Cada motor lee y reproduce la traza del otro en sus pruebas, así que el lector y el escritor de las dos versiones
siguen siendo compatibles.

## Pruebas

* `engine/src/test/kotlin/com/skatemartin/engine/TraceTest.kt` (9):
  * ida y vuelta CSV exacta, con y sin vector de rotación, y reproducción idéntica;
  * grabación empezada a mitad de sesión;
  * cambio de umbrales detectado;
  * coma decimal española ignorada y traza sin calibrar;
  * trazas escritas a mano o por la web;
  * errores con número de línea;
  * orden w,x,y,z;
  * las dos trazas de ejemplo.
* `web/tests/trace.test.mjs` (11): las mismas comprobaciones en JavaScript, más:
  * marca simulada, -0 conservado y tiempos largos de Android con BigInt;
  * parada por límite o por cambio de fuente;
  * nombre del fichero.
* Comprobación de que las pruebas detectan fallos. Se introdujeron a propósito 9 fallos en la web y 3 en Kotlin, y
  cada uno hace fallar al menos una prueba. Los de la web:
  * no reiniciar la base de tiempo;
  * no restaurar el filtro;
  * saltarse la calibración;
  * no redondear el tiempo;
  * orden del cuaternión;
  * perder el -0;
  * ignorar la marca simulada;
  * clave de eventos incompleta;
  * no parar al cambiar de fuente.
* Android, `AppUiTest.sensorTestRecordsATraceThatReplaysExactlyAndSharesIt` (Robolectric): graba un Ollie
  simulado desde la pantalla, lee el fichero guardado, lo reproduce y comprueba la intención de compartir
  (`ACTION_SEND`, `text/csv`, URI `content://` del FileProvider con permiso de lectura).
* Web, `web/tests/e2e/smoke.mjs` en Chromium:
  * grabar, parar y descargar;
  * el CSV descargado se reproduce exactamente;
  * la descripción del aparato es la genérica;
  * «Descargar CSV» vuelve a descargarlo;
  * salir de la pantalla durante una grabación la descarga.
