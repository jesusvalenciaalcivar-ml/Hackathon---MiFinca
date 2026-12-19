package com.hackaton.finca;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.springframework.stereotype.Service;

/** Calcula ganancias y cosechas con lo confirmado. Lo usan el bot y el panel, para que den los mismos números. */
@Service
public class BalanceServicio {

  public record Balance(String destino, BigDecimal ventas, BigDecimal gastos, BigDecimal balance) {}

  /** Ej. ("Cacao", "2 quintales") o ("Leche, Ganado", "20 litros"). */
  public record Cosecha(String que, String cuanto) {}

  public record Trabajo(String destino, String labor, int veces, LocalDate ultimaVez) {}

  private final RegistroRepository repo;

  public BalanceServicio(RegistroRepository repo) {
    this.repo = repo;
  }

  public List<Balance> porDestino(Finca finca) {
    return calcular(finca, confirmados(finca));
  }

  public List<Cosecha> cosechasDelMes(Finca finca) {
    return cosechasDelMes(confirmados(finca), LocalDate.now());
  }

  public List<Trabajo> trabajosDelMes(Finca finca) {
    return trabajosDelMes(finca, confirmados(finca), LocalDate.now());
  }

  private List<Registro> confirmados(Finca finca) {
    return repo.findByFincaIdAndEstado(finca.getCodigo(), Registro.CONFIRMADO);
  }

  static List<Balance> calcular(Finca finca, List<Registro> confirmados) {
    Map<String, BigDecimal> ventas = new TreeMap<>();
    Map<String, BigDecimal> gastos = new TreeMap<>();
    for (Registro r : confirmados) {
      String destino = finca.grupo(r.getDestino());
      BigDecimal monto = r.getMonto() == null ? BigDecimal.ZERO : r.getMonto();
      boolean esVenta = "VENTA".equals(r.getEvento());
      ventas.merge(destino, esVenta ? monto : BigDecimal.ZERO, BigDecimal::add);
      gastos.merge(destino, esVenta ? BigDecimal.ZERO : monto, BigDecimal::add);
    }
    List<Balance> resultado = new ArrayList<>();
    ventas.forEach((destino, v) -> {
      BigDecimal g = gastos.get(destino);
      if (v.signum() == 0 && g.signum() == 0) {
        return; // Solo tiene cosechas o trabajos: no hay plata que mostrar.
      }
      resultado.add(new Balance(destino, v, g, v.subtract(g)));
    });
    return resultado;
  }

  static List<Cosecha> cosechasDelMes(List<Registro> confirmados, LocalDate hoy) {
    Map<String, BigDecimal> totales = new TreeMap<>();
    for (Registro r : confirmados) {
      if ("COSECHA".equals(r.getEvento()) && !r.getFecha().isBefore(hoy.withDayOfMonth(1))) {
        String que = (r.getProducto() == null ? "" : Frases.mayuscula(r.getProducto()) + ", ") + r.getDestino()
            + (r.getPresentacion() == null ? "" : " " + r.getPresentacion());
        totales.merge(que + "|" + (r.getUnidad() == null ? "" : r.getUnidad()), r.getCantidad(), BigDecimal::add);
      }
    }
    return totales.entrySet().stream().map(e -> {
      String[] partes = e.getKey().split("\\|", 2);
      return new Cosecha(partes[0], Frases.medida(e.getValue(), partes[1].isEmpty() ? null : partes[1]));
    }).toList();
  }

  /** La cosecha y el ordeño tienen su propio cuadro, por eso no salen aquí. */
  static List<Trabajo> trabajosDelMes(Finca finca, List<Registro> confirmados, LocalDate hoy) {
    Map<String, Trabajo> trabajos = new TreeMap<>();
    for (Registro r : confirmados) {
      if (r.getLabor() != null && !"COSECHA".equals(r.getEvento()) && !"VENTA".equals(r.getEvento())
          && !r.getFecha().isBefore(hoy.withDayOfMonth(1))) {
        String destino = finca.grupo(r.getDestino());
        trabajos.merge(destino + "|" + r.getLabor(), new Trabajo(destino, r.getLabor(), 1, r.getFecha()),
            (a, b) -> new Trabajo(destino, a.labor(), a.veces() + 1,
                a.ultimaVez().isAfter(b.ultimaVez()) ? a.ultimaVez() : b.ultimaVez()));
      }
    }
    return List.copyOf(trabajos.values());
  }
}
