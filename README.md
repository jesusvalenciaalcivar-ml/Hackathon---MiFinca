# Mi Finca al Día

El agricultor le cuenta a un bot de Telegram, escribiendo o por voz, lo que gasta, vende y hace en su finca.
Una IA convierte el mensaje en datos, el agricultor confirma, y un **panel web** le muestra qué cultivo o animal
le deja plata y cuál le hace perder.

> Proyecto de hackathon (19 de diciembre de 2026). La finca de ejemplo, San José, es **ficticia**.

Esta es la versión unida: el bot y el panel corren en **un solo programa**, con **una sola base de datos**.
Hecho con Spring Boot 4.2.1, Java 21 y H2. El panel es una página HTML sin frameworks.

## Qué hace

**El bot de Telegram**
- Registra a cada persona: cédula ecuatoriana válida y sin repetir, finca, dueño, hectáreas y qué produce.
- Permite varias fincas por persona. Con `/fincas` se cambia de una a otra.
- Entiende texto y notas de voz: ventas, gastos, cosechas, vacunas, partos, tratamientos y trabajos de cacao,
  plátano y ganado.
- Siempre pregunta "¿Está bien así?" antes de guardar.
- Si falla el internet, los mensajes esperan en una cola y no se pierden.
- **La IA nunca hace cuentas**: solo convierte la frase en datos.

**El panel web**
- Balance total, qué deja plata, cosecha del mes y gasto en químicos.
- Cuidado de la tierra, trabajos del mes, plagas y enfermedades.
- Próximas fechas y últimas anotaciones.
- Se actualiza cada 3 segundos y muestra los últimos datos si se va la conexión. Abrir la página sin internet
  solo funciona desde `https` o `localhost`.

**El acceso**
- Al escribir `panel`, el bot da un enlace que sirve **una sola vez** y vence en **20 minutos**.
- Después queda una sesión de 7 días en ese teléfono, o hasta tocar Salir.
- Cada persona ve solo sus fincas. La de ejemplo es pública.

## Cómo probarlo

Necesitas Java 21 o más nuevo (JDK) e internet la primera vez.

```powershell
.\mvnw.cmd spring-boot:run
```

Abre <http://localhost:8090/?finca=sanjose-7k2m>. Debe decir **Gana $148**.

Para probar solo el panel no hacen falta claves. Para encender el bot, copia `secretos.properties.ejemplo` con el
nombre `secretos.properties` y pon tus claves. Ese archivo **no se sube a GitHub**. Cada token de Telegram puede
estar encendido en una sola computadora a la vez.

Pruebas automáticas:

```powershell
.\mvnw.cmd test
```

## La API

| Ruta | Qué hace |
| --- | --- |
| `GET /api/panel?finca=CODIGO` | Datos del panel. 401 sin sesión, 404 si la finca no es suya. |
| `GET /api/fincas` | Fincas de quien tiene la sesión abierta. |
| `POST /api/entrar` | Cambia el enlace del bot por una sesión. |
| `POST /api/salir` | Cierra la sesión. |

Los campos y las tablas están explicados en [PARA-B.txt](PARA-B.txt).

## Dónde está cada cosa

```
src/main/java/com/hackaton/finca/   Bot, IA, registro, accesos, cuentas y API
src/main/resources/static/          Panel: index.html, entrar.html, qr.html, sw.js
src/test/java/com/hackaton/finca/   Pruebas
```

## Lo que todavía no hace

- Comprobar que la cédula sea de quien la escribe: solo revisa que el número sea válido.
- Cifrar la cédula en la base, y PIN o contraseña.
- Editar o borrar anotaciones desde el panel: por ahora se hace en el bot, con `/anotaciones`.

## Equipo

- **A**: bot de Telegram, IA, voz, registro, accesos y base de datos.
- **B**: panel web, API original del panel, datos de ejemplo, QR y presentación.
