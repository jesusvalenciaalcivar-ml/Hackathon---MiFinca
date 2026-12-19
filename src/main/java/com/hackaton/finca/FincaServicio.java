package com.hackaton.finca;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.security.SecureRandom;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Service;

/**
 * Registro de cada usuario nuevo: finca, dueño, hectáreas y qué produce.
 * Siempre se envía la siguiente pregunta antes de guardar el avance: si el envío falla,
 * el reintento vuelve a leer la misma respuesta en el paso correcto.
 */
@Service
public class FincaServicio implements ApplicationRunner {

  private static final String LETRAS = "abcdefghjkmnpqrstuvwxyz23456789";
  private static final int MAX_FINCAS = 20;
  private static final BigDecimal MAX_HECTAREAS = new BigDecimal("100000");
  private static final Pattern NUMERO = Pattern.compile("\\d+(?:[.,]\\d+)?");
  private static final Map<String, Integer> NUMEROS = Map.ofEntries(
      Map.entry("un", 1), Map.entry("una", 1), Map.entry("uno", 1), Map.entry("dos", 2), Map.entry("tres", 3),
      Map.entry("cuatro", 4), Map.entry("cinco", 5), Map.entry("seis", 6), Map.entry("siete", 7),
      Map.entry("ocho", 8), Map.entry("nueve", 9), Map.entry("diez", 10), Map.entry("once", 11),
      Map.entry("doce", 12), Map.entry("quince", 15), Map.entry("veinte", 20), Map.entry("treinta", 30),
      Map.entry("cuarenta", 40), Map.entry("cincuenta", 50), Map.entry("cien", 100));

  private final TelegramCliente telegram;
  private final UsuarioRepository usuarios;
  private final FincaRepository fincas;
  private final String codigoDemo;
  private final SecureRandom azar = new SecureRandom();

  public FincaServicio(TelegramCliente telegram, UsuarioRepository usuarios, FincaRepository fincas,
      @Value("${app.finca}") String codigoDemo) {
    this.telegram = telegram;
    this.usuarios = usuarios;
    this.fincas = fincas;
    this.codigoDemo = codigoDemo;
  }

  /** La ficha de la demo se deja igual en cada arranque; sus anotaciones las carga DatosEjemplo. */
  @Override
  public void run(ApplicationArguments args) {
    Finca demo = new Finca(codigoDemo, null, "San José");
    demo.setDueno("José");
    demo.setHectareas(new BigDecimal("12"));
    demo.setPlatano(true);
    demo.setCacao(true);
    demo.setGanado(true);
    fincas.save(demo);
  }

  /** La finca del chat, solo si ya terminó el registro. */
  public Optional<Finca> fincaDe(long chat) {
    return usuarios.findById(chat)
        .filter(u -> terminado(u) && u.getFincaCodigo() != null)
        // La de ejemplo se puede ver sin registrarse; las demás exigen cédula.
        .filter(u -> u.getCedula() != null || codigoDemo.equals(u.getFincaCodigo()))
        .flatMap(u -> fincas.findById(u.getFincaCodigo()));
  }

  /** Empieza el registro o, si ya empezó, repite la pregunta en la que va. */
  public void pedirRegistro(long chat) {
    Usuario u = usuarios.findById(chat).orElse(null);
    if (u == null) {
      telegram.enviar(chat, "🌱 ¡Bienvenido a Mi Finca al Día! Primero te hago unas preguntas cortas. "
          + "Puedes responder escribiendo o con audio.");
      pedirConsentimiento(chat);
      usuarios.save(new Usuario(chat));
    } else if (terminado(u) || Usuario.CONSENTIMIENTO.equals(u.getPaso())) {
      pedirConsentimiento(chat); // Terminado pero sin cédula: se registró antes de que se pidiera.
      avanzar(u, Usuario.CONSENTIMIENTO);
    } else if (marcaProductos(u)) {
      preguntarProductos(chat, fincas.findById(u.getFincaCodigo()).orElseThrow());
    } else {
      telegram.enviar(chat, "Primero terminemos tu registro.\n\n" + preguntaDe(u.getPaso()));
    }
  }

  public void responder(long chat, String texto) {
    Usuario u = usuarios.findById(chat).orElse(null);
    if (u == null || terminado(u)) {
      pedirRegistro(chat);
      return;
    }
    switch (u.getPaso()) {
      case Usuario.CONSENTIMIENTO -> responderConsentimiento(chat,
          simple(texto).matches("(si|acepto|claro|ok|bueno|de acuerdo|esta bien)\\b.*"));
      case Usuario.CEDULA -> guardarCedula(u, texto);
      case Usuario.NOMBRE -> guardarNombre(u, texto);
      case Usuario.DUENO -> guardarDueno(u, texto);
      case Usuario.HECTAREAS -> guardarHectareas(u, texto);
      default -> guardarProductos(u, texto);
    }
  }

  /** Pregunta qué dato está mal. Desde la demo, vuelve a la finca propia o crea una. */
  public void corregir(long chat) {
    Usuario u = usuarios.findById(chat).orElse(null);
    if (u == null) {
      pedirRegistro(chat);
      return;
    }
    if (u.getCedula() == null) {
      pedirRegistro(chat);
      return;
    }
    if (codigoDemo.equals(u.getFincaCodigo())) {
      Finca propia = propias(chat).stream().findFirst().orElse(null);
      u.setFincaCodigo(propia == null ? null : propia.getCodigo());
      if (propia != null) {
        telegram.enviar(chat, "Volviste a tu finca.\n\n" + ficha(propia));
        u.setPaso(Usuario.LISTO);
        usuarios.save(u);
        return;
      }
    }
    if (enUso(u).isPresent()) {
      telegram.enviarConBotones(chat, "✏️ ⟦¿Qué dato está mal?⟧\nToca solo ese. Lo demás queda igual.", List.of(
          opcionCorregir("🏡 Nombre de la finca", "nombre"), opcionCorregir("👤 Dueño o apellido", "dueno"),
          opcionCorregir("📐 Hectáreas", "hectareas"), opcionCorregir("🌾 Qué produce", "productos"),
          opcionCorregir("👍 Todo está bien", "nada")));
      avanzar(u, Usuario.CORREGIR);
    } else if (terminado(u)) {
      telegram.enviar(chat, "Vamos a registrar tu finca.\n\n" + preguntaDe(Usuario.NOMBRE));
      avanzar(u, Usuario.NOMBRE);
    } else {
      pedirRegistro(chat); // Todavía no termina: al final podrá corregir lo que quedó mal.
    }
  }

  /** La finca propia y completa que está usando. La de ejemplo no se puede corregir. */
  private Optional<Finca> enUso(Usuario u) {
    return propias(u.getChatId()).stream().filter(f -> f.getCodigo().equals(u.getFincaCodigo())).findFirst();
  }

  private static List<Map<String, String>> opcionCorregir(String texto, String dato) {
    return List.of(Map.of("text", texto, "callback_data", "corregir:" + dato));
  }

  /** Vuelve a preguntar solo el dato elegido. */
  public void corregirDato(long chat, String dato) {
    Usuario u = usuarios.findById(chat).orElse(null);
    Finca f = u == null || u.getCedula() == null ? null : enUso(u).orElse(null);
    if (f == null) {
      return;
    }
    switch (dato) {
      case "menu" -> corregir(chat);
      case "nombre" -> {
        telegram.enviar(chat, "✏️ ⟦¿Cómo se llama la finca?⟧\nEscríbelo con el teclado para que quede exacto.");
        avanzar(u, Usuario.NOMBRE);
      }
      case "dueno" -> {
        telegram.enviar(chat, "✏️ ⟦¿Cómo se llama el dueño o la dueña?⟧\n"
            + "Escribe nombre y apellido con el teclado para que quede exacto.");
        avanzar(u, Usuario.DUENO);
      }
      case "hectareas" -> {
        telegram.enviar(chat, "✏️ ⟦¿Cuántas hectáreas tiene?⟧\nSi no sabes, dime: no sé.");
        avanzar(u, Usuario.HECTAREAS);
      }
      case "productos" -> {
        preguntarProductos(chat, f);
        avanzar(u, Usuario.CORRIGE_PRODUCTOS);
      }
      default -> {
        telegram.enviar(chat, "👍 Perfecto, todo queda igual.");
        avanzar(u, Usuario.LISTO);
      }
    }
  }

  /** "Mi apellido está mal" o la respuesta al menú. Devuelve false si habló de otra cosa: es una anotación. */
  public boolean corregirPorTexto(long chat, String texto) {
    Usuario u = usuarios.findById(chat).orElse(null);
    if (u == null) {
      return false;
    }
    boolean preguntado = Usuario.CORREGIR.equals(u.getPaso());
    if (!preguntado && !pideCorregir(texto)) {
      return false;
    }
    String t = simple(texto);
    String dato = t.matches(".*\\b(apellidos?|duen[oa]|mi nombre)\\b.*") ? "dueno"
        : t.matches(".*\\bhectareas?\\b.*") ? "hectareas"
        : t.matches(".*\\b(produce|produzco|productos?)\\b.*") ? "productos"
        : t.matches(".*\\bnombre\\b.*\\bfinca\\b.*") || preguntado && t.matches("(el )?nombre[.]?") ? "nombre"
        : preguntado && t.matches("(no|nada|ninguno|todo (esta )?bien|ya)[.]?") ? "nada" : null;
    if (dato != null && u.getCedula() != null && enUso(u).isPresent()) {
      corregirDato(chat, dato);
      return true;
    }
    if (pideCorregir(texto)) {
      corregir(chat);
      return true;
    }
    avanzar(u, Usuario.LISTO);
    return false;
  }

  static boolean pideCorregir(String texto) {
    String t = simple(texto);
    return t.length() <= 80 && !t.matches(".*\\d.*")
        && t.matches(".*\\b(mal|error|equivo[cq]\\w*|corregir|corrige\\w*|corrij\\w*|cambiar|cambia|cambie)\\b.*")
        && t.matches(".*\\b(registro|(mis|los) datos|nombre|apellidos?|duen[oa]|hectareas?)\\b.*");
  }

  /** Una finca que ya estaba completa solo cambió un dato: no se repite el resto del registro. */
  private void corregido(Usuario u, Finca f) {
    telegram.enviarConBotones(u.getChatId(), "✅ ⟦Corregido⟧\n\n" + ficha(f),
        List.of(opcionCorregir("✏️ Corregir otro dato", "menu")));
    fincas.save(f);
    avanzar(u, Usuario.LISTO);
  }

  /** Enlace t.me/bot?start=codigo: entra en la finca de ejemplo. Ninguna otra se abre así. */
  public boolean entrarDemo(long chat, String codigo) {
    Finca demo = codigoDemo.equals(codigo) ? fincas.findById(codigo).orElse(null) : null;
    if (demo == null) {
      return false;
    }
    telegram.enviar(chat, "Estás en la finca de ejemplo.\n\n" + ficha(demo)
        + "\n\nPara registrar la tuya, escribe /registro.");
    Usuario u = usuarios.findById(chat).orElseGet(() -> new Usuario(chat));
    u.setFincaCodigo(codigo);
    u.setPaso(Usuario.LISTO);
    usuarios.save(u);
    return true;
  }

  /** Botones de la última pregunta: marcan y desmarcan hasta tocar Listo. */
  public void tocarProducto(long chat, long mensajeId, String producto) {
    Usuario u = usuarios.findById(chat).orElse(null);
    if (u == null || !marcaProductos(u)) {
      return;
    }
    Finca f = fincas.findById(u.getFincaCodigo()).orElseThrow();
    switch (producto) {
      case "platano" -> f.setPlatano(!f.isPlatano());
      case "cacao" -> f.setCacao(!f.isCacao());
      case "ganado" -> f.setGanado(!f.isGanado());
      case "fin" -> {
        if (f.getProductos().isEmpty()) {
          telegram.enviar(chat, "Marca al menos una opción, por favor.");
        } else {
          telegram.editar(chat, mensajeId, "Produce: " + String.join(", ", f.getProductos()));
          terminar(u, f);
        }
        return;
      }
      default -> {
        return;
      }
    }
    fincas.save(f);
    telegram.editarConBotones(chat, mensajeId, preguntaDe(Usuario.PRODUCTOS), botones(f));
  }

  private static boolean terminado(Usuario u) {
    return List.of(Usuario.LISTO, Usuario.OTRA, Usuario.CORREGIR).contains(u.getPaso());
  }

  private static boolean marcaProductos(Usuario u) {
    return Usuario.PRODUCTOS.equals(u.getPaso()) || Usuario.CORRIGE_PRODUCTOS.equals(u.getPaso());
  }

  /** Las fincas de la persona que ya terminaron su registro. */
  public List<Finca> propias(long chat) {
    return fincas.findByChatIdOrderByNombre(chat).stream().filter(f -> !f.getProductos().isEmpty()).toList();
  }

  public boolean esperaCedula(long chat) {
    return usuarios.findById(chat).filter(u -> Usuario.CEDULA.equals(u.getPaso())).isPresent();
  }

  private void pedirConsentimiento(long chat) {
    telegram.enviarConBotones(chat, "🔒 ⟦Para cuidar tus datos necesito tu número de cédula.⟧\n\n"
        + "Solo la uso para tu cuenta. No se la muestro a nadie.\n\n¿Me das permiso de guardarla?",
        List.of(List.of(Map.of("text", "✅ SÍ, ACEPTO", "callback_data", "permiso:si")),
            List.of(Map.of("text", "❌ NO", "callback_data", "permiso:no"))));
  }

  public void responderConsentimiento(long chat, boolean acepta) {
    Usuario u = usuarios.findById(chat).orElse(null);
    if (u == null || !Usuario.CONSENTIMIENTO.equals(u.getPaso())) {
      return;
    }
    if (!acepta) {
      telegram.enviar(chat, "Está bien, no la guardo. Sin la cédula no puedo abrir tu cuaderno. "
          + "Si cambias de idea, escríbeme \"acepto\".");
      return;
    }
    telegram.enviar(chat, preguntaDe(Usuario.CEDULA));
    avanzar(u, Usuario.CEDULA);
  }

  private void guardarCedula(Usuario u, String texto) {
    long chat = u.getChatId();
    String cedula = Cedula.limpiar(texto);
    if (!Cedula.valida(cedula)) {
      telegram.enviar(chat, "Ese número no es de una cédula ecuatoriana. Revísalo y escribe los 10 números, por favor.");
      return;
    }
    if (usuarios.existsByCedula(cedula)) {
      telegram.enviar(chat, "No puedo usar esa cédula porque ya tiene una cuenta. Escribe la tuya, por favor.\n\n"
          + "Si es tuya y cambiaste de Telegram, pide ayuda al equipo de Mi Finca al Día.");
      return;
    }
    List<Finca> propias = propias(chat);
    telegram.enviar(chat, "🔒 Guardé tu cédula terminada en " + cedula.substring(6) + ".\n\n"
        + (propias.isEmpty() ? preguntaDe(Usuario.NOMBRE)
            : "Ya puedes seguir usando tu cuaderno. Cuéntame qué hiciste hoy."));
    u.setCedula(cedula);
    if (propias.stream().noneMatch(f -> f.getCodigo().equals(u.getFincaCodigo()))) {
      u.setFincaCodigo(propias.isEmpty() ? null : propias.getFirst().getCodigo());
    }
    avanzar(u, propias.isEmpty() ? Usuario.NOMBRE : Usuario.LISTO);
  }

  /** "¿Tienes otra finca?" por escrito. Devuelve false si habló de otra cosa: entonces es una anotación. */
  public boolean respondeOtra(long chat, String texto) {
    Usuario u = usuarios.findById(chat).orElse(null);
    if (u == null || !Usuario.OTRA.equals(u.getPaso())) {
      return false;
    }
    String t = simple(texto).replaceAll("[^a-z ]", "").strip();
    if (t.matches("(si|claro)( (tengo|tengo otra|tengo mas|otra|por favor))?|tengo otra( finca)?")) {
      nueva(chat);
      return true;
    }
    if (t.matches("no|no (gracias|tengo|tengo otra|tengo mas|solo esa|solo una)|solo (esa|una)")) {
      noTieneOtra(chat);
      return true;
    }
    avanzar(u, Usuario.LISTO);
    return false;
  }

  public void noTieneOtra(long chat) {
    Usuario u = usuarios.findById(chat).orElse(null);
    if (u == null || !Usuario.OTRA.equals(u.getPaso())) {
      return;
    }
    Finca f = fincas.findById(u.getFincaCodigo()).orElseThrow();
    telegram.enviar(chat, "Perfecto. Cuéntame qué hiciste hoy en la finca. Por ejemplo: " + ejemplo(f)
        + "\n\nSi después tienes otra finca, escribe /fincas.");
    avanzar(u, Usuario.LISTO);
  }

  public void nueva(long chat) {
    Usuario u = usuarios.findById(chat).orElse(null);
    if (u == null || u.getCedula() == null) {
      pedirRegistro(chat);
      return;
    }
    if (propias(chat).size() >= MAX_FINCAS) {
      telegram.enviar(chat, "Ya tienes " + MAX_FINCAS + " fincas, que es lo máximo por ahora.");
      return;
    }
    telegram.enviar(chat, "Vamos con tu otra finca.\n\n" + preguntaDe(Usuario.NOMBRE)
        + "\n\nSi no quieres seguir, escribe /fincas.");
    u.setFincaCodigo(null);
    avanzar(u, Usuario.NOMBRE);
  }

  /** Botones para cambiar de finca. */
  public void mostrar(long chat) {
    Usuario u = usuarios.findById(chat).orElse(null);
    List<Finca> propias = propias(chat);
    if (u == null || u.getCedula() == null || propias.isEmpty()) {
      pedirRegistro(chat);
      return;
    }
    List<List<Map<String, String>>> filas = new ArrayList<>();
    for (Finca f : propias) {
      filas.add(List.of(Map.of("text", (f.getCodigo().equals(u.getFincaCodigo()) ? "✅ " : "🏡 ") + f.nombreCompleto(),
          "callback_data", "finca:" + f.getCodigo())));
    }
    filas.add(List.of(Map.of("text", "➕ Agregar otra finca", "callback_data", "otra:si")));
    telegram.enviarConBotones(chat, "⟦Tus fincas⟧\nToca la que quieras usar:", filas);
  }

  /** Solo se puede entrar en una finca propia. */
  public void elegir(long chat, String codigo) {
    Usuario u = usuarios.findById(chat).orElse(null);
    Finca f = propias(chat).stream().filter(x -> x.getCodigo().equals(codigo)).findFirst().orElse(null);
    if (u == null || u.getCedula() == null || f == null) {
      return;
    }
    telegram.enviar(chat, "✅ Ahora estás en ⟦" + f.nombreCompleto() + "⟧. Lo que me cuentes lo anoto ahí.");
    u.setFincaCodigo(codigo);
    avanzar(u, Usuario.LISTO);
  }

  /** La finca que pide la página, solo si es de esa persona. Sin código, la que está usando en el bot. */
  public Optional<Finca> propia(long chat, String codigo) {
    List<Finca> propias = propias(chat);
    if (!codigo.isEmpty()) {
      return propias.stream().filter(f -> f.getCodigo().equals(codigo)).findFirst();
    }
    String actual = usuarios.findById(chat).map(Usuario::getFincaCodigo).orElse(null);
    return propias.stream().filter(f -> f.getCodigo().equals(actual)).findFirst().or(() -> propias.stream().findFirst());
  }

  public static String ficha(Finca f) {
    List<String> p = f.getProductos();
    return "🏡 ⟦" + f.nombreCompleto() + "⟧"
        + "\n👤 Dueño: " + (f.getDueno() == null ? "sin anotar" : f.getDueno())
        + "\n📐 Hectáreas: " + (f.getHectareas() == null ? "sin anotar"
            : f.getHectareas().stripTrailingZeros().toPlainString())
        + "\n🌾 Produce: " + String.join(", ", p) + " (" + p.size() + " de 3)";
  }

  private void guardarNombre(Usuario u, String texto) {
    String nombre = limpiar(texto, "(?i)^((mi|la) finca )?(se llama|es) |^(la )?finca ");
    if (nombre.isEmpty()) {
      telegram.enviar(u.getChatId(), preguntaDe(Usuario.NOMBRE));
      return;
    }
    List<Finca> otras = propias(u.getChatId()).stream().filter(x -> !x.getCodigo().equals(u.getFincaCodigo())).toList();
    if (otras.stream().anyMatch(x -> simple(x.getNombre()).equals(simple(nombre)))) {
      telegram.enviar(u.getChatId(), "Ya tienes una finca con ese nombre. Dime otro para no confundirlas.");
      return;
    }
    Finca completa = enUso(u).orElse(null);
    if (completa != null) {
      completa.setNombre(nombre);
      corregido(u, completa);
      return;
    }
    // El dueño es el mismo en todas sus fincas: se pregunta solo en la primera.
    boolean mismoDueno = u.getFincaCodigo() == null && !otras.isEmpty() && otras.getFirst().getDueno() != null;
    String siguiente = mismoDueno ? Usuario.HECTAREAS : Usuario.DUENO;
    telegram.enviar(u.getChatId(), preguntaDe(siguiente));
    Finca f = u.getFincaCodigo() == null ? new Finca(nuevoCodigo(nombre), u.getChatId(), nombre)
        : fincas.findById(u.getFincaCodigo()).orElseThrow();
    f.setNombre(nombre);
    if (mismoDueno) {
      f.setDueno(otras.getFirst().getDueno());
    }
    fincas.save(f);
    u.setFincaCodigo(f.getCodigo());
    avanzar(u, siguiente);
  }

  private void guardarDueno(Usuario u, String texto) {
    String dueno = limpiar(texto, "(?i)^(el dueño es|la dueña es|me llamo|mi nombre es|se llama|soy|es) ");
    if (dueno.isEmpty()) {
      telegram.enviar(u.getChatId(), preguntaDe(Usuario.DUENO));
      return;
    }
    Finca completa = enUso(u).orElse(null);
    if (completa != null) {
      completa.setDueno(dueno);
      corregido(u, completa);
      return;
    }
    telegram.enviar(u.getChatId(), preguntaDe(Usuario.HECTAREAS));
    Finca f = fincas.findById(u.getFincaCodigo()).orElseThrow();
    f.setDueno(dueno);
    fincas.save(f);
    avanzar(u, Usuario.HECTAREAS);
  }

  private void guardarHectareas(Usuario u, String texto) {
    boolean noSabe = simple(texto).matches(".*\\bno (lo )?se\\b.*");
    BigDecimal hectareas = leerHectareas(texto);
    if (hectareas == null && !noSabe) {
      telegram.enviar(u.getChatId(), "No te entendí el número. Dímelo así: ⟦2.5⟧\nSi no sabes, dime: no sé.");
      return;
    }
    Finca f = fincas.findById(u.getFincaCodigo()).orElseThrow();
    if (!f.getProductos().isEmpty()) {
      f.setHectareas(hectareas);
      corregido(u, f);
      return;
    }
    preguntarProductos(u.getChatId(), f);
    f.setHectareas(hectareas);
    fincas.save(f);
    avanzar(u, Usuario.PRODUCTOS);
  }

  private void guardarProductos(Usuario u, String texto) {
    String t = simple(texto);
    boolean todo = t.matches(".*\\b(todo|todos|las tres|los tres)\\b.*");
    boolean platano = todo || t.contains("platano") || t.contains("verde") || t.contains("guineo");
    boolean cacao = todo || t.contains("cacao");
    boolean ganado = todo || t.matches(".*\\b(ganado|vacas?|reses|res|toros?)\\b.*");
    Finca f = fincas.findById(u.getFincaCodigo()).orElseThrow();
    // "no tengo vacas" es ambiguo para leerlo por palabras: mejor que lo marque con los botones.
    if (t.matches(".*\\b(no|sin)\\b.*") || !(platano || cacao || ganado)) {
      preguntarProductos(u.getChatId(), f);
      return;
    }
    f.setPlatano(platano);
    f.setCacao(cacao);
    f.setGanado(ganado);
    terminar(u, f);
  }

  private void terminar(Usuario u, Finca f) {
    if (Usuario.CORRIGE_PRODUCTOS.equals(u.getPaso())) {
      corregido(u, f);
      return;
    }
    telegram.enviarConBotones(u.getChatId(), "✅ ⟦¡Listo, ya te conozco!⟧\n\n" + ficha(f)
        + "\n\n⟦¿Tienes otra finca?⟧",
        List.of(List.of(Map.of("text", "➕ SÍ, TENGO OTRA", "callback_data", "otra:si")),
            List.of(Map.of("text", "👍 NO, SOLO ESA", "callback_data", "otra:no")),
            opcionCorregir("✏️ ALGO ESTÁ MAL", "menu")));
    fincas.save(f);
    avanzar(u, Usuario.OTRA);
  }

  private void avanzar(Usuario u, String paso) {
    u.setPaso(paso);
    usuarios.save(u);
  }

  private static String ejemplo(Finca f) {
    if (f.isCacao()) {
      return "\"Vendí 50 dólares de cacao\".";
    }
    return f.isPlatano() ? "\"Vendí 50 dólares de plátano\"." : "\"Le puse la vacuna a la Lola, 3 dólares\".";
  }

  private static String preguntaDe(String paso) {
    return switch (paso) {
      case Usuario.CEDULA -> "🪪 ⟦Escribe tu número de cédula⟧\nSon 10 números. Después borro ese mensaje del chat.";
      case Usuario.NOMBRE -> "1️⃣ ⟦¿Cómo se llama tu finca?⟧";
      case Usuario.DUENO -> "2️⃣ ⟦¿Cómo se llama el dueño o la dueña?⟧";
      case Usuario.HECTAREAS -> "3️⃣ ⟦¿Cuántas hectáreas tiene?⟧\nSi no sabes, dime: no sé.";
      default -> "4️⃣ ⟦¿Qué produce tu finca?⟧\nToca todo lo que tengas y después toca LISTO.";
    };
  }

  private void preguntarProductos(long chat, Finca f) {
    telegram.enviarConBotones(chat, preguntaDe(Usuario.PRODUCTOS), botones(f));
  }

  private static List<List<Map<String, String>>> botones(Finca f) {
    List<List<Map<String, String>>> filas = new ArrayList<>();
    filas.add(List.of(opcion(f.isPlatano(), "🍌 Plátano", "platano")));
    filas.add(List.of(opcion(f.isCacao(), "🍫 Cacao", "cacao")));
    filas.add(List.of(opcion(f.isGanado(), "🐄 Ganado (vacas)", "ganado")));
    filas.add(List.of(Map.of("text", "👉 LISTO", "callback_data", "prod:fin")));
    return filas;
  }

  private static Map<String, String> opcion(boolean marcado, String nombre, String dato) {
    return Map.of("text", (marcado ? "✅ " : "⬜ ") + nombre, "callback_data", "prod:" + dato);
  }

  private static String limpiar(String texto, String inicio) {
    String t = texto.strip().replaceAll("\\s+", " ").replaceFirst(inicio, "").replaceAll("[.,;:!¡]+$", "").strip();
    if (t.isEmpty()) {
      return "";
    }
    t = t.substring(0, Math.min(t.length(), 80));
    return t.substring(0, 1).toUpperCase(Locale.ROOT) + t.substring(1);
  }

  private static BigDecimal leerHectareas(String texto) {
    String t = simple(texto);
    BigDecimal n = null;
    Matcher m = NUMERO.matcher(t);
    if (m.find()) {
      n = new BigDecimal(m.group().replace(',', '.'));
    } else {
      for (String palabra : t.split("[^a-z]+")) {
        if (NUMEROS.containsKey(palabra)) {
          n = BigDecimal.valueOf(NUMEROS.get(palabra)).add(n == null ? BigDecimal.ZERO : n);
        }
      }
    }
    if (t.matches(".*\\bmedia\\b.*")) {
      n = (n == null ? BigDecimal.ZERO : n).add(new BigDecimal("0.5"));
    }
    if (n == null || n.signum() <= 0 || n.compareTo(MAX_HECTAREAS) > 0) {
      return null;
    }
    return n.setScale(2, RoundingMode.HALF_UP);
  }

  /** Minúsculas y sin tildes. */
  static String simple(String texto) {
    return Normalizer.normalize(texto, Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT).strip();
  }

  /** El código abre el panel, así que lleva una parte al azar difícil de adivinar. */
  private String nuevoCodigo(String nombre) {
    String base = simple(nombre).replaceAll("[^a-z0-9]", "");
    StringBuilder codigo = new StringBuilder(base.substring(0, Math.min(base.length(), 20))).append('-');
    for (int i = 0; i < 8; i++) {
      codigo.append(LETRAS.charAt(azar.nextInt(LETRAS.length())));
    }
    return codigo.toString();
  }
}
