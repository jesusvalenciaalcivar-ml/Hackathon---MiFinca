package com.hackaton.finca;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

/**
 * Anotaciones ficticias de la Finca San José. La ficha la crea FincaServicio.
 * Con ellas el panel arranca en: Cacao gana $120, Plátano pierde $15, Ganado gana $43, total $148.
 */
@Component
class DatosEjemplo implements ApplicationRunner {

  private final RegistroRepository repo;
  private final String codigoDemo;

  DatosEjemplo(RegistroRepository repo, @Value("${app.finca}") String codigoDemo) {
    this.repo = repo;
    this.codigoDemo = codigoDemo;
  }

  /** Se renuevan en cada arranque para que las fechas sean recientes. Lo que alguien anotó en la demo no se toca. */
  @Override
  public void run(ApplicationArguments args) {
    repo.deleteAll(repo.findByFincaIdAndChatIdIsNull(codigoDemo));
    repo.saveAll(lista(codigoDemo, LocalDate.now()));
  }

  /** De la más antigua a la más reciente. Las fechas se cuentan desde hoy para que siempre parezcan recientes. */
  static List<Registro> lista(String finca, LocalDate hoy) {
    return List.of(
        labor(r(finca, hoy.minusDays(12), "Cacao", "GASTO", "QUIMICO", 30, "Fertilizante", null), "Abonado", null, null),
        labor(r(finca, hoy.minusDays(10), "Plátano", "GASTO", "QUIMICO", 85, "Fungicida", null), "Fumigación", "sigatoka", null),
        labor(r(finca, hoy.minusDays(8), "Cacao", "GASTO", "JORNAL", 50, "Limpieza del cacao", null), "Deshierba", null, 2),
        labor(r(finca, hoy.minusDays(7), "Plátano", "ACTIVIDAD", "OTRO", null, "Enfunde de racimos", null), "Enfunde", null, 3),
        r(finca, hoy.minusDays(6), "Plátano", "VENTA", "OTRO", 70, "Venta de plátano", null),
        cosecha(r(finca, hoy.minusDays(5), "Cacao", "COSECHA", "OTRO", null, "Cosecha de cacao", null), 2, "quintal", null),
        labor(r(finca, hoy.minusDays(5), "Cacao", "ACTIVIDAD", "OTRO", null, "Mazorcas dañadas", null),
            "Retiro de mazorcas enfermas", "monilia", null),
        r(finca, hoy.minusDays(4), "Cacao", "VENTA", "OTRO", 200, "Venta de cacao", null),
        cosecha(r(finca, hoy.minusDays(2), "Ganado", "COSECHA", "OTRO", null, "Ordeño", null), 20, "litro", "leche"),
        r(finca, hoy.minusDays(2), "Ganado", "VENTA", "OTRO", 43, "Venta de leche de Lola", null),
        labor(r(finca, hoy.minusDays(1), "Lola", "TRATAMIENTO", "SANIDAD", null, "Desparasitar a Lola", hoy.plusDays(1)),
            "Desparasitación", null, null));
  }

  private static Registro labor(Registro r, String labor, String problema, Integer personas) {
    r.setLabor(labor);
    r.setProblema(problema);
    r.setPersonas(personas);
    return r;
  }

  private static Registro cosecha(Registro r, int cantidad, String unidad, String producto) {
    r.setLabor(producto == null ? "Cosecha" : "Ordeño");
    r.setCantidad(BigDecimal.valueOf(cantidad));
    r.setUnidad(unidad);
    r.setProducto(producto);
    return r;
  }

  static Registro r(String finca, LocalDate fecha, String destino, String evento, String categoria,
      Integer monto, String nota, LocalDate proximaFecha) {
    Registro r = new Registro();
    r.setFincaId(finca);
    r.setFecha(fecha);
    r.setDestino(destino);
    r.setEvento(evento);
    r.setCategoria(categoria);
    r.setMonto(monto == null ? null : BigDecimal.valueOf(monto));
    r.setNota(nota);
    r.setProximaFecha(proximaFecha);
    r.setEstado(Registro.CONFIRMADO);
    return r;
  }
}
