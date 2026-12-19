package com.hackaton.finca;

import static org.assertj.core.api.Assertions.assertThat;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.math.BigDecimal;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.Executors;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Recorre el bot completo contra un Telegram y un Groq simulados: no usa claves ni internet. */
@SpringBootTest
class MiFincaApplicationTests {

  private static final String TOKEN = "123:PRUEBA";
  private static final String FINCA = "finca-prueba";
  private static long chat = 77;
  private static final JsonMapper JSON = JsonMapper.builder().build();
  private static final BlockingQueue<Map<String, Object>> ENTRADA = new LinkedBlockingQueue<>();
  private static final BlockingQueue<JsonNode> SALIDA = new LinkedBlockingQueue<>();
  private static final AtomicLong NUMERO = new AtomicLong(1);
  private static volatile List<Map<String, Object>> respuestaIa = List.of();
  private static volatile boolean respondePregunta;
  private static volatile String peticionIa = "";
  private static volatile int estadoIa = 200;
  private static volatile boolean acuseRechazado;
  private static volatile int enviosAntesDeFallar = -1;
  private static volatile String audioRecibido = "";
  private static HttpServer servidor;

  @Autowired RegistroRepository repo;
  @Autowired EntradaRepository entradas;
  @Autowired UsuarioRepository usuarios;
  @Autowired FincaRepository fincas;
  @Autowired PanelController panel;
  @Autowired AccesoServicio accesos;
  @Autowired AccesoRepository accesosGuardados;
  @Autowired FincaServicio propias;

  @DynamicPropertySource
  static void propiedades(DynamicPropertyRegistry p) throws IOException {
    servidor = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
    servidor.setExecutor(Executors.newCachedThreadPool(r -> {
      Thread t = new Thread(r);
      t.setDaemon(true);
      return t;
    }));
    servidor.createContext("/bot" + TOKEN + "/", MiFincaApplicationTests::telegram);
    servidor.createContext("/file/bot" + TOKEN + "/voice/nota.oga",
        x -> responder(x, 200, "BYTES-AUDIO".getBytes(StandardCharsets.UTF_8)));
    servidor.createContext("/groq/chat/completions", x -> {
      peticionIa = new String(x.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
      responder(x, estadoIa, JSON.writeValueAsBytes(Map.of("choices", List.of(
          Map.of("message", Map.of("content", JSON.writeValueAsString(
              Map.of("respondePregunta", respondePregunta, "anotaciones", respuestaIa))))))));
    });
    servidor.createContext("/groq/audio/transcriptions", x -> {
      audioRecibido = new String(x.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
      responder(x, 200, JSON.writeValueAsBytes(Map.of("text", "Le puse la vacuna a la Lola")));
    });
    servidor.start();
    String base = "http://localhost:" + servidor.getAddress().getPort();
    p.add("app.telegram.url", () -> base);
    p.add("app.telegram.token", () -> TOKEN);
    p.add("app.groq.url", () -> base + "/groq");
    p.add("app.groq.clave", () -> "clave-prueba");
    p.add("app.reintento-ms", () -> "200");
    p.add("app.finca", () -> FINCA);
    p.add("app.panel-url", () -> "https://panel.example");
    p.add("spring.datasource.url", () -> "jdbc:h2:mem:prueba;DB_CLOSE_DELAY=-1");
  }

  @AfterAll
  static void apagar() {
    servidor.stop(0);
  }

  @BeforeEach
  void limpiar() {
    chat++; // Cada prueba usa un chat nuevo, sin preguntas pendientes de la anterior.
    repo.deleteAll();
    Usuario u = new Usuario(chat);
    u.setFincaCodigo(FINCA);
    u.setPaso(Usuario.LISTO);
    usuarios.save(u);
    SALIDA.clear();
    acuseRechazado = false;
    enviosAntesDeFallar = -1;
    respondePregunta = false;
    estadoIa = 200;
  }

  @Test
  void vacunaConfirmadaCambiaElBalance() throws Exception {
    guardado("Lola", "VENTA", "43", null);
    ia("Lola", "VACUNA", "SANIDAD", 3);
    escribir("Le puse la vacuna a la Lola, 3 dólares");

    JsonNode pregunta = esperar("sendMessage");
    assertThat(texto(pregunta)).contains("¿Está bien así?", "Vacunaste a Lola", "Costó $3");
    String ok = boton(pregunta, 0);
    assertThat(balance()).contains("Ganado: vas ganando $43");

    tocar(ok, chat);
    assertThat(texto(esperar("editMessageText"))).contains("Listo, ya lo anoté");
    assertThat(balance()).contains("Ganado: vas ganando $40", "En total: vas ganando $40");
  }

  @Test
  void rechazarNoGuardaNada() throws Exception {
    ia("Lola", "VACUNA", "SANIDAD", 3);
    escribir("vacuna");
    tocar(boton(esperar("sendMessage"), 1), chat);
    assertThat(texto(esperar("editMessageText"))).contains("No lo anoté");
    assertThat(repo.count()).isZero();
  }

  @Test
  void botonAntiguoTambienGuarda() throws Exception {
    ia("Lola", "VACUNA", "SANIDAD", 3);
    escribir("vacuna");
    String ok = boton(esperar("sendMessage"), 0);
    acuseRechazado = true;
    tocar(ok, chat);
    assertThat(texto(esperar("editMessageText"))).contains("Listo, ya lo anoté");
    assertThat(balance()).contains("Ganado: vas perdiendo $3");
  }

  @Test
  void otroChatNoPuedeConfirmar() throws Exception {
    ia("Lola", "VACUNA", "SANIDAD", 3);
    escribir("vacuna");
    tocar(boton(esperar("sendMessage"), 0), 999);
    assertThat(balance()).contains("Todavía no hay ventas ni gastos");
  }

  @Test
  void quienHablaPocoSoloRespondeLoQueFalta() throws Exception {
    ia(null, "GASTO", "OTRO", 10);
    escribir("Gasté 10");
    assertThat(texto(esperar("sendMessage"))).contains("el gasto de $10", "¿Para qué fue?");

    ia("Cacao", "GASTO", "OTRO", 10);
    respondePregunta = true;
    escribir("cacao");
    JsonNode pregunta = esperar("sendMessage");
    assertThat(peticionIa).contains("dejó incompleta", "¿Para qué fue?");
    tocar(boton(pregunta, 0), chat);
    esperar("editMessageText");
    assertThat(balance()).contains("Cacao: vas perdiendo $10");
  }

  @Test
  void siNoSeSabeSiVendioOGastoPregunta() throws Exception {
    ia("Cacao", null, null, 50);
    escribir("cacao 50");
    assertThat(texto(esperar("sendMessage"))).contains("lo de $50 de cacao", "¿Eso lo vendiste, lo gastaste o lo cosechaste?");
    assertThat(repo.count()).isZero();
  }

  @Test
  void siCambiaDeTemaAvisaLoQueNoAnoto() throws Exception {
    ia(null, "GASTO", "OTRO", 10);
    escribir("Gasté 10");
    esperar("sendMessage");
    ia("Lola", "VACUNA", "SANIDAD", 3);
    escribir("Lola vacuna 3");
    assertThat(texto(esperar("sendMessage"))).contains("no anoto el gasto de $10");
    assertThat(texto(esperar("sendMessage"))).contains("Vacunaste a Lola");
  }

  @Test
  void quienHablaMuchoObtieneVariasAnotaciones() throws Exception {
    respuestaIa = List.of(item("Lola", "VACUNA", "SANIDAD", 3), item("Cacao", "VENTA", "OTRO", 50),
        item("Plátano", "GASTO", "QUIMICO", null));
    escribir("Mire, hoy fue un día largo...");
    assertThat(texto(esperar("sendMessage"))).contains("Entendí 2 cosas");
    assertThat(texto(esperar("sendMessage"))).contains("Vacunaste a Lola", "Costó $3");
    assertThat(texto(esperar("sendMessage"))).contains("Vendiste cacao por $50");
    assertThat(texto(esperar("sendMessage"))).contains("me falta algo", "¿Cuántos dólares fueron?");
  }

  @Test
  void unSaludoNoSeAnota() throws Exception {
    respuestaIa = List.of();
    escribir("Hola");
    assertThat(texto(esperar("sendMessage"))).contains("Soy tu cuaderno");
    assertThat(repo.count()).isZero();
  }

  @Test
  void audioSigueElMismoFlujo() throws Exception {
    ia("Lola", "VACUNA", "SANIDAD", 3);
    mensaje(Map.of("voice", Map.of("file_id", "abc", "duration", 4)));
    assertThat(texto(esperar("sendMessage"))).contains("🎤 Te escuché");
    assertThat(texto(esperar("sendMessage"))).contains("Vacunaste a Lola");
    assertThat(audioRecibido).contains("audio.ogg", "BYTES-AUDIO", "whisper-large-v3-turbo");
  }

  @Test
  void siLaIaSeSaturaLosMensajesEsperanYNoSePierden() throws Exception {
    estadoIa = 429;
    ia("Lola", "VACUNA", "SANIDAD", 3);
    for (int i = 0; i < 4; i++) {
      mensaje(Map.of("voice", Map.of("file_id", "abc", "duration", 4)));
    }
    assertThat(texto(esperar("sendMessage"))).contains("está guardado");
    assertThat(balance()).contains("Todavía no hay ventas ni gastos"); // Los comandos siguen respondiendo.
    assertThat(entradas.count()).isEqualTo(4);

    estadoIa = 200;
    for (int i = 0; i < 4; i++) {
      assertThat(texto(esperar("sendMessage"))).contains("🎤 Te escuché");
      assertThat(texto(esperar("sendMessage"))).contains("Vacunaste a Lola");
    }
    Thread.sleep(500);
    assertThat(entradas.count()).isZero();
    assertThat(SALIDA).isEmpty();
  }

  @Test
  void siSeCortaAlResponderNoDuplica() throws Exception {
    respuestaIa = List.of(item("Lola", "VACUNA", "SANIDAD", 3), item("Cacao", "VENTA", "OTRO", 50));
    enviosAntesDeFallar = 2; // Pasan el aviso y la primera confirmación; falla la segunda.
    escribir("dos cosas");
    for (int i = 0; i < 2; i++) {
      esperar("sendMessage");
    }
    String texto;
    do {
      texto = texto(esperar("sendMessage"));
    } while (!texto.contains("Vendiste cacao"));
    Thread.sleep(500);
    assertThat(repo.count()).isEqualTo(2);
  }

  @Test
  void unMensajeImposibleNoBloqueaLaCola() throws Exception {
    estadoIa = 400;
    escribir("algo raro");
    assertThat(texto(esperar("sendMessage"))).contains("está guardado");
    assertThat(texto(esperar("sendMessage"))).contains("no pude entender uno de tus mensajes");
    estadoIa = 200;
    ia("Lola", "VACUNA", "SANIDAD", 3);
    escribir("Lola vacuna 3");
    assertThat(texto(esperar("sendMessage"))).contains("Vacunaste a Lola");
  }

  @Test
  void usaElDiaDelMensajeAunqueSeProceseDespues() throws Exception {
    LocalDate ayer = LocalDate.now().minusDays(1);
    ia("Lola", "VACUNA", "SANIDAD", 3);
    mensaje(Map.of("text", "Lola vacuna 3", "date",
        ayer.atTime(12, 0).atZone(java.time.ZoneId.systemDefault()).toEpochSecond()));
    esperar("sendMessage");
    assertThat(repo.findAll().getFirst().getFecha()).isEqualTo(ayer);
  }

  @Test
  void recordatorioYPanel() throws Exception {
    guardado("Lola", "TRATAMIENTO", null, LocalDate.now().plusDays(1));
    escribir("/demo");
    assertThat(texto(esperar("sendMessage"))).contains("mañana", "Lola");
    escribir("/panel");
    assertThat(texto(esperar("sendMessage"))).contains("https://panel.example/?finca=" + FINCA);
  }

  @Test
  void usuarioNuevoRegistraSuFinca() throws Exception {
    usuarios.deleteById(chat);
    escribir("/start");
    assertThat(texto(esperar("sendMessage"))).contains("Bienvenido");
    JsonNode permiso = esperar("sendMessage");
    assertThat(texto(permiso)).contains("número de cédula", "permiso");
    tocar(boton(permiso, 0), chat);
    assertThat(texto(esperar("sendMessage"))).contains("Escribe tu número de cédula");
    mensaje(Map.of("voice", Map.of("file_id", "v1", "duration", 3)));
    assertThat(texto(esperar("sendMessage"))).contains("no me la digas por audio");
    escribir("1234567890");
    assertThat(texto(esperar("sendMessage"))).contains("no es de una cédula ecuatoriana");
    String cedula = cedula();
    escribir(cedula);
    assertThat(texto(esperar("sendMessage"))).contains("terminada en " + cedula.substring(6), "¿Cómo se llama tu finca?")
        .doesNotContain(cedula);
    esperar("deleteMessage"); // La cédula no queda en el chat.
    escribir("Mi finca se llama La Esperanza.");
    assertThat(texto(esperar("sendMessage"))).contains("¿Cómo se llama el dueño");
    colaVacia();
    escribir("/balance"); // A mitad del registro repite la pregunta.
    assertThat(texto(esperar("sendMessage"))).contains("terminemos tu registro", "dueño");
    escribir("me llamo Rosa Vera");
    assertThat(texto(esperar("sendMessage"))).contains("¿Cuántas hectáreas");
    escribir("bastantes");
    assertThat(texto(esperar("sendMessage"))).contains("No te entendí el número");
    escribir("dos y media");
    JsonNode productos = esperar("sendMessage");
    assertThat(texto(productos)).contains("¿Qué produce tu finca?");

    colaVacia();
    tocar("prod:fin", chat);
    assertThat(texto(esperar("sendMessage"))).contains("al menos una");
    tocar("prod:platano", chat);
    assertThat(esperar("editMessageText").toString()).contains("✅ 🍌 Plátano", "⬜ 🍫 Cacao");
    tocar("prod:ganado", chat);
    esperar("editMessageText");
    tocar("prod:fin", chat);
    assertThat(texto(esperar("sendMessage"))).contains(
        "Finca La Esperanza", "Rosa Vera", "Hectáreas: 2.5", "Plátano, Ganado (2 de 3)", "¿Tienes otra finca?");

    Finca f = fincas.findByChatIdOrderByNombre(chat).getFirst();
    assertThat(f.getCodigo()).matches("laesperanza-[a-z0-9]{8}");

    ia("canela", "VACUNA", "SANIDAD", 3);
    escribir("vacuné a canela, 3");
    tocar(boton(esperar("sendMessage"), 0), chat);
    esperar("editMessageText");
    assertThat(balance()).contains("Finca La Esperanza", "Ganado: vas perdiendo $3");
  }

  @Test
  void registroRespondidoConPalabrasOConTresProductos() throws Exception {
    usuarios.deleteById(chat);
    escribir("Le puse la vacuna a la Lola");
    assertThat(texto(esperar("sendMessage"))).contains("Bienvenido");
    esperar("sendMessage");
    for (String r : List.of("sí, acepto", cedula(), "El Porvenir", "Luis", "no sé")) {
      escribir(r);
      esperar("sendMessage");
    }
    escribir("plátano, cacao y vacas");
    assertThat(texto(esperar("sendMessage"))).contains("Hectáreas: sin anotar", "(3 de 3)");
  }

  @Test
  void cadaFincaVeSoloLoSuyo() throws Exception {
    guardado("Lola", "VENTA", "43", null);
    Finca f = new Finca("otra-" + chat, chat, "Otra");
    f.setCacao(true);
    fincas.save(f);
    Usuario u = usuarios.findById(chat).orElseThrow();
    u.setFincaCodigo(f.getCodigo());
    u.setCedula(cedula());
    usuarios.save(u);
    assertThat(balance()).contains("Todavía no hay ventas ni gastos");

    ia("Lola", "VACUNA", "SANIDAD", 3); // Esta finca no tiene ganado.
    escribir("vacuna a Lola");
    assertThat(texto(esperar("sendMessage"))).contains("¿Para qué fue? Cacao, Finca general.");

    escribir("/start " + FINCA);
    assertThat(texto(esperar("sendMessage"))).contains("finca de ejemplo");
    assertThat(balance()).contains("Ganado: vas ganando $43");
    escribir("/registro");
    assertThat(texto(esperar("sendMessage"))).contains("Volviste a tu finca", "Finca Otra");
  }

  @Test
  void registraCosechasYLasSuma() throws Exception {
    for (int i = 0; i < 2; i++) {
      // La IA puede poner el cultivo en "producto"; el monto de una cosecha se ignora.
      Map<String, Object> m = item(null, "COSECHA", "OTRO", 99);
      m.put("producto", "cacao");
      m.put("cantidad", 1);
      m.put("unidad", "quintal");
      respuestaIa = List.of(m);
      escribir("Hoy coseché 1 quintal de cacao");
      JsonNode pregunta = esperar("sendMessage");
      assertThat(texto(pregunta)).contains("Cosechaste 1 quintal de cacao", "Hoy");
      tocar(boton(pregunta, 0), chat);
      esperar("editMessageText");
    }
    escribir("/cosecha");
    assertThat(texto(esperar("sendMessage"))).contains("Cacao: 2 quintales");
    assertThat(balance()).contains("Todavía no hay ventas ni gastos");
  }

  @Test
  void laLecheNoSeConfundeConVenderElGanado() throws Exception {
    Map<String, Object> m = item("Ganado", "COSECHA", "OTRO", null);
    m.put("cantidad", 20);
    m.put("unidad", "litro");
    m.put("nota", "ordeñé 20 litros");
    respuestaIa = List.of(m);
    escribir("hoy ordeñé 20 litros");
    assertThat(texto(esperar("sendMessage"))).contains("Sacaste 20 litros de leche");
    Map<String, Object> venta = item(null, "VENTA", "OTRO", 12);
    venta.put("nota", "venta de leche");
    respuestaIa = List.of(venta);
    escribir("vendí leche en 12");
    assertThat(texto(esperar("sendMessage"))).contains("Vendiste leche").doesNotContain("Vendiste ganado");
  }

  @Test
  void avisaSiUnProductoDePlantasVaEnUnAnimal() throws Exception {
    Map<String, Object> m = item("Lola", "VACUNA", "SANIDAD", null);
    m.put("producto", "lifosato");
    m.put("cantidad", 3);
    m.put("unidad", "ml");
    m.put("momento", "en la mañana");
    respuestaIa = List.of(m);
    escribir("vacuné a Lola en la mañana con lifosato");
    assertThat(texto(esperar("sendMessage"))).contains("Producto: lifosato", "Dosis: 3 ml",
        "Hoy, en la mañana", "¡Ojo!", "no para animales");

    m.put("producto", "aftosa");
    escribir("vacuné a Lola con aftosa");
    assertThat(texto(esperar("sendMessage"))).contains("Producto: aftosa").doesNotContain("¡Ojo!");
  }

  @Test
  void lasPalabrasDelAgricultorNoRompenElFormato() throws Exception {
    Map<String, Object> m = item("Cacao", "ACTIVIDAD", "OTRO", null);
    m.put("nota", "poda <b> & limpieza");
    respuestaIa = List.of(m);
    escribir("podé");
    JsonNode envio = esperar("sendMessage");
    assertThat(envio.path("text").asString("")).contains("<b>Trabajo en cacao: poda &lt;b&gt; &amp; limpieza</b>");
  }

  @Test
  void pideElPanelConSusPalabrasYVeLoQueAnoto() throws Exception {
    escribir("Quiero ver mis datos");
    assertThat(texto(esperar("sendMessage"))).contains("https://panel.example/?finca=" + FINCA);

    guardado("Lola", "VENTA", "43", null);
    ia("Lola", "VACUNA", "SANIDAD", 3);
    escribir("vacuna a Lola, 3");
    JsonNode pregunta = esperar("sendMessage");
    assertThat(panel.panel(FINCA, null).getBody().total()).isEqualByComparingTo("43"); // Sin confirmar no cuenta.
    tocar(boton(pregunta, 0), chat);
    esperar("editMessageText");
    assertThat(panel.panel(FINCA, null).getBody().total()).isEqualByComparingTo("40");
    assertThat(balance()).contains("En total: vas ganando $40");
    assertThat(panel.panel("otro-codigo", null).getStatusCode().value()).isEqualTo(401);

    for (String si : List.of("panel", "el panel", "Mándame el link por favor", "quiero ver la página web", "¿me muestras mis cuentas?")) {
      assertThat(BotServicio.pidePanel(si)).as(si).isTrue();
    }
    for (String no : List.of("compré un panel en 30", "quiero cambiar mis datos", "vendí cacao", "podé el cacao")) {
      assertThat(BotServicio.pidePanel(no)).as(no).isFalse();
    }
  }

  @Test
  void guardaElTrabajoExactoConSusDetalles() throws Exception {
    Map<String, Object> m = item(null, null, "OTRO", null); // Sin destino ni tipo: el enfunde ya lo dice todo.
    m.put("labor", "Enfunde");
    m.put("lote", "lote 2");
    m.put("personas", 3);
    respuestaIa = List.of(m);
    escribir("enfundé el lote 2 con 3 personas");
    JsonNode pregunta = esperar("sendMessage");
    assertThat(texto(pregunta)).contains("Enfunde de plátano", "Lote 2", "3 personas");
    assertThat(peticionIa).contains("Deshije", "Retiro de mazorcas enfermas", "Cambio de potrero");
    tocar(boton(pregunta, 0), chat);
    esperar("editMessageText");
    escribir("/trabajos");
    assertThat(texto(esperar("sendMessage"))).contains("Plátano", "Enfunde: 1 vez");

    Map<String, Object> d = item("Lola", "ACTIVIDAD", "SANIDAD", 5); // El catálogo corrige el tipo y no pierde el costo.
    d.put("labor", "Desparasitación");
    d.put("problema", "garrapatas");
    respuestaIa = List.of(d);
    escribir("desparasité a Lola, 5");
    assertThat(texto(esperar("sendMessage"))).contains("Le diste tratamiento a Lola", "desparasitación", "garrapatas", "Costó $5");

    Map<String, Object> v = item("Cacao", "VENTA", "OTRO", 90);
    v.put("presentacion", "en baba");
    v.put("labor", "Inventado"); // Un trabajo fuera del catálogo se descarta.
    respuestaIa = List.of(v);
    escribir("vendí cacao en baba, 90");
    assertThat(texto(esperar("sendMessage"))).contains("Vendiste cacao en baba por $90").doesNotContain("Inventado");
  }

  @Test
  void unaPersonaConDosFincasCambiaEntreEllas() throws Exception {
    Finca a = conFinca("Norte");
    tocar("otra:si", chat);
    assertThat(texto(esperar("sendMessage"))).contains("otra finca", "¿Cómo se llama tu finca?");
    colaVacia();
    escribir("norte");
    assertThat(texto(esperar("sendMessage"))).contains("Ya tienes una finca con ese nombre");
    escribir("Sur");
    assertThat(texto(esperar("sendMessage"))).contains("¿Cuántas hectáreas"); // No repite la pregunta del dueño.
    escribir("3");
    esperar("sendMessage");
    escribir("cacao");
    assertThat(texto(esperar("sendMessage"))).contains("Finca Sur", "Ana");
    escribir("no, solo esa");
    esperar("sendMessage");
    colaVacia();

    ia("Cacao", "VENTA", "OTRO", 50);
    escribir("vendí 50 de cacao");
    JsonNode pregunta = esperar("sendMessage");
    assertThat(texto(pregunta)).contains("Finca Sur");
    tocar(boton(pregunta, 0), chat);
    esperar("editMessageText");

    escribir("/fincas");
    JsonNode lista = esperar("sendMessage");
    assertThat(lista.toString()).contains("🏡 Finca Norte", "✅ Finca Sur", "Agregar otra finca");
    tocar("finca:" + a.getCodigo(), chat);
    assertThat(texto(esperar("sendMessage"))).contains("Ahora estás en Finca Norte");
    assertThat(balance()).contains("Todavía no hay ventas ni gastos");
    assertThat(propias.propias(chat)).hasSize(2);
  }

  @Test
  void elEnlaceSirveUnaVezYSoloMuestraLasFincasPropias() throws Exception {
    Finca mia = conFinca("Mia");
    Finca ajena = new Finca("ajena-" + chat, 999L, "Ajena");
    ajena.setCacao(true);
    fincas.save(ajena);

    escribir("quiero ver mis datos");
    String texto = texto(esperar("sendMessage"));
    assertThat(texto).contains("https://panel.example/entrar.html#", "20 minutos").doesNotContain(mia.getCodigo());
    String codigo = texto.replaceAll("(?s).*#([0-9a-f]{64}).*", "$1");
    assertThat(codigo).hasSize(64);
    assertThat(accesosGuardados.findById(codigo)).isEmpty(); // En la base solo está su huella.

    String sesion = accesos.canjear(codigo).orElseThrow();
    assertThat(accesos.canjear(codigo)).isEmpty();
    assertThat(panel.panel("", sesion).getBody().finca().nombre()).isEqualTo("Finca Mia");
    assertThat(panel.panel(mia.getCodigo(), sesion).getStatusCode().value()).isEqualTo(200);
    assertThat(panel.panel(ajena.getCodigo(), sesion).getStatusCode().value()).isEqualTo(404);
    assertThat(panel.panel(mia.getCodigo(), null).getStatusCode().value()).isEqualTo(401);
    assertThat(panel.panel(mia.getCodigo(), "inventada").getStatusCode().value()).isEqualTo(401);
    accesos.cerrar(sesion);
    assertThat(panel.panel("", sesion).getStatusCode().value()).isEqualTo(401);

    String vencido = accesos.crearEnlace(chat);
    accesosGuardados.findAll().forEach(x -> accesosGuardados.save(
        new Acceso(x.getId(), x.getChatId(), x.getTipo(), java.time.Instant.now().minusSeconds(1))));
    assertThat(accesos.canjear(vencido)).isEmpty();

    tocar("finca:" + ajena.getCodigo(), chat); // Un botón falsificado no abre la finca de otro.
    escribir("/finca");
    assertThat(texto(esperar("sendMessage"))).contains("Finca Mia");
  }

  @Test
  void laCedulaNoSeRepiteYQuienNoLaTieneDebeDarla() throws Exception {
    conFinca("Antigua");
    String usada = usuarios.findById(chat).orElseThrow().getCedula();
    chat++;
    Finca vieja = new Finca("vieja-" + chat, chat, "Vieja");
    vieja.setCacao(true);
    fincas.save(vieja);
    Usuario u = new Usuario(chat); // Registrado antes de que se pidiera la cédula.
    u.setFincaCodigo(vieja.getCodigo());
    u.setPaso(Usuario.LISTO);
    usuarios.save(u);

    escribir("/balance");
    tocar(boton(esperar("sendMessage"), 0), chat);
    assertThat(texto(esperar("sendMessage"))).contains("Escribe tu número de cédula");
    escribir(usada);
    assertThat(texto(esperar("sendMessage"))).contains("ya tiene una cuenta");
    escribir(cedula());
    assertThat(texto(esperar("sendMessage"))).contains("Ya puedes seguir usando");
    colaVacia();
    escribir("/finca");
    assertThat(texto(esperar("sendMessage"))).contains("Finca Vieja");
  }

  @Test
  void corrigeSoloElDatoQueEstaMal() throws Exception {
    Finca f = conFinca("Mia");
    f.setHectareas(new BigDecimal("23"));
    fincas.save(f);
    escribir("/registro");
    JsonNode menu = esperar("sendMessage");
    assertThat(texto(menu)).contains("¿Qué dato está mal?");
    tocar(boton(menu, 1), chat);
    assertThat(texto(esperar("sendMessage"))).contains("nombre y apellido");
    colaVacia();
    escribir("Jesús Alcívar");
    assertThat(texto(esperar("sendMessage"))).contains("Corregido", "Finca Mia", "Jesús Alcívar", "Hectáreas: 23");
    colaVacia();

    escribir("las hectáreas están mal"); // Sin comandos también.
    assertThat(texto(esperar("sendMessage"))).contains("¿Cuántas hectáreas");
    colaVacia();
    escribir("5");
    assertThat(texto(esperar("sendMessage"))).contains("Corregido", "Hectáreas: 5", "Jesús Alcívar");
    colaVacia();

    tocar("corregir:productos", chat);
    esperar("sendMessage");
    tocar("prod:ganado", chat);
    esperar("editMessageText");
    tocar("prod:fin", chat);
    assertThat(texto(esperar("sendMessage"))).contains("Corregido", "Cacao, Ganado").doesNotContain("otra finca");

    escribir("/registro");
    esperar("sendMessage");
    ia("Cacao", "VENTA", "OTRO", 50);
    escribir("vendí 50 de cacao"); // Deja el menú sin tocar y sigue anotando.
    assertThat(texto(esperar("sendMessage"))).contains("¿Está bien así?");

    for (String si : List.of("mi apellido está mal", "el registro está mal", "quiero corregir mis datos", "Me equivoqué en el nombre")) {
      assertThat(FincaServicio.pideCorregir(si)).as(si).isTrue();
    }
    for (String no : List.of("la vaca está mal", "cambié la cerca", "vendí 50 de cacao", "quiero ver mis datos")) {
      assertThat(FincaServicio.pideCorregir(no)).as(no).isFalse();
    }
  }

  @Test
  void elAudioDelRegistroMuestraLoQueEscucho() throws Exception {
    Usuario u = usuarios.findById(chat).orElseThrow();
    u.setCedula(cedula());
    u.setFincaCodigo(null);
    u.setPaso(Usuario.NOMBRE);
    usuarios.save(u);
    mensaje(Map.of("voice", Map.of("file_id", "abc", "duration", 2)));
    assertThat(texto(esperar("sendMessage"))).contains("Te escuché");
    assertThat(texto(esperar("sendMessage"))).contains("¿Cómo se llama el dueño");
    assertThat(audioRecibido).contains("Alcívar");
  }

  @Test
  void corrigeUnaAnotacionGuardada() throws Exception {
    ia("Cacao", "VENTA", "OTRO", 50);
    escribir("vendí cacao en 50");
    tocar(boton(esperar("sendMessage"), 0), chat);
    JsonNode listo = esperar("editMessageText");
    assertThat(listo.toString()).contains("Corregir", "Borrar");
    long id = repo.findAll().getFirst().getId();

    tocar("edi:" + id, 999); // Otra persona no puede.
    assertThat(texto(esperar("sendMessage"))).contains("ya cambió o se borró");
    tocar("edi:" + id, chat);
    assertThat(texto(esperar("sendMessage"))).contains("¿Qué está mal?", "Vendiste cacao por $50");
    ia("Cacao", "VENTA", "OTRO", 60);
    respondePregunta = true;
    escribir("fueron 60");
    JsonNode cambio = esperar("sendMessage");
    assertThat(peticionIa).contains("está corrigiendo esta anotación");
    assertThat(texto(cambio)).contains("Quedaría así", "$60");
    assertThat(balance()).contains("vas ganando $50"); // Hasta confirmar, vale la original.
    tocar(boton(cambio, 0), chat);
    assertThat(texto(esperar("editMessageText"))).contains("ya lo corregí");
    assertThat(balance()).contains("En total: vas ganando $60");
    assertThat(repo.count()).isEqualTo(1);

    tocar("edi:" + repo.findAll().getFirst().getId(), chat);
    esperar("sendMessage");
    colaVacia();
    escribir("nada");
    assertThat(texto(esperar("sendMessage"))).contains("No cambié nada");
  }

  @Test
  void borraUnaAnotacionSoloSiConfirma() throws Exception {
    guardado("Lola", "VENTA", "43", null); // De ejemplo: no es suya.
    ia("Cacao", "VENTA", "OTRO", 50);
    escribir("vendí cacao en 50");
    tocar(boton(esperar("sendMessage"), 0), chat);
    esperar("editMessageText");

    escribir("quiero borrar una anotación");
    JsonNode lista = esperar("sendMessage");
    assertThat(lista.toString()).contains("Vendiste cacao por $50").doesNotContain("$43");
    tocar(boton(lista, 0), chat);
    JsonNode detalle = esperar("editMessageText");
    String id = boton(detalle, 0).substring(4);
    tocar("bor:" + id, chat);
    assertThat(texto(esperar("editMessageText"))).contains("¿Seguro que la borro?");
    assertThat(repo.count()).isEqualTo(2);
    tocar("bsi:" + id, chat);
    assertThat(texto(esperar("editMessageText"))).contains("Borrada");
    assertThat(repo.count()).isEqualTo(1);
    tocar("bsi:" + id, chat); // Tocar dos veces no rompe nada.
    assertThat(texto(esperar("sendMessage"))).contains("ya cambió o se borró");

    for (String si : List.of("borra lo último", "quiero editar mis anotaciones", "corregir la última venta", "quiero borrar algo")) {
      assertThat(BotServicio.pideEditar(si)).as(si).isTrue();
    }
    for (String no : List.of("vendí cacao", "quiero corregir mis datos", "cambié la cerca", "quiero ver mis anotaciones")) {
      assertThat(BotServicio.pideEditar(no)).as(no).isFalse();
    }
  }

  @Test
  void validaCedulasEcuatorianas() {
    String buena = cedula();
    assertThat(Cedula.valida(buena)).isTrue();
    assertThat(Cedula.limpiar(" " + buena.substring(0, 9) + "-" + buena.charAt(9) + ".")).isEqualTo(buena);
    String otroDigito = buena.substring(0, 9) + (buena.charAt(9) - '0' + 1) % 10;
    for (String mala : List.of("", "123", otroDigito, "2500000000", "0000000000", "2222222222", "0960000000", buena + "1")) {
      assertThat(Cedula.valida(mala)).as(mala).isFalse();
    }
  }

  // --- Ayudas ---

  /** Número inventado que pasa la validación, distinto en cada prueba. */
  private static String cedula() {
    String base = "171" + "%06d".formatted(chat);
    return base + Cedula.verificador(base);
  }

  private Finca conFinca(String nombre) {
    Finca f = new Finca(nombre.toLowerCase() + "-" + chat, chat, nombre);
    f.setCacao(true);
    f.setDueno("Ana");
    fincas.save(f);
    Usuario u = usuarios.findById(chat).orElseThrow();
    u.setFincaCodigo(f.getCodigo());
    u.setCedula(cedula());
    usuarios.save(u);
    return f;
  }

  /** Una persona tarda más en responder que el bot en guardar; la prueba debe esperar igual. */
  private void colaVacia() throws InterruptedException {
    for (int i = 0; i < 100 && entradas.count() > 0; i++) {
      Thread.sleep(50);
    }
    assertThat(entradas.count()).isZero();
  }

  private String balance() throws Exception {
    escribir("/balance");
    return texto(esperar("sendMessage"));
  }

  private void guardado(String destino, String evento, String monto, LocalDate proxima) {
    Registro r = new Registro();
    r.setFincaId(FINCA);
    r.setFecha(LocalDate.now());
    r.setDestino(destino);
    r.setEvento(evento);
    r.setMonto(monto == null ? null : new BigDecimal(monto));
    r.setProximaFecha(proxima);
    r.setEstado(Registro.CONFIRMADO);
    repo.save(r);
  }

  private static void ia(String destino, String evento, String categoria, Integer monto) {
    respuestaIa = List.of(item(destino, evento, categoria, monto));
  }

  private static Map<String, Object> item(String destino, String evento, String categoria, Integer monto) {
    Map<String, Object> m = new HashMap<>();
    m.put("destino", destino);
    m.put("evento", evento);
    m.put("categoria", categoria);
    m.put("monto", monto);
    return m;
  }

  private static void escribir(String texto) {
    mensaje(Map.of("text", texto));
  }

  private static void mensaje(Map<String, Object> contenido) {
    Map<String, Object> m = new HashMap<>(contenido);
    m.put("chat", Map.of("id", chat));
    m.put("message_id", 9);
    ENTRADA.add(Map.of("update_id", NUMERO.getAndIncrement(), "message", m));
  }

  private static void tocar(String datos, long quien) {
    ENTRADA.add(Map.of("update_id", NUMERO.getAndIncrement(), "callback_query", Map.of(
        "id", "b1", "data", datos, "message", Map.of("message_id", 5, "chat", Map.of("id", quien)))));
  }

  private static String boton(JsonNode envio, int posicion) {
    return envio.path("reply_markup").path("inline_keyboard").path(posicion).path(0)
        .path("callback_data").asString("");
  }

  private static String texto(JsonNode envio) {
    assertThat(envio.path("parse_mode").asString("")).isEqualTo("HTML");
    return envio.path("text").asString("").replaceAll("</?b>", "");
  }

  private static JsonNode esperar(String metodo) throws InterruptedException {
    while (true) {
      JsonNode n = SALIDA.poll(10, TimeUnit.SECONDS);
      assertThat(n).as("el bot debía llamar a " + metodo).isNotNull();
      if (n.path("metodo").asString("").equals(metodo)) {
        return n.path("datos");
      }
    }
  }

  private static void telegram(HttpExchange x) throws IOException {
    String ruta = x.getRequestURI().getPath();
    String metodo = ruta.substring(ruta.lastIndexOf('/') + 1);
    JsonNode datos = JSON.readTree(x.getRequestBody().readAllBytes());
    Object resultado = true;
    if (metodo.equals("getUpdates")) {
      try {
        Map<String, Object> novedad = ENTRADA.poll(200, TimeUnit.MILLISECONDS);
        resultado = novedad == null ? List.of() : List.of(novedad);
      } catch (InterruptedException e) {
        resultado = List.of();
      }
    } else if (metodo.equals("getFile")) {
      resultado = Map.of("file_path", "voice/nota.oga");
    } else {
      SALIDA.add(JSON.valueToTree(Map.of("metodo", metodo, "datos", datos)));
    }
    if (metodo.equals("sendMessage") && enviosAntesDeFallar >= 0 && enviosAntesDeFallar-- == 0) {
      responder(x, 502, "{}".getBytes(StandardCharsets.UTF_8));
      return;
    }
    int estado = acuseRechazado && metodo.equals("answerCallbackQuery") ? 400 : 200;
    responder(x, estado, JSON.writeValueAsBytes(Map.of("ok", estado == 200, "result", resultado)));
  }

  private static void responder(HttpExchange x, int estado, byte[] cuerpo) throws IOException {
    x.sendResponseHeaders(estado, cuerpo.length);
    try (var salida = x.getResponseBody()) {
      salida.write(cuerpo);
    }
  }
}
