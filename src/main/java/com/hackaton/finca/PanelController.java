package com.hackaton.finca;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Entrega al panel (static/index.html) todo lo que muestra, ya calculado. El panel lo pide cada 3 segundos.
 * Los balances y las cosechas salen de BalanceServicio, igual que en el bot: los dos dicen los mismos números.
 */
@RestController
class PanelController {

  /** produce: CACAO, PLATANO, GANADO. ejemplo: es la finca ficticia de la demo. */
  record Ficha(String nombre, String dueno, BigDecimal hectareas, List<String> produce, boolean ejemplo) {}

  record Monto(String destino, BigDecimal monto) {}

  /** Solo lo que se muestra: el número de chat del agricultor nunca sale de aquí. */
  record Anotacion(LocalDate fecha, String destino, String evento, BigDecimal monto, String cuanto,
      String producto, String nota, LocalDate proximaFecha, String momento, String labor, String presentacion,
      String problema, String lote, Integer personas) {}

  /** Plaga o enfermedad anotada, con cuántas veces y cuándo fue la última. */
  record Problema(String destino, String problema, int veces, LocalDate ultimaVez) {}

  /** Aplicaciones de abono o fumigación según su tipo, y gasto en químicos por hectárea (vacío si no hay hectáreas). */
  record Ambiente(int aplicacionesQuimicas, int aplicacionesOrganicas, BigDecimal quimicosPorHectarea) {}

  record Panel(Ficha finca, BigDecimal total, List<Monto> balances, List<Monto> quimicos,
      Ambiente ambiente, List<BalanceServicio.Cosecha> cosechas, List<BalanceServicio.Trabajo> trabajos,
      List<Problema> problemas, List<Anotacion> proximas, List<Anotacion> ultimas) {}

  private final FincaRepository fincas;
  private final FincaServicio propias;
  private final AccesoServicio accesos;
  private final RegistroRepository registros;
  private final String codigoDemo;

  PanelController(FincaRepository fincas, FincaServicio propias, AccesoServicio accesos,
      RegistroRepository registros, @Value("${app.finca}") String codigoDemo) {
    this.propias = propias;
    this.accesos = accesos;
    this.fincas = fincas;
    this.registros = registros;
    this.codigoDemo = codigoDemo;
  }

  /**
   * GET /api/panel?finca=CODIGO. La finca de ejemplo es pública. Las demás exigen la sesión de su dueño:
   * 401 si no hay sesión, 404 si la finca no es suya. Sin código, muestra la que usa en el bot.
   */
  @GetMapping("/api/panel")
  ResponseEntity<Panel> panel(@RequestParam(defaultValue = "") String finca,
      @CookieValue(name = AccesoController.COOKIE, required = false) String sesion) {
    if (codigoDemo.equals(finca)) {
      return responder(fincas.findById(finca));
    }
    Long chat = accesos.chatDe(sesion).orElse(null);
    return chat == null ? ResponseEntity.status(401).build() : responder(propias.propia(chat, finca));
  }

  private ResponseEntity<Panel> responder(Optional<Finca> finca) {
    return ResponseEntity.of(finca.map(f -> armar(f,
        registros.findByFincaIdAndEstado(f.getCodigo(), Registro.CONFIRMADO),
        LocalDate.now(), codigoDemo.equals(f.getCodigo()))));
  }

  /** Hace las cuentas del panel sin tocar la base. Recibe solo anotaciones confirmadas. */
  static Panel armar(Finca finca, List<Registro> confirmados, LocalDate hoy, boolean ejemplo) {
    // Lo que produce la finca aparece desde el inicio en $0, aunque todavía no tenga anotaciones.
    Map<String, BigDecimal> balances = new TreeMap<>();
    finca.getProductos().forEach(p -> balances.put(p, BigDecimal.ZERO));
    BalanceServicio.calcular(finca, confirmados).forEach(b -> balances.put(b.destino(), b.balance()));

    Map<String, BigDecimal> quimicos = new TreeMap<>();
    for (Registro r : confirmados) {
      if (!"VENTA".equals(r.getEvento()) && "QUIMICO".equals(r.getCategoria()) && r.getMonto() != null) {
        quimicos.merge(finca.grupo(r.getDestino()), r.getMonto(), BigDecimal::add);
      }
    }

    List<Anotacion> proximas = confirmados.stream()
        .filter(r -> r.getProximaFecha() != null && !r.getProximaFecha().isBefore(hoy))
        .sorted(Comparator.comparing(Registro::getProximaFecha))
        .map(PanelController::anotacion).toList();
    List<Anotacion> ultimas = confirmados.stream()
        .sorted(Comparator.comparing(Registro::getFecha)
            .thenComparing(Registro::getId, Comparator.nullsFirst(Comparator.<Long>naturalOrder())).reversed())
        .limit(5).map(PanelController::anotacion).toList();

    return new Panel(ficha(finca, ejemplo),
        balances.values().stream().reduce(BigDecimal.ZERO, BigDecimal::add),
        deMayorAMenor(balances), deMayorAMenor(quimicos),
        ambiente(finca, confirmados, quimicos), BalanceServicio.cosechasDelMes(confirmados, hoy),
        BalanceServicio.trabajosDelMes(finca, confirmados, hoy), problemas(finca, confirmados), proximas, ultimas);
  }

  private static Ambiente ambiente(Finca finca, List<Registro> confirmados, Map<String, BigDecimal> quimicos) {
    // Comprar el producto no es aplicarlo: solo cuentan los trabajos de abonar y fumigar.
    List<String> aplicados = confirmados.stream()
        .filter(r -> Labores.ABONADO.equals(r.getLabor()) || Labores.FUMIGACION.equals(r.getLabor()))
        .map(Registro::getCategoria).toList();
    BigDecimal gasto = quimicos.values().stream().reduce(BigDecimal.ZERO, BigDecimal::add);
    BigDecimal hectareas = finca.getHectareas();
    return new Ambiente((int) aplicados.stream().filter("QUIMICO"::equals).count(),
        (int) aplicados.stream().filter("ORGANICO"::equals).count(),
        hectareas == null || hectareas.signum() <= 0 ? null : gasto.divide(hectareas, 2, RoundingMode.HALF_UP));
  }

  private static List<Problema> problemas(Finca finca, List<Registro> confirmados) {
    Map<String, Problema> lista = new TreeMap<>();
    for (Registro r : confirmados) {
      if (r.getProblema() != null) {
        String destino = finca.grupo(r.getDestino());
        lista.merge(destino + "|" + FincaServicio.simple(r.getProblema()),
            new Problema(destino, r.getProblema(), 1, r.getFecha()),
            (a, b) -> new Problema(destino, a.problema(), a.veces() + 1,
                a.ultimaVez().isAfter(b.ultimaVez()) ? a.ultimaVez() : b.ultimaVez()));
      }
    }
    return List.copyOf(lista.values());
  }

  private static Ficha ficha(Finca f, boolean ejemplo) {
    return new Ficha(f.nombreCompleto(), f.getDueno(), f.getHectareas(),
        f.getProductos().stream().map(p -> FincaServicio.simple(p).toUpperCase(Locale.ROOT)).toList(), ejemplo);
  }

  private static Anotacion anotacion(Registro r) {
    return new Anotacion(r.getFecha(), r.getDestino(), r.getEvento(), r.getMonto(),
        r.getCantidad() == null ? null : Frases.medida(r.getCantidad(), r.getUnidad()),
        r.getProducto(), r.getNota(), r.getProximaFecha(), r.getMomento(), r.getLabor(), r.getPresentacion(),
        r.getProblema(), r.getLote(), r.getPersonas());
  }

  /** Lo que más gana arriba; si empatan, por nombre. */
  private static List<Monto> deMayorAMenor(Map<String, BigDecimal> montos) {
    return montos.entrySet().stream().map(e -> new Monto(e.getKey(), e.getValue()))
        .sorted(Comparator.comparing(Monto::monto).reversed().thenComparing(Monto::destino)).toList();
  }
}
