package com.hackaton.finca;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.SocketException;
import java.net.UnknownHostException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;

/** Decide qué responde el bot a cada mensaje. */
@Service
public class BotServicio {

  private static final Logger log = LoggerFactory.getLogger(BotServicio.class);
  private static final int MAX_SEGUNDOS_AUDIO = 180;
  private static final int MAX_LETRAS = 2000;
  private static final BigDecimal MAX_NUMERO = new BigDecimal("1000000");

  /** Pistas para la IA de voz durante el registro: sin ellas oye "al Sibar" en vez de "Alcívar". */
  private static final List<String> NOMBRES_COMUNES = List.of("Jesús Alcívar", "María Zambrano", "José Cedeño",
      "Rosa Vera", "Luis Moreira", "Ana Mendoza", "Carlos Macías", "Carmen Intriago", "Pedro Loor", "Juan Delgado",
      "Jandry García Palma", "Quishpe", "Guamán", "Chávez", "Vélez", "Bravo", "La Esperanza", "El Porvenir");

  private static final String AYUDA = """
      🌱 Soy tu cuaderno de la finca. ⟦Cuéntame qué hiciste hoy⟧, escribiendo o con un audio:

      🧺 "Coseché 1 quintal de cacao"
      🥛 "Ordeñé 20 litros de leche"
      🌿 "Enfundé el plátano del lote 2 con 3 personas"
      💉 "Vacuné a la Lola, me costó 3 dólares"
      💰 "Vendí cacao en 50 dólares"
      📊 "Quiero ver mis datos"

      Puedes contarme varias cosas juntas.
      Si no hay señal, graba igual y di qué día fue. Se envía solo cuando vuelva el internet.

      ⟦También puedes tocar:⟧
      /balance cómo va tu plata
      /cosecha cuánto has producido
      /trabajos qué trabajos has hecho
      /anotaciones corregir o borrar algo
      /panel ver todo tu cuaderno
      /finca los datos de tu finca
      /fincas cambiar de finca o agregar otra
      /registro corregir esos datos""";

  private final TelegramCliente telegram;
  private final GroqCliente groq;
  private final RegistroRepository repo;
  private final EntradaRepository entradas;
  /** Anotaciones a las que les falta un dato, por chat. */
  private final Map<Long, Deque<GroqCliente.Anotacion>> borradores = new ConcurrentHashMap<>();
  /** Qué anotación guardada está corrigiendo cada chat. */
  private final Map<Long, Long> editando = new java.util.concurrent.ConcurrentHashMap<>();
  private final BalanceServicio balances;
  private final FincaServicio fincas;
  private final AccesoServicio accesos;
  private final String codigoDemo;
  private final String panelUrl;
  private final int puerto;

  public BotServicio(TelegramCliente telegram, GroqCliente groq, RegistroRepository repo,
      EntradaRepository entradas, BalanceServicio balances, FincaServicio fincas,
      AccesoServicio accesos, @Value("${app.finca}") String codigoDemo, @Value("${app.panel-url}") String panelUrl, @Value("${server.port}") int puerto) {
    this.telegram = telegram;
    this.groq = groq;
    this.repo = repo;
    this.entradas = entradas;
    this.balances = balances;
    this.fincas = fincas;
    this.accesos = accesos;
    this.codigoDemo = codigoDemo;
    this.panelUrl = panelUrl.strip();
    this.puerto = puerto;
  }

  /** Botones y comandos se atienden ya; las anotaciones se guardan en la cola. */
  public void recibir(JsonNode novedad) {
    if (novedad.has("callback_query")) {
      responderBoton(novedad.path("callback_query"));
      return;
    }
    JsonNode mensaje = novedad.path("message");
    long chat = mensaje.path("chat").path("id").asLong(0);
    if (chat == 0) {
      return;
    }
    String texto = mensaje.path("text").asString("").strip();
    if (texto.startsWith("/")) {
      String[] partes = texto.toLowerCase(Locale.ROOT).split("\\s+");
      comando(chat, partes[0].split("@")[0], partes.length > 1 ? partes[1] : "");
    } else if (pideEditar(texto)) {
      comando(chat, "/anotaciones", "");
    } else if (pidePanel(texto)) {
      comando(chat, "/panel", "");
    } else if (!texto.isEmpty()) {
      if (texto.length() > MAX_LETRAS) {
        telegram.enviar(chat, "El mensaje es muy largo. Mándamelo en partes, por favor.");
        return;
      }
      encolar(novedad, chat, texto, null);
    } else if (mensaje.has("voice")) {
      JsonNode voz = mensaje.path("voice");
      if (voz.path("duration").asInt(0) > MAX_SEGUNDOS_AUDIO) {
        telegram.enviar(chat, "El audio es muy largo. Mándame audios de menos de 3 minutos.");
        return;
      }
      encolar(novedad, chat, null, voz.path("file_id").asString(""));
    } else {
      telegram.enviar(chat, "Por ahora solo entiendo texto y notas de voz.");
    }
  }

  private void encolar(JsonNode novedad, long chat, String texto, String vozId) {
    long segundos = novedad.path("message").path("date").asLong(0);
    LocalDate fecha = segundos == 0 ? LocalDate.now()
        : LocalDate.ofInstant(Instant.ofEpochSecond(segundos), ZoneId.systemDefault());
    entradas.save(new Entrada(novedad.path("update_id").asLong(), chat, fecha, texto, vozId,
        novedad.path("message").path("message_id").asLong(0)));
  }

  private void comando(long chat, String comando, String dato) {
    if (comando.equals("/start") && fincas.entrarDemo(chat, dato)) {
      borradores.remove(chat);
      return;
    }
    if (comando.equals("/registro")) {
      borradores.remove(chat);
      fincas.corregir(chat);
      return;
    }
    if (comando.equals("/fincas")) {
      fincas.mostrar(chat);
      return;
    }
    Finca finca = fincas.fincaDe(chat).orElse(null);
    if (finca == null) {
      fincas.pedirRegistro(chat);
      return;
    }
    switch (comando) {
      case "/finca" -> telegram.enviar(chat, FincaServicio.ficha(finca));
      case "/balance" -> telegram.enviar(chat, textoBalance(finca));
      case "/cosecha" -> telegram.enviar(chat, textoCosecha(finca));
      case "/trabajos" -> telegram.enviar(chat, textoTrabajos(finca));
      case "/anotaciones", "/editar", "/borrar" -> mostrarAnotaciones(chat, finca);
      case "/panel" -> telegram.enviar(chat, textoPanel(chat, finca));
      case "/demo" -> telegram.enviar(chat, textoRecordatorio(finca.getCodigo()));
      default -> telegram.enviar(chat, AYUDA);
    }
  }

  /**
   * Procesa un mensaje de la cola. Si lanza un error, el mensaje sigue en la cola y se reintenta.
   */
  public void procesarEntrada(Entrada entrada) {
    Deque<GroqCliente.Anotacion> faltantes =
        borradores.computeIfAbsent(entrada.getChatId(), c -> new ArrayDeque<>());
    List<GroqCliente.Anotacion> antes = List.copyOf(faltantes);
    List<Registro> creados = new ArrayList<>();
    try {
      procesarEntrada(entrada, faltantes, creados);
    } catch (RuntimeException e) {
      // Se cortó a la mitad: se deshace todo para que el reintento no duplique anotaciones.
      faltantes.clear();
      faltantes.addAll(antes);
      repo.deleteAll(creados);
      throw e;
    }
  }

  private void procesarEntrada(Entrada entrada, Deque<GroqCliente.Anotacion> faltantes, List<Registro> creados) {
    long chat = entrada.getChatId();
    Finca finca = fincas.fincaDe(chat).orElse(null);
    GroqCliente.Vocabulario vocabulario = finca == null
        ? new GroqCliente.Vocabulario(List.of(), false, List.of()) : vocabularioDe(finca);
    String texto = entrada.getTexto();
    String encabezado = "";
    if (entrada.getVozId() != null) {
      if (fincas.esperaCedula(chat)) { // El audio pasaría por la IA, y la cédula no debe salir de aquí.
        telegram.enviar(chat, "Por seguridad, la cédula no me la digas por audio. Escríbela con números, por favor.");
        return;
      }
      texto = groq.transcribir(telegram.descargar(entrada.getVozId()),
          finca == null ? NOMBRES_COMUNES : vocabulario.destinos());
      if (texto.isEmpty()) {
        telegram.enviar(chat, "No escuché bien el audio. Repítelo o escríbelo, por favor.");
        return;
      }
      encabezado = "🎤 Te escuché: \"" + texto + "\"\n\n";
    }

    if (pideEditar(texto)) {
      comando(chat, "/anotaciones", "");
      return;
    }
    if (pidePanel(texto)) {
      comando(chat, "/panel", "");
      return;
    }
    if (finca == null) {
      if (!encabezado.isEmpty()) {
        telegram.enviar(chat, encabezado.strip()); // Así ve si un nombre se escuchó mal.
      }
      boolean traeCedula = fincas.esperaCedula(chat);
      fincas.responder(chat, texto);
      if (traeCedula && !fincas.esperaCedula(chat)) {
        borrarMensaje(chat, entrada.getMensajeId());
      }
      return;
    }
    if (corregirAnotacion(chat, texto, encabezado, entrada.getFecha(), finca, vocabulario, creados)) {
      return;
    }
    if (fincas.corregirPorTexto(chat, texto) || fincas.respondeOtra(chat, texto)) {
      return;
    }

    GroqCliente.Anotacion borrador = faltantes.peek();
    LocalDate hoy = entrada.getFecha();
    GroqCliente.Resultado resultado =
        groq.extraer(texto, hoy, vocabulario, borrador, borrador == null ? null : pregunta(borrador, finca));

    List<String> avisos = new ArrayList<>();
    if (borrador != null) {
      faltantes.poll();
      if (!resultado.respondePregunta()) {
        avisos.add("Entonces no anoto " + resumir(borrador) + ".");
      }
    }
    List<GroqCliente.Anotacion> completas = new ArrayList<>();
    for (GroqCliente.Anotacion leida : resultado.anotaciones()) {
      GroqCliente.Anotacion a = conDestinoConocido(leida, vocabulario);
      if (pregunta(a, finca) == null) {
        completas.add(a);
      } else {
        faltantes.add(a);
      }
    }

    if (resultado.anotaciones().isEmpty() && borrador == null) {
      telegram.enviar(chat, encabezado + AYUDA);
      return;
    }
    if (completas.size() > 1) {
      avisos.add("Entendí " + completas.size() + " cosas. Dime si cada una está bien:");
    }
    if (!encabezado.isEmpty() || !avisos.isEmpty()) {
      telegram.enviar(chat, (encabezado + String.join("\n", avisos)).strip());
    }
    for (GroqCliente.Anotacion a : completas) {
      Registro r = repo.save(crear(a, chat, hoy, finca.getCodigo()));
      creados.add(r);
      telegram.enviarConfirmacion(chat, "🏡 " + finca.nombreCompleto() + "\n\n" + Frases.describir(r, LocalDate.now()) + Frases.alerta(r) + "\n\n¿Está bien así?", r.getId());
    }
    if (!faltantes.isEmpty()) {
      GroqCliente.Anotacion siguiente = faltantes.peek();
      telegram.enviar(chat, "Para anotar " + resumir(siguiente) + " me falta algo.\n\n" + Frases.negrita(pregunta(siguiente, finca)));
    }
  }

  /** La cédula no debe quedar escrita en el chat. Si Telegram no deja borrarla, el registro sigue igual. */
  private void borrarMensaje(long chat, Long mensaje) {
    if (mensaje == null || mensaje == 0) {
      return;
    }
    try {
      telegram.borrar(chat, mensaje);
    } catch (RuntimeException e) {
      log.warn("No pude borrar el mensaje con la cédula: {}", telegram.sinToken(e.toString()));
    }
  }

  public void avisarEspera(long chat) {
    telegram.enviar(chat, "📥 Tranquilo, ya tengo tu mensaje y está guardado. Dame un ratito y te respondo. No hace falta mandarlo otra vez.");
  }

  public void avisarFallo(long chat) {
    telegram.enviar(chat, "Disculpa, no pude entender uno de tus mensajes. ¿Me lo cuentas otra vez con otras palabras?");
  }

  /** Lo que produce la finca más los animales que ya tienen anotaciones. */
  private GroqCliente.Vocabulario vocabularioDe(Finca finca) {
    Set<String> destinos = new LinkedHashSet<>(finca.destinos());
    if (finca.isGanado()) {
      repo.findByFincaIdAndEstado(finca.getCodigo(), Registro.CONFIRMADO)
          .forEach(r -> destinos.add(r.getDestino()));
    }
    return new GroqCliente.Vocabulario(List.copyOf(destinos), finca.isGanado(), Labores.de(finca.getProductos()));
  }

  /** "lola" y "Lola" son la misma vaca. Un nombre nuevo solo vale si la finca tiene ganado. */
  private static GroqCliente.Anotacion conDestinoConocido(GroqCliente.Anotacion a, GroqCliente.Vocabulario v) {
    String dicho = recortar(a.destino(), 40);
    String destino = null;
    if (dicho != null) {
      String buscado = FincaServicio.simple(dicho);
      destino = v.destinos().stream().filter(d -> FincaServicio.simple(d).equals(buscado)).findFirst()
          .orElse(v.ganado() ? dicho.substring(0, 1).toUpperCase(Locale.ROOT) + dicho.substring(1) : null);
    }
    String producto = a.producto();
    String cultivoDicho = cultivoEn(producto, v);
    if (destino == null) {
      // La IA a veces deja el cultivo en el producto o en la nota en vez de en el destino.
      destino = cultivoDicho != null ? cultivoDicho : cultivoEn(a.nota(), v);
    }
    if (cultivoDicho != null || (producto != null && FincaServicio.simple(producto).matches("(la )?vacuna"))) {
      producto = null; // No aporta nada: "vendiste cacao de cacao".
    }
    if (producto == null && a.nota() != null && ("COSECHA".equals(a.evento()) || "VENTA".equals(a.evento()))
        && FincaServicio.simple(a.nota()).matches(".*\\b(leche|orden\\w*)\\b.*")) {
      producto = "leche"; // Sin esto, vender leche se leería "Vendiste ganado".
    }
    if (destino == null && v.ganado() && producto != null && FincaServicio.simple(producto).contains("leche")) {
      destino = "Ganado";
    }
    String labor = a.labor() == null ? null : v.labores().stream()
        .filter(l -> FincaServicio.simple(l).equals(FincaServicio.simple(a.labor()))).findFirst().orElse(null);
    if (labor == null && "COSECHA".equals(a.evento())) {
      labor = "leche".equals(producto) ? "Ordeño" : "Cosecha";
    }
    if (destino == null) {
      destino = Labores.productoDe(labor, v.destinos());
    }
    return new GroqCliente.Anotacion(destino, Labores.eventoDe(labor, a.evento()), a.categoria(), a.monto(),
        a.cantidad(), a.unidad(), producto, a.nota(), a.fecha(), a.momento(), a.proximaFecha(), labor,
        a.presentacion(), a.problema(), a.lote(), a.personas());
  }

  private static String cultivoEn(String texto, GroqCliente.Vocabulario v) {
    if (texto == null) {
      return null;
    }
    String t = FincaServicio.simple(texto);
    String cultivo = t.matches(".*\\bcacao\\b.*") ? "cacao"
        : t.matches(".*\\b(platanos?|bananos?|guineos?|verdes?)\\b.*") ? "platano" : null;
    return cultivo == null ? null : v.destinos().stream()
        .filter(d -> FincaServicio.simple(d).startsWith(cultivo)).findFirst().orElse(null);
  }

  /** Lo único que falta para poder anotar, o null si está completa. */
  // --- Corregir o borrar lo ya guardado ---

  /** Una anotación confirmada, solo si la hizo este chat. */
  private Registro guardada(long chat, long id) {
    return repo.findById(id).filter(r -> Long.valueOf(chat).equals(r.getChatId()))
        .filter(r -> Registro.CONFIRMADO.equals(r.getEstado())).orElse(null);
  }

  private static List<List<Map<String, String>>> opciones(Registro r) {
    return List.of(List.of(Map.of("text", "✏️ Corregir", "callback_data", "edi:" + r.getId()),
        Map.of("text", "🗑️ Borrar", "callback_data", "bor:" + r.getId())));
  }

  private void mostrarAnotaciones(long chat, Finca finca) {
    editando.remove(chat);
    List<Registro> ultimas = repo.findTop8ByFincaIdAndChatIdAndEstadoOrderByFechaDescIdDesc(
        finca.getCodigo(), chat, Registro.CONFIRMADO);
    if (ultimas.isEmpty()) {
      telegram.enviar(chat, "Todavía no has guardado anotaciones en " + finca.nombreCompleto() + ".");
      return;
    }
    telegram.enviarConBotones(chat, Frases.negrita("¿Cuál quieres corregir o borrar?") + "\nEstas son las últimas de "
        + finca.nombreCompleto() + ":", ultimas.stream()
        .map(r -> List.of(Map.of("text", Frases.corto(r), "callback_data", "ver:" + r.getId()))).toList());
  }

  private void botonDeGuardada(long chat, long mensajeId, String accion, Registro r) {
    if (r == null) {
      telegram.enviar(chat, "Esa anotación ya cambió o se borró. Mira cómo quedó en /anotaciones.");
      return;
    }
    String detalle = Frases.describir(r, LocalDate.now());
    switch (accion) {
      case "ver" -> telegram.editarConBotones(chat, mensajeId, detalle, opciones(r));
      case "bor" -> telegram.editarConBotones(chat, mensajeId, detalle + "\n\n"
          + Frases.negrita("¿Seguro que la borro? No se puede recuperar."), List.of(
              List.of(Map.of("text", "🗑️ SÍ, BÓRRALA", "callback_data", "bsi:" + r.getId())),
              List.of(Map.of("text", "👍 NO, DÉJALA", "callback_data", "ver:" + r.getId()))));
      case "bsi" -> {
        repo.delete(r);
        editando.remove(chat, r.getId());
        telegram.editar(chat, mensajeId, "🗑️ " + Frases.negrita("Borrada") + "\n\n" + detalle);
      }
      default -> {
        Finca finca = fincas.fincaDe(chat).orElse(null);
        if (finca == null || !finca.getCodigo().equals(r.getFincaId())) {
          telegram.enviar(chat, "Esa anotación es de otra finca. Cámbiate a ella con /fincas y vuelve a intentarlo.");
          return;
        }
        telegram.enviar(chat, "✏️ " + Frases.negrita("¿Qué está mal?") + "\n" + Frases.corto(r)
            + "\n\nDime solo lo que cambia. Por ejemplo: \"fueron 60 dólares\" o \"fue ayer\".\n"
            + "Si no quieres cambiar nada, dime \"nada\".");
        borradores.remove(chat);
        editando.put(chat, r.getId());
      }
    }
  }

  /** Devuelve false si no estaba corrigiendo nada o si habló de otra cosa: entonces es una anotación nueva. */
  private boolean corregirAnotacion(long chat, String texto, String encabezado, LocalDate hoy, Finca finca,
      GroqCliente.Vocabulario vocabulario, List<Registro> creados) {
    Long id = editando.get(chat);
    Registro original = id == null ? null : guardada(chat, id);
    if (original == null || !original.getFincaId().equals(finca.getCodigo())) {
      editando.remove(chat);
      return false;
    }
    if (FincaServicio.simple(texto).matches("(no|nada|ninguno|cancelar|dejalo( asi)?|asi esta bien)[.]?")) {
      editando.remove(chat);
      telegram.enviar(chat, "👌 No cambié nada. La anotación sigue como estaba.");
      return true;
    }
    GroqCliente.Resultado resultado = groq.corregir(texto, hoy, vocabulario, comoAnotacion(original));
    if (!resultado.respondePregunta() || resultado.anotaciones().isEmpty()) {
      editando.remove(chat);
      telegram.enviar(chat, "No cambié la anotación anterior.");
      return false;
    }
    GroqCliente.Anotacion a = conDestinoConocido(resultado.anotaciones().getFirst(), vocabulario);
    String falta = pregunta(a, finca);
    if (falta != null) {
      telegram.enviar(chat, encabezado + "No entendí bien el cambio. " + falta);
      return true;
    }
    Registro nuevo = crear(a, chat, hoy, finca.getCodigo());
    nuevo.setReemplazaA(original.getId());
    creados.add(repo.save(nuevo));
    telegram.enviarConfirmacion(chat, encabezado + "✏️ Quedaría así:\n\n" + Frases.describir(nuevo, LocalDate.now())
        + Frases.alerta(nuevo) + "\n\n¿Está bien así?", nuevo.getId());
    editando.remove(chat);
    return true;
  }

  private static GroqCliente.Anotacion comoAnotacion(Registro r) {
    return new GroqCliente.Anotacion(r.getDestino(), r.getEvento(), r.getCategoria(), r.getMonto(), r.getCantidad(),
        r.getUnidad(), r.getProducto(), r.getNota(), r.getFecha().toString(), r.getMomento(),
        r.getProximaFecha() == null ? null : r.getProximaFecha().toString(), r.getLabor(), r.getPresentacion(),
        r.getProblema(), r.getLote(), r.getPersonas() == null ? null : BigDecimal.valueOf(r.getPersonas()));
  }

  static boolean pideEditar(String texto) {
    String t = FincaServicio.simple(texto);
    return t.length() <= 80 && !t.matches(".*\\d.*")
        && t.matches(".*\\b(borr\\w+|elimin\\w+|edit\\w+|corregir|corrige\\w*|corrij\\w*|cambiar)\\b.*")
        && t.matches(".*\\b(anotacion(es)?|lo que anote|algo|(lo )?ultim[oa]|ventas?|gastos?|cosechas?)\\b.*");
  }

  private static String pregunta(GroqCliente.Anotacion a, Finca finca) {
    if (a.evento() == null) {
      return "¿Eso lo vendiste, lo gastaste o lo cosechaste?";
    }
    if (a.destino() == null) {
      return "¿Para qué fue? " + String.join(", ", finca.destinos())
          + (finca.isGanado() ? " o el nombre del animal." : ".");
    }
    if (a.evento().equals("COSECHA")) {
      return positivo(a.cantidad()) == null ? "¿Cuánto fue? Por ejemplo: 2 quintales, 10 cajas o 20 litros." : null;
    }
    boolean necesitaMonto = a.evento().equals("VENTA") || a.evento().equals("GASTO");
    return necesitaMonto && positivo(a.monto()) == null ? "¿Cuántos dólares fueron?" : null;
  }

  private static String resumir(GroqCliente.Anotacion a) {
    return Frases.resumir(a, positivo(a.monto()));
  }

  private Registro crear(GroqCliente.Anotacion a, long chat, LocalDate hoy, String finca) {
    LocalDate fecha = leerFecha(a.fecha());
    LocalDate proxima = leerFecha(a.proximaFecha());
    Registro r = new Registro();
    r.setFincaId(finca);
    r.setChatId(chat);
    r.setFecha(fecha == null || fecha.isAfter(hoy) ? hoy : fecha);
    r.setDestino(a.destino());
    BigDecimal monto = a.evento().equals("COSECHA") ? null : positivo(a.monto());
    // Un trabajo por el que se pagó es un gasto: si no, no entraría bien en la cuenta.
    r.setEvento(a.evento().equals("ACTIVIDAD") && monto != null ? "GASTO" : a.evento());
    r.setCategoria(a.categoria() == null ? "OTRO" : a.categoria());
    r.setMonto(monto);
    r.setProducto(recortar(a.producto(), 80));
    r.setMomento(recortar(a.momento(), 40));
    r.setLabor(a.labor());
    r.setPresentacion(recortar(a.presentacion(), 40));
    r.setProblema(recortar(a.problema(), 60));
    r.setLote(recortar(a.lote(), 40));
    BigDecimal personas = positivo(a.personas());
    r.setPersonas(personas == null || personas.compareTo(BigDecimal.valueOf(500)) > 0 ? null : personas.intValue());
    r.setCantidad(positivo(a.cantidad()));
    r.setUnidad(recortar(a.unidad(), 50));
    r.setNota(recortar(a.nota(), 200));
    r.setProximaFecha(proxima == null || proxima.isBefore(hoy) ? null : proxima);
    return r;
  }

  private void responderBoton(JsonNode boton) {
    try {
      telegram.cerrarBoton(boton.path("id").asString(""));
    } catch (RuntimeException e) {
      // Telegram rechaza el acuse de un botón antiguo, pero la anotación debe guardarse igual.
      log.warn("No pude cerrar el botón: {}", telegram.sinToken(e.toString()));
    }
    JsonNode mensaje = boton.path("message");
    long chat = mensaje.path("chat").path("id").asLong(0);
    long mensajeId = mensaje.path("message_id").asLong(0);
    String[] partes = boton.path("data").asString("").split(":");
    if (chat != 0 && partes.length == 2 && List.of("permiso", "otra", "finca", "corregir").contains(partes[0])) {
      borradores.remove(chat); // Lo que quedó a medias era de la otra finca.
      editando.remove(chat);
      switch (partes[0] + ":" + partes[1]) {
        case "permiso:si" -> fincas.responderConsentimiento(chat, true);
        case "permiso:no" -> fincas.responderConsentimiento(chat, false);
        case "otra:si" -> fincas.nueva(chat);
        case "otra:no" -> fincas.noTieneOtra(chat);
        default -> {
          if (partes[0].equals("corregir")) {
            fincas.corregirDato(chat, partes[1]);
          } else {
            fincas.elegir(chat, partes[1]);
          }
        }
      }
      return;
    }
    if (chat != 0 && partes.length == 2 && partes[0].equals("prod")) {
      fincas.tocarProducto(chat, mensajeId, partes[1]);
      return;
    }
    if (chat == 0 || partes.length != 2 || !partes[1].matches("\\d{1,18}")) {
      return;
    }
    if (List.of("ver", "edi", "bor", "bsi").contains(partes[0])) {
      botonDeGuardada(chat, mensajeId, partes[0], guardada(chat, Long.valueOf(partes[1])));
      return;
    }
    Registro r = repo.findById(Long.valueOf(partes[1])).orElse(null);
    // Solo el chat que creó la anotación puede confirmarla, y una sola vez.
    if (r == null || !Long.valueOf(chat).equals(r.getChatId()) || !Registro.PENDIENTE.equals(r.getEstado())) {
      return;
    }
    if (partes[0].equals("ok")) {
      Long anterior = r.getReemplazaA();
      if (anterior != null && guardada(chat, anterior) == null) {
        repo.delete(r); // Ya la borró o la corrigió en otro mensaje: guardar esta la duplicaría.
        telegram.editar(chat, mensajeId, "Esa anotación ya cambió o se borró. Mira cómo quedó en /anotaciones.");
        return;
      }
      r.setEstado(Registro.CONFIRMADO);
      r.setReemplazaA(null);
      repo.save(r);
      if (anterior != null) {
        repo.deleteById(anterior);
      }
      telegram.editarConBotones(chat, mensajeId, "✅ " + Frases.negrita(anterior == null ? "Listo, ya lo anoté" : "Listo, ya lo corregí")
          + "\n\n" + Frases.describir(r, LocalDate.now()), opciones(r));
    } else if (partes[0].equals("no")) {
      repo.delete(r);
      telegram.editar(chat, mensajeId, r.getReemplazaA() == null ? "👌 No lo anoté. Cuéntamelo otra vez como fue."
          : "👌 No cambié nada. La anotación sigue como estaba.");
    }
  }

  /** "Quiero ver mis datos", "mándame el link", "panel". Con números es una anotación: "compré un panel en 30". */
  static boolean pidePanel(String texto) {
    String t = FincaServicio.simple(texto).replaceAll("[^a-z0-9ñ ]", " ").replaceAll("\\s+", " ").strip();
    String que = "(panel|pagina|web|link|enlace|cuaderno|mis (datos|cuentas|anotaciones|registros)|mi informacion)";
    if (t.length() > 80 || t.matches(".*(\\d|\\b(cambi|corrij|corregi|actualiz|borr|elimin)).*")) {
      return false;
    }
    return t.matches("((el|mi|la) )?" + que + "( web)?( por favor)?")
        || t.matches(".*\\b(quiero|quisiera|puedo|ver|mira|muestra\\w*|ensena\\w*|da|dame|deme|manda\\w*|pasa\\w*|abr\\w+|donde)\\b.*\\b"
            + que + "\\b.*");
  }

  private String textoPanel(long chat, Finca finca) {
    boolean local = panelUrl.isEmpty();
    String base = local ? "http://" + ipLocal() + ":" + puerto : panelUrl;
    return "📊 " + Frases.negrita("Aquí está tu cuaderno") + "\n\n👉 Toca este enlace:\n"
        + base + (codigoDemo.equals(finca.getCodigo())
            ? "/?finca=" + codigoDemo + "\n\nEs la finca de ejemplo: cualquiera puede verla."
            : "/entrar.html#" + accesos.crearEnlace(chat) + "\n\n🔒 Es solo para ti: se abre una sola vez y vence en "
                + accesos.minutosEnlace() + " minutos. No se lo mandes a nadie.")
        + (local ? "\n\n📶 Por ahora solo abre si el celular está en el mismo wifi que la computadora." : "");
  }

  /** "localhost" no sirve en el celular: hace falta la dirección de esta computadora en el wifi. */
  private static String ipLocal() {
    try (DatagramSocket s = new DatagramSocket()) {
      // No envía nada: solo pregunta al sistema por qué red saldría a internet.
      s.connect(InetAddress.getByName("8.8.8.8"), 53);
      String ip = s.getLocalAddress().getHostAddress();
      return ip.equals("0.0.0.0") ? "localhost" : ip;
    } catch (SocketException | UnknownHostException | java.io.UncheckedIOException e) {
      return "localhost";
    }
  }

  private String textoBalance(Finca finca) {
    List<BalanceServicio.Balance> lista = balances.porDestino(finca);
    if (lista.isEmpty()) {
      return "Todavía no hay ventas ni gastos guardados. Cuéntame cuando vendas o pagues algo.";
    }
    StringBuilder texto = new StringBuilder("📒 ").append(Frases.negrita("Así va " + finca.nombreCompleto()))
        .append("\n\n");
    BigDecimal total = BigDecimal.ZERO;
    for (BalanceServicio.Balance b : lista) {
      texto.append(b.balance().signum() < 0 ? "🔴 " : "🟢 ")
          .append(b.destino()).append(": ").append(Frases.ganancia(b.balance())).append("\n\n");
      total = total.add(b.balance());
    }
    return texto.append("👉 En total: ").append(Frases.ganancia(total))
        .append("\n\nEs la cuenta de lo que me has contado.").toString();
  }

  private String textoCosecha(Finca finca) {
    List<BalanceServicio.Cosecha> cosechas = balances.cosechasDelMes(finca);
    if (cosechas.isEmpty()) {
      return "Este mes todavía no me has contado ninguna cosecha. Dime, por ejemplo: \"Coseché 1 quintal de cacao\".";
    }
    StringBuilder texto = new StringBuilder("🧺 ").append(Frases.negrita("Lo que has producido este mes")).append('\n');
    cosechas.forEach(c -> texto.append('\n').append(c.que()).append(": ").append(Frases.negrita(c.cuanto())));
    return texto.toString();
  }

  private String textoTrabajos(Finca finca) {
    List<BalanceServicio.Trabajo> trabajos = balances.trabajosDelMes(finca);
    if (trabajos.isEmpty()) {
      return "Este mes todavía no me has contado ningún trabajo. Dime, por ejemplo: \"Podé el cacao\".";
    }
    StringBuilder texto = new StringBuilder("🛠️ ").append(Frases.negrita("Trabajos de este mes")).append('\n');
    String destino = "";
    for (BalanceServicio.Trabajo t : trabajos) {
      if (!t.destino().equals(destino)) {
        destino = t.destino();
        texto.append("\n").append(Frases.negrita(destino)).append('\n');
      }
      texto.append("• ").append(t.labor()).append(t.veces() == 1 ? ": 1 vez\n" : ": " + t.veces() + " veces\n");
    }
    return texto.toString().strip();
  }

  private String textoRecordatorio(String finca) {
    LocalDate hoy = LocalDate.now();
    return repo.findByFincaIdAndEstado(finca, Registro.CONFIRMADO).stream()
        .filter(r -> r.getProximaFecha() != null && !r.getProximaFecha().isBefore(hoy))
        .min(Comparator.comparing(Registro::getProximaFecha))
        .map(r -> Frases.recordatorio(r, hoy))
        .orElse("No tienes nada pendiente por ahora.");
  }

  private static BigDecimal positivo(BigDecimal n) {
    if (n == null || n.compareTo(MAX_NUMERO) > 0) {
      return null;
    }
    BigDecimal redondeado = n.setScale(2, RoundingMode.HALF_UP);
    return redondeado.signum() > 0 ? redondeado : null;
  }

  private static LocalDate leerFecha(String texto) {
    try {
      return texto == null ? null : LocalDate.parse(texto.strip());
    } catch (DateTimeParseException e) {
      return null;
    }
  }

  private static String recortar(String texto, int max) {
    if (texto == null || texto.isBlank()) {
      return null;
    }
    String limpio = texto.strip();
    return limpio.length() <= max ? limpio : limpio.substring(0, max);
  }
}
