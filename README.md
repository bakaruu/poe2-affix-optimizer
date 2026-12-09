# PoE2 Affix Optimizer

Juega sin seguir guías. Le das tu build de Path of Exile 2 y un hueco de equipo, y te dice qué **prefijos y sufijos exactos** necesita ese objeto para que tu build haga más daño y aguante más, sin perder el tope de resistencias. Hueco a hueco, tu propia build llega a megabuild con números reales, no copiando el equipo de otro.

La app no calcula daño ni defensa por su cuenta: usa [Path of Building (PoE2)](https://github.com/PathOfBuildingCommunity/PathOfBuilding-PoE2) sin interfaz (headless, con LuaJIT) para probar cada mod y cada combinación sobre tu build.

> This product isn't affiliated with or endorsed by Grinding Gear Games in any way.

Plan completo: [PoE2 Affix Optimizer: Project Plan](https://claude.ai/artifact/6kLnW5gxc6f2oyt5kZvEFL).

## Reglas (ToS de GGG)

- Los datos del personaje solo entran por la API oficial (OAuth), un código de build de PoB o el texto de un objeto copiado con Ctrl+C. Nada de leer memoria, inyectar, automatizar teclado/ratón ni OCR.
- Se usa entre sesiones de juego, no como overlay.

## Cómo funciona

```
tu build (código PoB) ──► Spring Boot ──JSON por stdin/stdout──► LuaJIT + PathOfBuilding-PoE2
                              │                                     (N procesos en paralelo)
                              └─► optimizador: qué mods probar, en qué orden
```

Para un hueco (por ejemplo `Ring 1` con base `Gold Ring`, item level 82):

1. **Base:** carga la build con su objeto actual y apunta DPS, EHP, vida, ES, armadura, evasión, resistencias y atributos.
2. **Reglas duras:** resistencias elementales al tope (75 %, o el que diga PoB), caos al objetivo que elijas y requisitos de atributos cumplidos. Primero se cierra lo que falte.
3. **Candidatos:** el mejor tier de cada grupo de mods que puede salir en esa base a ese item level (datos sacados de PoB2, `src/main/resources/moddata/`).
4. **Cada mod solo:** un objeto con solo ese mod va al hueco y PoB da el cambio de cada stat. Los 10 mejores prefijos y sufijos (más los que tapan resistencias) pasan a la lista corta.
5. **Rellenar 3 prefijos y 3 sufijos** de uno en uno: en cada paso, el mod que deja menos hueco de resistencias y, a igualdad, más puntuación. Nunca dos mods del mismo grupo.
6. **Búsqueda local:** cambia cada mod elegido por otro de la lista mientras mejore.
7. **Resultado:** el objeto ideal (texto listo para pegar en PoB), el cambio de cada stat y qué parte de la mejora aporta cada mod.

La puntuación suma el cambio porcentual de cada stat por su peso:

| Stat (de PoB2)          | Glass cannon | Balanced | Tanky |
|-------------------------|-------------:|---------:|------:|
| DPS (Full DPS o skill principal) | 1.0 | 0.6 | 0.3 |
| Effective HP            | 0.0 | 0.25 | 0.45 |
| Vida + escudo de energía | 0.0 | 0.1 | 0.15 |
| Armadura + evasión      | 0.0 | 0.05 | 0.1 |

Las resistencias no tienen peso: son reglas duras (por encima del tope no valen nada, por debajo importan más que todo).

## Instalación

Necesitas Java 21 y Maven. Para PoB2 real hace falta además LuaJIT reciente (PoB2 usa `+=`, que solo tiene LuaJIT desde julio de 2026) y el módulo `lua-utf8`. Un script lo deja todo en `.pob/`:

### Linux, macOS o WSL (recomendado en Windows)

```bash
./scripts/setup-pob.sh       # PoB2 v0.24.0 + LuaJIT + lua-utf8 en .pob/ (git, make y gcc/clang)
mvn spring-boot:run
```

### Windows con Docker

```bash
docker build -t poe2-affix-optimizer .
docker run --rm -p 8080:8080 poe2-affix-optimizer
```

Luego abre <http://localhost:8080/swagger-ui.html>.

### Sin Lua (modo de prueba)

```bash
mvn spring-boot:run -Dspring-boot.run.arguments=--pob.mode=fake
```

Con `pob.mode=fake` los números son inventados (`FakePobBridge`): sirve para probar la API, no para jugar.

## Uso

### Ver lo que PoB calcula para tu build (Fase 1)

En PoB2: *Import/Export Build → Export → Copy*. Pega el código en un fichero y:

```bash
mvn -q package -DskipTests
java -jar target/poe2-affix-optimizer-0.1.0-SNAPSHOT.jar --stats=mi-build.txt
```

Imprime DPS, vida, ES, armadura, evasión, EHP, resistencias y atributos, y sale.

### API

Con la app arrancada (`http://localhost:8080/swagger-ui.html` tiene todo):

| Método | Ruta | Qué hace |
|---|---|---|
| `POST` | `/api/pob/stats` | Carga una build (`{"build": "<código PoB o XML>"}`) y devuelve sus stats y su equipo |
| `POST` | `/api/pob/evaluate` | Pone un objeto (texto de Ctrl+C) en un hueco y compara con el actual |
| `POST` | `/api/optimize` | Optimiza un hueco y espera la respuesta |
| `POST` | `/api/jobs` · `GET /api/jobs/{id}` | Lo mismo en segundo plano |
| `GET` | `/api/moddata` · `/api/moddata/{base}?itemLevel=82` | Bases con datos y mods candidatos |
| `GET` | `/actuator/health` | Estado, con el componente `pob` (procesos listos, versión de PoB2) |
| `GET` | `/actuator/metrics/pob.evaluate` | Tiempo de cada cálculo de PoB |

Ejemplo:

```bash
curl -X POST localhost:8080/api/optimize -H 'Content-Type: application/json' -d '{
  "build": "eNrtfWt...",
  "slot": "Ring 1",
  "baseType": "Gold Ring",
  "itemLevel": 82,
  "profile": "balanced",
  "chaosResistTarget": 0
}'
```

En vez de `profile` puedes mandar tus pesos: `"weights": {"dps": 0.7, "ehp": 0.2, "pool": 0.1, "armourEvasion": 0}`.

### Configuración (`application.yml`)

| Propiedad | Por defecto | Para qué |
|---|---|---|
| `pob.mode` | `process` | `process` = PoB2 real, `fake` = números inventados |
| `pob.home` | `.pob/PathOfBuilding-PoE2` | Carpeta de PoB2 |
| `pob.luajit` | `.pob/bin/luajit` | Ejecutable de LuaJIT (un nombre suelto se busca en el PATH) |
| `pob.workers` | `2` | Procesos de PoB calculando a la vez: esto marca la velocidad real |
| `pob.call-timeout` | `60s` | Máximo por cálculo; un proceso colgado se reinicia |
| `jobs.threads` | `2` | Optimizaciones completas a la vez |

## Fases

Cada fase termina con una prueba (gate): la siguiente empieza cuando se cumple.

1. **Fase 0, esqueleto (hecha):** proyecto Spring Boot, modelo, optimizador y puntuación contra un PoB falso; Actuator, pool de procesos de PoB, jobs en segundo plano; tests en verde.
   - Gate: `mvn test` pasa.
2. **Fase 1, conectar PoB2 real (hecha):** PoB2 headless con LuaJIT, `bridge.lua` (JSON por stdin/stdout), `ProcessPobBridge` con N procesos en caliente, comando `--stats` y `POST /api/pob/stats`.
   - Gate: los números de `--stats` coinciden con los que enseña la GUI de PoB2 para una build real. Superado el 2026-12-09 con un Gemling Legionnaire importado (PoB2 0.24.0): DPS, vida, ES, armadura, evasión, EHP, golpe máximo, resistencias (también el exceso sobre el tope) y atributos idénticos.
   - Medido: PoB2 arranca en ~3 s por proceso; cada cálculo con un objeto de prueba tarda ~5 ms; optimizar un anillo son ~90 cálculos y < 1 s.
3. **Fase 2, MVP de un hueco:** datos reales de mods para una base (ya están los de anillo, sacados de PoB2) y el optimizador devuelve el objeto ideal con los cambios de stats.
   - Gate: el objeto sugerido supera al tuyo en la GUI de PoB2 al meterlo a mano.
4. **Fase 3, todos los huecos e importación:** cada hueco de equipo, importar por código de PoB y por la API oficial si cubre PoE2.
5. **Fase 4, comprar y craftear:** búsqueda de trade con suma ponderada, ruta de crafteo con probabilidades y coste con precios de poe2.ninja.
6. **Fase 5, interfaz:** una página sencilla sobre la API REST.

## Estructura

```
pob-bridge/
  bridge.lua            puente headless: JSON por stdin/stdout
  export-moddata.lua    exporta los mods de una clase de objeto desde Data/ModItem.lua de PoB2
scripts/setup-pob.sh    PoB2 + LuaJIT + lua-utf8 en .pob/, versiones fijadas
src/main/java/dev/bakaru/affixoptimizer/
  item/        Item, Affix, AffixType
  moddata/     ModDataRepository: mods por base e item level (JSON)
  pob/         PobBridge, ProcessPobBridge (procesos LuaJIT), FakePobBridge (tests), códigos de build
  optimizer/   AffixOptimizer, ScoreWeights, HardRules
  jobs/        JobService (optimizaciones en segundo plano)
  api/         controladores REST
  cli/         --stats
src/main/resources/moddata/ring.json   mods de anillo de PoB2 0.24.0 (mejor tirada de cada tier)
```

### Actualizar PoB2 o los datos de mods

PoB2 cambia a menudo y los mods cambian cada parche, así que las versiones están fijadas en `scripts/setup-pob.sh`. Para subir de versión: cambia `POB_COMMIT`, vuelve a correr el script, regenera los mods y repite el gate de la Fase 1:

```bash
cd .pob/PathOfBuilding-PoE2/src
LUA_PATH="../runtime/lua/?.lua;;" ../../bin/luajit ../../../pob-bridge/export-moddata.lua \
  ring Ring "Ring 1,Ring 2" > ../../../src/main/resources/moddata/ring.json
```

## Tests

```bash
mvn test
```

Los tests usan `FakePobBridge` y no necesitan Lua. Si existe `.pob/` (después de `setup-pob.sh`), `ProcessPobBridgeTest` además prueba contra PoB2 real con una build de ejemplo guardada por el propio PoB2.

## Créditos

- [PathOfBuilding-PoE2](https://github.com/PathOfBuildingCommunity/PathOfBuilding-PoE2) (motor de cálculo y datos de mods; los datos de objetos son © Grinding Gear Games).
- [LuaJIT](https://luajit.org/), [luautf8](https://github.com/starwing/luautf8).
