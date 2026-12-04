# SKATE MARTIN · versión web

Juego original de skate virtual en el que **el móvil es la tabla**: los trucos se hacen con giros
cortos de muñeca y el móvil **siempre se sujeta con la mano** (nunca se lanza ni se suelta).

HTML5 + módulos ES sin paso de compilación y sin dependencias en tiempo de ejecución salvo
Three.js r170 (MIT), incluido en `vendor/three/`. No hace ninguna petición de red mientras juegas:
gráficos procedurales, sonidos sintetizados con WebAudio y fuentes del sistema.

## Ejecutar

Cualquier servidor estático sirve. Desde la raíz del repositorio:

```bash
python3 -m http.server -d web 8080      # o bien
npx http-server web -p 8080
```

Abre <http://localhost:8080>. En un ordenador no hay sensores de movimiento: la app lo detecta,
lo avisa y entra en **modo SIMULACIÓN** (ver abajo).

### Jugar con el móvil (sensores reales)

Los navegadores solo entregan el giroscopio en **contexto seguro (HTTPS)**; `localhost` también
cuenta, pero la IP de tu ordenador en la red local no. Opciones:

- Publicarla con **GitHub Pages** (gratis en un repositorio público, con HTTPS): el repositorio trae
  `.github/workflows/web-pages.yml`. Una sola vez, en GitHub: *Settings → Pages → Build and deployment →
  Source: «GitHub Actions»*; después *Actions → «Publicar web (GitHub Pages)» → Run workflow*. La dirección
  (`https://<usuario>.github.io/<repositorio>/`) sale en el resumen de la ejecución. **El sitio es público.**
  Sólo se publica lo que necesita el juego (`index.html`, `css/`, `js/`, `vendor/`); la integración continua
  prueba en cada *push* esa misma carpeta servida bajo `/<repositorio>/`.
- Servir por HTTPS con un certificado propio, p. ej.
  `openssl req -x509 -newkey rsa:2048 -nodes -keyout key.pem -out cert.pem -days 30 -subj "/CN=skate"`
  y `npx http-server web -S -C cert.pem -K key.pem -p 8443`, y abrir `https://<ip-del-pc>:8443`
  en el móvil (acepta el aviso del certificado).
- Publicar esos mismos ficheros en cualquier otro hosting estático con HTTPS (funciona en una subcarpeta: todas
  las rutas son relativas).

En **iOS 13+** el permiso de movimiento se pide al tocar «Empezar» en la pantalla de inicio
(es obligatorio que sea tras un toque). En Android/Chrome no hay diálogo.
Si se abre por HTTP, la app muestra el aviso de HTTPS y cae a SIMULACIÓN.

Flujo recomendado: Tutorial → Calibración (1,5 s quieto en tu posición cómoda, con pantalla de
prueba: la tabla imita el móvil, barras por eje y primitivas detectadas) → Libre / Entrenamiento.

## Grabar trazas de sensores (para ajustar el reconocimiento)

En el paso «3 · Prueba» de la calibración, **Grabación de trazas**:

1. Elige el truco que vas a repetir.
2. Pulsa «Grabar traza» y hazlo varias veces, sujetando siempre el móvil.
3. Pulsa «Parar y descargar».

Se descarga un CSV con las muestras crudas de los sensores y las decisiones del motor. Es el mismo formato que la
app Android, y se reproduce en un ordenador con `./gradlew :engine:replayTraces -Ptraces=fichero.csv`.
«Compartir» aparece si el navegador puede compartir ficheros. Sólo guarda datos de movimiento, los ajustes y el
tipo de navegador. Más en [`docs/TRACES.md`](../docs/TRACES.md).

## Modo SIMULACIÓN (sin sensores)

Botones en pantalla y atajos de teclado generan, en tiempo real, el movimiento de muñeca de cada
truco (100 Hz) con el simulador del motor; esos datos entran por **el mismo pipeline** que los
sensores reales (calibración → fusión → ejes → detector → puntuación). Todo lo reconocido así se
marca **SIMULADO** y las sesiones simuladas no cuentan para récords, trucos aterrizados, logros ni
desafíos (solo suman sesiones, tiempo y el 25 % de la XP).

| Tecla | Truco | Tecla | Truco |
|---|---|---|---|
| O | Ollie | N | Nollie |
| S | Shuvit | F | Frontside Shuvit |
| 3 | 360 Shuvit | 4 | FS 360 Shuvit |
| K | Kickflip | H | Heelflip |
| D | Double Kickflip | G | Double Heelflip |
| V | Varial Kickflip | B | Varial Heelflip |
| T | 360 Flip | R | Hardflip |
| L | Laser Flip | U | Inward Heelflip |
| I | Impossible | X | Sacudida (debe ignorarse) |
| Z | Prueba anti-caída (lectura de móvil suelto → «¡No sueltes el móvil! Truco anulado») | P / Esc | Pausa |

En Ajustes se puede **forzar** la simulación aunque haya sensores.

## Tests

```bash
node --test web/tests/          # Node 18+ (73 tests del motor, puntuación, reglas, persistencia, simulador y trazas)
```

`web/tests/package.json` apunta a `all.mjs`, que importa todos los `*.test.mjs`
(también funciona `node --test web/tests/*.test.mjs`).

Prueba de extremo a extremo en un navegador (necesita Playwright y Chromium instalados; levanta su propio
servidor estático en 127.0.0.1 y juega en modo SIMULACIÓN):

```bash
node web/tests/e2e/smoke.mjs                  # 42 comprobaciones; falla si hay errores de consola
node web/tests/e2e/smoke.mjs --shots capturas # además guarda capturas de cada pantalla
```

## Estructura

```
web/
  index.html            shell de la SPA (sin dependencias externas)
  css/app.css           identidad visual y temas (variables CSS)
  js/main.js            arranque y rutas
  js/app.js             App: persistencia, entrada (sensores/simulación), router, bucle de render
  js/engine/            motor puro (port fiel del motor Kotlin de Android)
  js/data/              repositorio localStorage (esquema versionado, exportar/importar/borrar)
  js/platform/          DeviceMotion, alimentador de simulación, WebAudio, vibración, Wake Lock
  js/render/            tabla 3D procedural (Three.js) + texturas en canvas + fallback 2D
  js/game/session.js    sesión de juego (motor + puntuación + animación + desafíos)
  js/ui/                pantallas y widgets
  tests/                tests node:test
  vendor/three/         Three.js r170 (MIT)
  screenshots/          capturas de la verificación automática
```

Arquitectura, paridad con Android y qué está verificado: [`docs/WEB.md`](../docs/WEB.md).

## Seguridad

Sujeta siempre el móvil; giros cortos de muñeca. Si el acelerómetro detecta caída libre durante
un truco, el truco se anula y se muestra el aviso.
