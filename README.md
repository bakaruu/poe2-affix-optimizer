# PoE2 Affix Optimizer

Juega sin seguir guías. Le das tu build de Path of Exile 2 y te dice **qué cambiar en toda la build** (árbol de pasivas, gemas de soporte y, después, joyas y equipo) para que haga más daño y aguante más, ordenado en una sola lista con lo que cuesta cada cambio y por qué ayuda. Para un hueco de equipo te dice además qué **prefijos y sufijos exactos** necesita ese objeto, sin perder el tope de resistencias. Paso a paso, tu propia build llega a megabuild con números reales, no copiando la de otro.

La app no calcula daño ni defensa por su cuenta: usa [Path of Building (PoE2)](https://github.com/PathOfBuildingCommunity/PathOfBuilding-PoE2) sin interfaz (headless, con LuaJIT) para probar cada mod y cada combinación sobre tu build.

> This product isn't affiliated with or endorsed by Grinding Gear Games in any way.

Plan completo: [PoE2 Affix Optimizer: Project Plan](https://claude.ai/artifact/6kLnW5gxc6f2oyt5kZvEFL).

## Reglas (ToS de GGG)

- Los datos del personaje solo entran por la API oficial (OAuth), un código de build de PoB o el texto de un objeto copiado con Ctrl+C. Nada de leer memoria, inyectar, automatizar teclado/ratón ni OCR.
- Se usa entre sesiones de juego, no como overlay.

## Cómo funciona: asesor de build completo

`POST /api/advise` (o `--advise=mi-build.txt`) carga tu build en PoB y mide cada cambio posible:

| Qué mira | Cómo | Se ordena por |
|---|---|---|
| Habilidad principal | El daño es el del grupo que eliges con `mainSkillGroup` (p. ej. Flameblast), no el que PoB adivinó | - |
| Árbol de pasivas | Cada nodo a 5 puntos o menos, con su camino, igual que los tooltips de PoB | Puntuación por punto |
| Respec | Nodos hoja que aportan poco, cambiados por un nodo de 1 punto que aporta más | Puntuación neta |
| Gemas de soporte | Lo que aporta cada soporte actual y cada soporte compatible que no usas en su lugar | Puntuación |

Reglas de cada sugerencia:

- **La defensa es un suelo:** nada que cueste más del 3 % de vida efectiva (`maxEhpLoss`) se recomienda, por mucho daño que dé. Una build que hace mucho daño pero muere de un golpe no es mejor.
- **Resistencias y atributos:** nada que rompa el tope de resistencias o un requisito de atributos. Cerrar un punto de resistencia que falta vale un 0,5 % de puntuación.
- **Utilidad aparte:** velocidad de lanzamiento, área, coste de maná, velocidad de movimiento... salen en cada sugerencia y tienen su propia lista. Que PoB no cambie el DPS no quiere decir que no valga nada.
- **El porqué:** cada sugerencia lista el texto del nodo o de la gema, el camino, lo que aporta lo que quitas y lo que cambia en cada número.
- **Coste:** puntos de pasiva, respecs y divinas. Las gemas lineage salen con "precio por mirar en trade" (los precios llegan en la fase 4).

Ejemplo con la build de prueba (Sorceress nivel 60, Flameblast sin equipo):

```
 1. Coge «Elemental Force» (notable, 3 puntos)
    puntuación +17.09%  |  DPS +20.9%, IgniteDPS +46.1%, TotalEHP +1.6%  |  coste: 3 puntos, 0 div
    · Elemental Force: +3% to all Elemental Resistances
    · Elemental Force: 20% increased Elemental Damage
    · Camino (2 puntos más): Elemental Damage → Elemental Damage
    · Por punto: +5.70% de puntuación
```

## Comparar tu build con la de otro

`--compare=mia.txt --against=suya.txt` (o `POST /api/compare`) explica por qué otra build pega más fuerte o aguanta más: mete cada parte de la otra (configuración de PoB, gemas, árbol, equipo y joyas, nivel) en la tuya, una a una, y PoB dice cuánto vale cada una. Después las suma una tras otra, de modo que los pasos explican el hueco entero. También prueba cada objeto suyo, solo, en tu hueco.

```
-- Paso a paso hasta su build (los pasos suman el hueco entero)
  Gemas (niveles, calidad y soportes)                  4% del hueco de daño  |  DPS +40.8%
  Equipo y joyas                                     100% del hueco de daño  |  DPS +1151.8%
-- Cada objeto suyo, solo, en tu build
  Amulet       DPS +223.8%, TotalEHP +9.0%
```

## Cómo funciona: optimizador de un hueco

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

### Asesor de build completo

```bash
java -jar target/poe2-affix-optimizer-0.1.0-SNAPSHOT.jar --advise=mi-build.txt --main-skill=10
```

Opciones: `--main-skill=N` (grupo de habilidad, sale numerado arriba del informe), `--profile=glass_cannon|balanced|tanky`, `--max-ehp-loss=0.03`, `--max-distance=5`. Con PoB2 real tarda de segundos a un minuto según el tamaño de la build.

### API

Con la app arrancada (`http://localhost:8080/swagger-ui.html` tiene todo):

| Método | Ruta | Qué hace |
|---|---|---|
| `POST` | `/api/compare` | Por qué otra build es más fuerte: cada parte suya (config, gemas, árbol, equipo, cada objeto) medida en la tuya |
| `POST` | `/api/advise` | Asesor de build completo: árbol, respecs y gemas de soporte, en una lista ordenada con el porqué |
| `POST` | `/api/pob/stats` | Carga una build (`{"build": "<código PoB o XML>"}`) y devuelve sus stats, su equipo, sus grupos de habilidades y sus puntos de pasiva |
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

Todas las rutas aceptan `"mainSkillGroup": 10` para calcular el daño de otra habilidad que la guardada en la build.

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
3. **Fase 1b, asesor de árbol y gemas (hecha):** elegir la habilidad principal; ordenar nodos del árbol, respecs y cambios de gemas de soporte con su porqué, la utilidad aparte y la defensa como suelo; `POST /api/advise` y `--advise`.
   - Gate: con tu personaje real, las primeras sugerencias de árbol y gemas suben el DPS en la GUI de PoB2 lo que dice el asesor.
4. **Fase 2, MVP de un hueco:** datos reales de mods para una base (ya están los de anillo, sacados de PoB2) y el optimizador devuelve el objeto ideal con los cambios de stats.
   - Gate: el objeto sugerido supera al tuyo en la GUI de PoB2 al meterlo a mano.
5. **Fase 3, todos los huecos, joyas y comparar builds:** cada hueco de equipo y las joyas en la misma lista que árbol y gemas; comparar tu build con la de otro jugador (qué diferencia de árbol, gemas, configuración u objetos explica la diferencia de daño); importar por la API oficial si cubre PoE2.
6. **Fase 4, comprar y craftear:** búsqueda de trade con suma ponderada, precio de cada sugerencia (incluidas gemas lineage y mods de rareza, que también valen en trade), ruta de crafteo con probabilidades y coste con precios de poe2.ninja.
7. **Fase 5, interfaz:** una página sencilla sobre la API REST.

## Estructura

```
pob-bridge/
  bridge.lua            puente headless: JSON por stdin/stdout (load, stats, evaluate, skills, passives, supports)
  export-moddata.lua    exporta los mods de una clase de objeto desde Data/ModItem.lua de PoB2
  make-test-build.lua   genera la build de prueba de Flameblast de los tests
scripts/setup-pob.sh    PoB2 + LuaJIT + lua-utf8 en .pob/, versiones fijadas
src/main/java/dev/bakaru/affixoptimizer/
  item/        Item, Affix, AffixType
  moddata/     ModDataRepository: mods por base e item level (JSON)
  pob/         PobBridge, ProcessPobBridge (procesos LuaJIT), FakePobBridge (tests), códigos de build
  advisor/     BuildAdvisor: árbol, respecs y gemas en una lista ordenada con el porqué;
               BuildComparer: por qué otra build es más fuerte, parte a parte
  optimizer/   AffixOptimizer, ScoreWeights, HardRules
  jobs/        JobService (optimizaciones en segundo plano)
  api/         controladores REST
  cli/         --stats, --advise, --compare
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

Los tests usan `FakePobBridge` y no necesitan Lua. Si existe `.pob/` (después de `setup-pob.sh`), `ProcessPobBridgeTest` además prueba contra PoB2 real con dos builds de ejemplo guardadas por el propio PoB2 (una Ranger nivel 1 y una Sorceress nivel 60 con Flameblast, árbol y soportes).

## Créditos

- [PathOfBuilding-PoE2](https://github.com/PathOfBuildingCommunity/PathOfBuilding-PoE2) (motor de cálculo y datos de mods; los datos de objetos son © Grinding Gear Games).
- [LuaJIT](https://luajit.org/), [luautf8](https://github.com/starwing/luautf8).
