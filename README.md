# Mi Finca al Día

El agricultor le cuenta a un bot de Telegram, escribiendo o por voz, lo que gasta, vende y hace en su finca.
Una IA convierte el mensaje en datos, el agricultor confirma, y este **panel web** le muestra qué cultivo o animal
le deja plata y cuál le hace perder.

> Proyecto de hackathon (19 de diciembre de 2026). Todos los datos son **ficticios**, de ejemplo.

Hecho con Spring Boot 4.2.1, Java 25 y una base de datos H2 guardada en un archivo. El panel es una sola página HTML,
sin frameworks.

---

## Qué muestra el panel

Pensado primero para el teléfono, con letra grande. Verde es ganancia y rojo es pérdida, siempre con la palabra escrita.

| Parte | Qué dice |
| --- | --- |
| **Ficha** | Nombre de la finca, dueño, hectáreas y qué produce (cacao, plátano, ganado). |
| **Balance total** | "Gana $148" o "Pierde $20": lo que vendió menos lo que gastó, según lo anotado. |
| **Qué me deja plata** | Ganancia o pérdida de cada cosa que produce la finca, con una barra. |
| **Gasto en químicos** | Cuánto se gastó en químicos en cada cultivo. |
| **Próximas fechas** | Lo que toca hacer y cuándo (ej. "Desparasitar a Lola · mañana"). |
| **Últimas anotaciones** | Las 5 más recientes, como un cuaderno. |

Además:
- Se **actualiza solo cada 3 segundos**: si el bot guarda algo, aparece sin recargar la página.
- Si se pierde la conexión, sale **"Sin conexión, reintentando"** y se quedan los últimos datos en pantalla.
- **Abre sin internet**: el teléfono guarda la página y los últimos datos que vio. Sin conexión muestra esos datos
  con la hora en que se guardaron (ej. "actualizado 18 dic, 1:43 p. m."). Hace falta haberlo abierto una vez con
  internet, y la página guardada solo funciona desde el enlace `https` del túnel o desde `localhost`.
- Si el código del enlace no existe, sale **"Enlace no válido"** y no se muestra nada de ninguna finca.

---

## Cómo funciona

```
 Agricultor ──(Telegram: texto o voz)──▶ Bot + IA ──▶ "¿Es correcto?" ──▶ el agricultor confirma
                                                                                │
                                                                                ▼
                                                        Base H2 (tablas finca y registro)
                                                                                │
 Teléfono ◀──(cada 3 s: GET /api/panel?finca=CODIGO)── PanelController ◀────────┘
```

1. **El bot** (persona A) recibe el mensaje, la IA saca los datos (qué, cuánto, de qué cultivo o animal) y le pregunta
   al agricultor si está bien. Al confirmar, guarda una **anotación** en la base.
2. **El panel** (`index.html`) pide los datos a `/api/panel` cada 3 segundos.
3. **`PanelController`** lee las anotaciones de esa finca y hace las cuentas en ese momento.
   **La IA nunca hace cuentas**: solo convierte la frase en datos. Así los números son exactos y siempre dan lo mismo.

Cada finca tiene un **código difícil de adivinar** (ej. `sanjose-x4p9`). El enlace del panel lleva ese código:
`/?finca=CODIGO`. Quien tiene el enlace ve la finca; con otro código no se ve nada.

### Cómo se calculan los números

| Regla | Ejemplo |
| --- | --- |
| Solo cuentan las anotaciones **confirmadas**. Las pendientes no. | Una venta sin confirmar de $100 no suma. |
| Solo una **VENTA** es ingreso. Todo lo demás con monto es gasto. | Vacuna de $3 → resta $3. |
| Sin monto cuenta como $0. | "Desparasitar a Lola" sin precio → no cambia nada. |
| Se suma por **destino** (cacao, plátano, ganado, finca general). | Cacao: vende $200, gasta $30 + $50 → **gana $120**. |
| Mayúsculas, tildes y espacios no importan. | "platano", "Plátano " y "PLÁTANO" van en la misma fila. |
| Lo que produce la finca sale desde el inicio, en $0. | Una finca nueva de solo cacao ve "Cacao $0". |
| **Balance total** = suma de todos los destinos. | 120 − 15 + 43 = **$148**. |
| **Químicos** = gastos con categoría `QUIMICO`, por destino. | Plátano $85, Cacao $30. |
| **Próximas fechas**: desde hoy en adelante, la más cercana primero. | Las que ya pasaron no salen. |
| **Últimas anotaciones**: las 5 más recientes. | |

Todo está en un solo método, `PanelController.armar`, y tiene pruebas automáticas.

---

## Qué guarda el bot

Lo guarda A desde el bot, en la misma base. Los nombres de los campos están acordados: no se cambian sin avisar.

### La ficha de la finca: `Finca` (al registrarse)

Se guarda con `FincaRepository.save(finca)`.

| Campo | Qué guarda | Ejemplo |
| --- | --- | --- |
| `fincaId` | Código difícil de adivinar. Va en el enlace del panel. | `sanjose-x4p9` |
| `nombre` | Nombre de la finca. Obligatorio. | Finca San José |
| `dueno` | Dueño. Puede quedar vacío. | José |
| `hectareas` | Hectáreas. Puede quedar vacío. | 12 |
| `produce` | Uno o varios de `CACAO`, `PLATANO`, `GANADO`. | `CACAO`, `GANADO` |

### Cada anotación: `Registro`

Se guarda con `RegistroRepository.save(registro)`.

| Campo | Qué guarda | Ejemplo |
| --- | --- | --- |
| `fincaId` | Código de la finca. Obligatorio. | `sanjose-x4p9` |
| `fecha` | Día en que pasó. Obligatorio. | 2026-12-19 |
| `destino` | `Cacao`, `Plátano`, `Ganado` o `Finca general`. Obligatorio. Los animales van como `Ganado`. | Ganado |
| `evento` | `GASTO`, `VENTA`, `VACUNA`, `PARTO` o `TRATAMIENTO`. Obligatorio. | VACUNA |
| `categoria` | `QUIMICO`, `SANIDAD`, `JORNAL` u `OTRO`. Puede quedar vacío. | SANIDAD |
| `monto` | Dólares. Vacío cuenta como $0. | 3 |
| `cantidad`, `unidad` | Cuánto y de qué (el panel aún no los usa). | 2, litros |
| `nota` | Texto corto que se lee en el panel. Aquí va el nombre del animal. | Vacuna a Lola |
| `proximaFecha` | Cuándo toca lo siguiente. Sale en "Próximas fechas". | 2027-01-19 |
| `estado` | `PENDIENTE` hasta que el agricultor confirma; luego `CONFIRMADO`. Obligatorio. | CONFIRMADO |

---

## La API

```
GET /api/panel?finca=CODIGO
```

- **200**: los datos del panel, ya calculados.
- **404**: el código no existe. No devuelve nada.

Respuesta con los datos de ejemplo (recortada):

```json
{
  "finca": { "fincaId": "sanjose-x4p9", "nombre": "Finca San José", "dueno": "José",
             "hectareas": 12, "produce": ["CACAO", "GANADO", "PLATANO"] },
  "total": 148,
  "balances": [ { "destino": "Cacao", "monto": 120 },
                { "destino": "Ganado", "monto": 43 },
                { "destino": "Plátano", "monto": -15 } ],
  "quimicos": [ { "destino": "Plátano", "monto": 85 },
                { "destino": "Cacao", "monto": 30 } ],
  "proximas": [ { "destino": "Ganado", "evento": "TRATAMIENTO", "nota": "Desparasitar a Lola",
                  "proximaFecha": "2026-12-20", "...": "..." } ],
  "ultimas":  [ "... las 5 anotaciones más recientes, con todos sus campos ..." ]
}
```

---

## Archivos del proyecto

```
├── pom.xml                          Versión de Java y librerías (Maven)
├── mvnw, mvnw.cmd, .mvn/            Maven incluido: no hace falta instalarlo
├── .env.example                     Plantilla del archivo .env (sin valores)
├── .env                             Código de la finca y claves. NO se sube a GitHub
├── data/                            La base de datos. Se crea sola. NO se sube a GitHub
└── src/
    ├── main/java/com/mifinca/
    │   ├── MiFincaApplication.java  Arranca todo
    │   ├── Finca.java               Ficha de la finca (tabla finca)
    │   ├── Registro.java            Una anotación (tabla registro)
    │   ├── FincaRepository.java     Guardar y buscar fincas
    │   ├── RegistroRepository.java  Guardar y buscar anotaciones
    │   ├── PanelController.java     La API /api/panel y todas las cuentas
    │   └── DatosEjemplo.java        Carga la Finca San José de ejemplo
    ├── main/resources/
    │   ├── application.properties   Configuración (puerto, base de datos)
    │   └── static/
    │       ├── index.html           El panel
    │       ├── sw.js                Guarda el panel en el teléfono para abrirlo sin internet
    │       └── qr.html              Página para imprimir el QR
    └── test/java/com/mifinca/
        └── PanelControllerTest.java Pruebas de las cuentas
```

---

## Cómo probarlo

### Lo que necesitas

- **Java 25** (JDK). Para ver cuál tienes: `java -version`.
- **Internet la primera vez**, para descargar Maven y las librerías.
- No hace falta instalar Maven ni una base de datos: el proyecto ya trae las dos cosas.

### 1. Descargar el proyecto

```powershell
git clone <enlace-del-repositorio>
cd <carpeta-del-proyecto>
```

### 2. Crear el archivo `.env`

Copia la plantilla y pon un código de finca inventado, difícil de adivinar:

```powershell
Copy-Item .env.example .env
```

Abre `.env` y deja la línea así, con tu propio código:

```
FINCA_ID=prueba-k3w8
```

### 3. Arrancar

En Windows (PowerShell):

```powershell
.\mvnw spring-boot:run
```

En Mac o Linux:

```bash
sh mvnw spring-boot:run
```

O en **IntelliJ IDEA**: abre la carpeta del proyecto y dale Run a `MiFincaApplication`.

La primera vez tarda unos minutos porque descarga todo. Está listo cuando aparece `Started MiFincaApplication`.

### 4. Abrir el panel

```
http://localhost:8081/?finca=prueba-k3w8
```

(cambia `prueba-k3w8` por el código que pusiste en `.env`).

Deberías ver la **Finca San José** de ejemplo:

- Balance total: **Gana $148**
- Cacao **gana $120**, Ganado **gana $43**, Plátano **pierde $15**
- Químicos: Plátano $85, Cacao $30
- Próxima fecha: Desparasitar a Lola, mañana

Prueba también un código equivocado, ej. `http://localhost:8081/?finca=otro`: debe decir "Enlace no válido".

### 5. Correr las pruebas automáticas

```powershell
.\mvnw test
```

Deben pasar las 4 pruebas (`Tests run: 4, Failures: 0`).

### 6. Simular un mensaje del bot, sin el bot

Así se ve cómo el panel se actualiza solo. Es la demo de la vacuna: Ganado baja de $43 a $40.

1. Deja el panel abierto en el navegador.
2. **Detén la aplicación** (Ctrl+C en la terminal, o Stop en IntelliJ). La base solo admite un programa a la vez.
   El panel mostrará "Sin conexión, reintentando" y se quedará con los números.
3. Guarda una vacuna de $3, como lo haría el bot (cambia `prueba-k3w8` por tu código):

   ```powershell
   java -cp "$env:USERPROFILE\.m2\repository\com\h2database\h2\2.5.252\h2-2.5.252.jar" org.h2.tools.Shell -url "jdbc:h2:file:./data/finca" -sql "INSERT INTO registro (finca_id, fecha, destino, evento, categoria, monto, nota, estado) VALUES ('prueba-k3w8', CURRENT_DATE, 'Ganado', 'VACUNA', 'SANIDAD', 3, 'Vacuna a Lola', 'CONFIRMADO')"
   ```

   En Mac o Linux la librería está en `~/.m2/repository/com/h2database/h2/2.5.252/h2-2.5.252.jar`.
4. **Vuelve a arrancar** la aplicación. En unos segundos, sin recargar la página, el panel muestra
   **Ganado gana $40**, **Gana $145** en total y "Vacuna a Lola" arriba en las últimas anotaciones.

### Volver a los datos de ejemplo

Detén la aplicación, borra la carpeta `data` y vuelve a arrancar. El panel vuelve a **Gana $148**.

---

## Enlace público y QR (para el teléfono)

La aplicación corre en una laptop. Para abrirla desde cualquier teléfono se usa un túnel de Cloudflare:

```powershell
cloudflared tunnel --url http://localhost:8081
```

Te da una dirección `https://....trycloudflare.com`. Abre `https://<esa-dirección>/qr.html?finca=<FINCA_ID>`
e imprime el QR. Si el túnel se reinicia, la dirección cambia y hay que hacer otro QR.

---

## Si algo falla

| Mensaje | Qué pasa | Qué hacer |
| --- | --- | --- |
| `Could not resolve placeholder 'FINCA_ID'` | No encuentra el archivo `.env` o `FINCA_ID` está vacío. | Crea el `.env` en la carpeta del proyecto (paso 2). En IntelliJ, la carpeta de trabajo debe ser la del proyecto. |
| `The file is locked` o `Port 8081 was already in use` | La aplicación ya está corriendo en otra ventana. | Cierra la otra (terminal o IntelliJ) y vuelve a arrancar. |
| `invalid target release: 25` o `release version 25 not supported` | Tu Java es más viejo que el 25. | Instala Java 25 o elígelo en IntelliJ (File → Project Structure → SDK). |
| El panel dice "Enlace no válido" | El código del enlace no es igual a `FINCA_ID`. | Revisa el `?finca=` del enlace. |
| El panel se ve con otra letra | No cargó Google Fonts (sin internet). | No afecta los datos. |

---

## Lo que no hace (todavía)

Fuera del alcance de la hackathon: inicio de sesión, editar o borrar anotaciones desde el panel, filtros por fecha
y modo oscuro. El bot funciona en Telegram como prototipo; WhatsApp es la fase siguiente.

## Equipo

- **A**: bot de Telegram, IA, mensajes de voz y guardado en la base.
- **B**: panel web, API del panel, datos de ejemplo, QR y presentación.
